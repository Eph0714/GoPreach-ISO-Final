import { createHash, randomBytes, timingSafeEqual } from 'node:crypto';
import { rateLimit } from './rateLimit.js';
import { loadActor, isWide, isSlotHolder, CONGREGATION_WIDE_ROLES } from './policy/index.js';
import { loadGrant, canManageCredentials } from './policy/rules.js';
import { hashPassword, verifyPassword } from './passwords.js';
import { config } from './config.js';
import { seal, unseal } from './security.js';
import { audit } from './coAccess.js';
import { groupMembersOf } from './ministryScope.js';
import { readFileSync, readdirSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

/**
 * The version of GoPreach's write rules (a hash of src/policy): sent with every download, so the companion app can send the changes
 * GoPreach refused again, once, after the rules change (a refusal the new rules allow then goes through by itself).
 */
export const RULES_VERSION = (() => {
  const dir = fileURLToPath(new URL('./policy/', import.meta.url));
  const h = createHash('sha256');
  for (const f of readdirSync(dir).filter((n) => n.endsWith('.js')).sort()) h.update(f).update(readFileSync(dir + f, 'utf8').replace(/\r\n/g, '\n'));
  return h.digest('hex').slice(0, 12);
})();

/**
 * Ministry Coordinates Tracker (MCT): the companion app that shares GoPreach's publisher identity, permissions and householder records.
 *
 * A PUBLISHER RECORD (people/{personId}) may exist without a USER ACCOUNT (accounts row: username + password). MCT links to the publisher record; credentials are optional.
 *
 *   LINKING (no login; rate limited)
 *   POST /v1/public/companion/match          { firstName, middleName, lastName, suffix }   -> { candidates: [{ ref, name, congregation }] }
 *        Normalized exact match (case, spacing, accents, punctuation, middle initial, suffix). A name match NEVER links anything: it only lets the user pick who to ask for.
 *        `ref` is sealed (AES-GCM) and expires; the person id is never shown.
 *   POST /v1/public/companion/link-request   { ref, device }      -> { requestId, pollToken, expiresAt }   an officer (or the person, from a signed-in GoPreach device) must approve
 *   POST /v1/public/companion/link-status    { requestId, pollToken }  -> { status: pending | approved | denied | expired | redeemed }; the FIRST poll after approval also gets the
 *        device session's tokens { accessToken, refreshToken, expiresAt, personId, sessionId } (only once).
 *   POST /v1/public/companion/link-cancel    { requestId, pollToken }
 *
 *   GOPREACH SIGN-UP ("Scenario A": a publisher record without a username sets one up from GoPreach's own sign-in screen)
 *   POST /v1/public/companion/link-request   { ref, device, purpose: 'signup' }   the same approval by an officer; refused with 409 account-exists when the person already has a username
 *   POST /v1/public/companion/link-status    -> { status: 'approved', purpose: 'signup' } (no tokens: the account does not exist yet)
 *   POST /v1/public/companion/signup         { requestId, pollToken, username, password }  -> { ok, username }  creates the account once; the app then signs in normally
 *
 *   APPROVING (login)
 *   GET  /v1/companion/link-requests                 -> pending requests the caller may decide: their own, or of people whose sign-in they manage (canManageCredentials).
 *        Each has `purpose`: 'companion' (link Ministry Coordinates Tracker) or 'signup' (set up a GoPreach username).
 *   POST /v1/companion/link-requests/:id/approve | /deny
 *
 *   A LINKED DEVICE (login with the companion device session)
 *   POST /v1/companion/refresh       { refreshToken }  -> new tokens. Works WITHOUT a password account; refused when the device session was revoked, the publisher record is gone
 *        or its accountStatus is not ACTIVE, or a password account exists and is disabled.
 *   GET  /v1/companion/me            -> publisher, congregation, FS Group, roles, scope, hasCredentials, validUntil (offline privilege lifetime)
 *   GET  /v1/companion/pull?since=   -> the caller's Searching / Return Visit / Bible Study records, their visits and the caller's own saved locations, strictly scoped:
 *        congregation-wide roles: the congregation; an FS Group Overseer / Servant / Assistant: that group's publishers; everyone else: their own. { changes, cursor, hasMore, scopeHash }
 *   POST /v1/companion/visible       { ids }  -> { gone }  which of these interestedPeople ids the caller may no longer read (deleted, transferred, privilege removed)
 *   POST /v1/companion/credentials   { username, password }  -> creates the shared sign-in for the linked publisher (only if none exists); valid in GoPreach at once
 *   POST /v1/companion/credentials/update { username, password, newUsername?, newPassword? } -> replaces the shared sign-in after the current one is proven (MCT's
 *        username and password replacing an existing GoPreach login). Username and password change in ONE transaction; a new password ends every other session.
 *        `me`, create, verify and update answer `credentialStamp` (see credentialStamp) so MCT's app lock follows a password changed in GoPreach.
 *   Writes use POST /v1/sync/push (every existing rule applies), with `opId` for idempotency.
 */
export const LINK_REQUEST_MS = 7 * 86_400_000;
export const REF_MS = 30 * 60_000;
export const PRIVILEGE_TTL_MS = 7 * 86_400_000;
/** Housekeeping (server.js, hourly): link requests 30 days after their last change, replayed-write results 90 days. */
export const LINK_KEEP_MS = 30 * 86_400_000;
export const OP_RESULT_KEEP_MS = 90 * 86_400_000;
export async function purgeCompanionDocs(store, now = Date.now()) {
  if (!store?.secPurgeKind) return 0;
  return (await store.secPurgeKind('clink', now - LINK_KEEP_MS)) + (await store.secPurgeKind('cop', now - OP_RESULT_KEEP_MS));
}

/** Why a new username / password cannot be used, or null. The same rules in MCT and on GoPreach's sign-up. */
function credentialProblem(username, password) {
  if (!USERNAME_RE.test(username)) return { error: 'bad-username', message: 'A username has 3 to 40 letters, numbers, dots, dashes or underscores' };
  return passwordProblem(password);
}
function passwordProblem(password) {
  if (typeof password !== 'string' || password.length < 8 || password.length > 200 || !/[A-Za-z]/.test(password) || !/\d/.test(password)) {
    return { error: 'weak-password', message: 'Use at least 8 characters with a letter and a number' };
  }
  return null;
}
/** Wrong username / password checks from Ministry Coordinates Tracker's Security Login before the checks pause for that person. */
export const CRED_MAX_FAILS = 5;
export const CRED_FAIL_WINDOW_MS = 15 * 60_000;
const USERNAME_RE = /^[A-Za-z0-9._-]{3,40}$/;
const SUFFIXES = new Set(['jr', 'sr', 'ii', 'iii', 'iv', 'v']);
const sha256 = (s) => createHash('sha256').update(s).digest('hex');
const same = (a, b) => typeof a === 'string' && typeof b === 'string' && a.length === b.length && timingSafeEqual(Buffer.from(a), Buffer.from(b));
const newId = () => randomBytes(18).toString('base64url');
/**
 * A short fingerprint of the account's current password (keyed with the server secret, so it says nothing about the password), or null without an account.
 * It changes whenever the password changes, wherever that happens (GoPreach app, website, recovery, an officer's reset, MCT): MCT compares it with the one it
 * saw when its app lock was last confirmed against GoPreach, so a password changed elsewhere is asked for online instead of the old one.
 */
export function credentialStamp(personId, account) {
  if (!account?.pwHash) return null;
  return createHash('sha256').update(`mct-credential-stamp\0${config.authSecret}\0${personId}\0${account.pwHash}`).digest('base64url').slice(0, 22);
}
const str =(v, max = 80) => (typeof v === 'string' ? v.replace(/[\u0000-\u001f]/g, ' ').trim().slice(0, max) : '');

// ---- names ----------------------------------------------------------------------------------------------------------------------------------------------------------------
/** Lower case, no accents, no punctuation, single spaces. */
export const foldName = (s) => String(s ?? '').normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().replace(/[^a-z0-9\s]/g, ' ').replace(/\s+/g, ' ').trim();
/** "dela cruz" and "delacruz" compare equal. */
const squash = (s) => foldName(s).replace(/\s/g, '');

/** Splits a typed name into first / middle initial / last / suffix. A suffix may be typed separately or at the end of the last (or first) name. */
export function nameParts({ firstName, middleName, lastName, suffix } = {}) {
  let last = foldName(lastName).split(' ').filter(Boolean);
  let first = foldName(firstName).split(' ').filter(Boolean);
  let sfx = foldName(suffix).replace(/\s/g, '');
  if (!sfx && last.length > 1 && SUFFIXES.has(last[last.length - 1])) sfx = last.pop();
  if (!sfx && first.length > 1 && SUFFIXES.has(first[first.length - 1])) sfx = first.pop();
  const middle = foldName(middleName).replace(/\s/g, '');
  return { first: first.join(''), middleInitial: middle.slice(0, 1), last: last.join(''), suffix: SUFFIXES.has(sfx) ? sfx : '' };
}

/** Does a typed name identify this publisher record? Middle initial and suffix count only when BOTH sides have one. */
export function nameMatches(typed, person) {
  const p = nameParts({ firstName: person.firstName, middleName: person.middleInitial, lastName: person.lastName, suffix: person.extensionName });
  if (!typed.first || !typed.last || typed.first !== p.first || typed.last !== p.last) return false;
  if (typed.middleInitial && p.middleInitial && typed.middleInitial !== p.middleInitial) return false;
  if (typed.suffix && p.suffix && typed.suffix !== p.suffix) return false;
  return true;
}

export const displayName = (p) => [p.firstName, p.middleInitial ? `${String(p.middleInitial).replace(/\.$/, '')}.` : '', p.lastName, p.extensionName].map((s) => str(s)).filter(Boolean).join(' ');

// ---- scope ----------------------------------------------------------------------------------------------------------------------------------------------------------------
/**
 * What MCT may hold: the strict rule of GoPreach's Householder Records module. Never the congregation-wide Ministry tab browsing, and never Unassigned House Holders.
 * @returns {{ kind: 'all'|'congregation'|'group'|'own', congregationId, groupId, members: Set<string>|null, hash: string, visible(record): boolean }}
 */
export async function companionScope(store, get, actor) {
  const cong = actor.congregationId;
  let kind = 'own';
  let members = null;
  if (actor.isSuperAdmin) kind = 'all';
  else if (cong && isWide(actor, cong)) kind = 'congregation';
  let groupId = actor.groupId ?? null;
  if (kind === 'own' && cong) {
    const officerOf = await officerGroupOf(store, get, actor, cong);
    if (officerOf) {
      kind = 'group';
      groupId = officerOf;
      members = await groupMembersOf(store, { ...actor, groupId }, cong);
    }
  }
  const hash = sha256(JSON.stringify([kind, cong ?? null, groupId, members ? [...members].sort() : null])).slice(0, 24);
  const visible = (r) => {
    if (!r || r.pipelineStage === 'UNASSIGNED_HH') return false;
    const owner = r.publisherPersonId ?? '';
    if (kind === 'all') return true;
    if (kind === 'congregation') return (r.congregationId ?? null) === cong;
    if (kind === 'group') return (r.congregationId ?? null) === cong && members.has(owner);
    return owner === actor.personId;
  };
  return { kind, congregationId: cong ?? null, groupId, members, hash, visible };
}

/**
 * The FS Group whose Overseer, Servant or Assistant [actor] is, in their congregation, or null. The group record is the
 * source of truth, as in GoPreach's Householder Records module (HouseholderRecordAccess.group): the slot counts whether or
 * not the person has switched to a group role in GoPreach (people.activeGroupId is set only by that switch).
 */
export async function officerGroupOf(store, get, actor, cong) {
  if (actor.groupId && (await isSlotHolder(actor, actor.groupId, cong, get))) return actor.groupId;
  for (const g of await store.list('groups', cong)) {
    const d = g.data ?? {};
    if (d.status === 'INACTIVE' || d.congregationId !== cong) continue;
    if ([d.overseerPersonId, d.servantPersonId, d.assistantPersonId].includes(actor.personId)) return g.id;
  }
  return null;
}

const VISITS_RE = /^interestedPeople\/([^/]+)\/visits$/;

export function mountCompanion(app, { store, auth, enabled, sec, issue, secret, quick = null, limits = {} }) {
  const matchLimit = rateLimit({ windowMs: 10 * 60_000, max: 20, ...limits.match });
  const requestLimit = rateLimit({ windowMs: 60 * 60_000, max: 10, ...limits.request });
  const pollLimit = rateLimit({ windowMs: 60_000, max: 60, ...limits.poll });
  const refreshLimit = rateLimit({ windowMs: 10 * 60_000, max: 600, ...limits.refresh });
  const signupLimit = rateLimit({ windowMs: 10 * 60_000, max: 10, ...limits.signup });
  const credLimit = rateLimit({ windowMs: 10 * 60_000, max: 30, ...limits.credentials });
  // Requests being redeemed right now. The store has no compare-and-set, so two polls arriving together could both read "approved": the first one takes the id here
  // (synchronously, no await between the check and the add) and the other answers "pending". One Node process serves the API (Hostinger), so this is enough.
  const redeeming = new Set();
  const take = (id) => (redeeming.has(id) ? false : (redeeming.add(id), true));
  const get = (c, i) => store.get(c, i);
  const list = (c, cong) => store.list(c, cong);
  const ref = { make: (personId) => seal(JSON.stringify({ p: personId, e: Date.now() + REF_MS }), secret), read(token) {
    try { const o = JSON.parse(unseal(String(token), secret)); return o.e > Date.now() ? o.p : null; } catch { return null; }
  } };
  const fail = (res, e, what) => { console.error(`companion ${what} failed`, e); if (!res.headersSent) res.status(500).json({ error: 'Server error' }); };

  const congregationName = async (id) => (id ? str((await get('congregations', id))?.data?.name, 120) || null : null);
  const personOk = (p) => p && !p.deleted && (p.data.accountStatus ?? 'ACTIVE') === 'ACTIVE';

  // ---- linking --------------------------------------------------------------------------------------------------------------------------------------------------------
  app.post('/v1/public/companion/match', enabled, matchLimit, async (req, res) => {
    const typed = nameParts(req.body ?? {});
    if (!typed.first || !typed.last) return res.status(400).json({ error: 'first and last name are required' });
    try {
      const hits = (await list('people')).filter((r) => (r.data.accountStatus ?? 'ACTIVE') === 'ACTIVE' && nameMatches(typed, r.data)).slice(0, 10);
      const candidates = await Promise.all(hits.map(async (r) => ({ ref: ref.make(r.id), name: displayName(r.data), congregation: await congregationName(r.data.activeCongregationId) })));
      res.json({ candidates });
    } catch (e) { fail(res, e, 'match'); }
  });

  app.post('/v1/public/companion/link-request', enabled, requestLimit, async (req, res) => {
    const personId = ref.read(req.body?.ref);
    if (!personId) return res.status(400).json({ error: 'expired-ref' });
    const purpose = req.body?.purpose === 'signup' ? 'signup' : 'companion';
    try {
      const person = await get('people', personId);
      if (!personOk(person)) return res.status(400).json({ error: 'expired-ref' });
      // Sign-up is only for a publisher record without a username: anyone else signs in (or uses Forgot password).
      if (purpose === 'signup' && (await store.getAccount(personId))) return res.status(409).json({ error: 'account-exists' });
      const now = Date.now();
      const info = sec.deviceInfo(req.body?.device);
      // No cap per publisher: a cap let anyone block a publisher's own link by filling it, and it refused real devices (a web page that lost its request
      // retried until it hit it). Abuse is held back by the per-address limit on this endpoint. The same device asking again (a retry, a reloaded web
      // page, the app reinstalled) replaces its own earlier request, so the officers see one request per device.
      if (info.deviceId) {
        for (const r of await store.secList('clink', personId, { limit: 200 })) {
          if (r.data.status === 'pending' && r.data.expiresAt > now && r.data.device?.deviceId === info.deviceId && purposeOf(r.data) === purpose) {
            await store.secPut('clink', r.id, personId, { ...r.data, status: 'cancelled', decidedBy: 'replaced', decidedAt: now });
          }
        }
      }
      const pollToken = randomBytes(32).toString('base64url');
      const id = newId();
      const data = { status: 'pending', purpose, pollHash: sha256(pollToken), device: info, ip: req.ip ?? null, createdAt: now, expiresAt: now + LINK_REQUEST_MS, decidedBy: null, decidedAt: null, sessionId: null };
      await store.secPut('clink', id, personId, data);
      await sec.event(personId, purpose === 'signup' ? 'SIGNUP_REQUESTED' : 'COMPANION_LINK_REQUESTED', { result: 'pending', deviceId: info.deviceId, notify: true, meta: { device: info.name, app: purpose === 'signup' ? 'GoPreach' : 'Ministry Coordinates Tracker', requestId: id } });
      res.status(201).json({ requestId: id, pollToken, expiresAt: data.expiresAt });
    } catch (e) { fail(res, e, 'link request'); }
  });

  async function ownRequest(body) {
    const { requestId, pollToken } = body ?? {};
    if (typeof requestId !== 'string' || typeof pollToken !== 'string' || requestId.length > 60 || pollToken.length > 100) return null;
    const r = await store.secGet('clink', requestId);
    return r && same(r.data.pollHash, sha256(pollToken)) ? r : null;
  }
  // A pending request expires after 7 days; an approved one must be used within 7 days of the approval.
  const statusOf = (d) => {
    if (d.status === 'pending' && d.expiresAt <= Date.now()) return 'expired';
    if (d.status === 'approved' && (d.decidedAt ?? 0) + LINK_REQUEST_MS <= Date.now()) return 'expired';
    return d.status;
  };
  const purposeOf = (d) => d.purpose ?? 'companion';

  app.post('/v1/public/companion/link-status', enabled, pollLimit, async (req, res) => {
    try {
      const r = await ownRequest(req.body);
      if (!r) return res.status(404).json({ error: 'not-found' });
      const status = statusOf(r.data);
      if (status !== 'approved') return res.json({ status });
      // A sign-up gets no session here: the account is created by /signup, then the app signs in with it.
      if (purposeOf(r.data) === 'signup') return res.json({ status, purpose: 'signup' });
      if (!take(r.id)) return res.json({ status: 'pending' });
      try {
        const fresh = await store.secGet('clink', r.id); // another poll may have redeemed it between our read and the lock
        if (!fresh || statusOf(fresh.data) !== 'approved') return res.json({ status: fresh ? statusOf(fresh.data) : 'expired' });
        const person = await get('people', r.personId);
        const account = await store.getAccount(r.personId);
        if (!personOk(person) || account?.disabled) {
          await store.secPut('clink', r.id, r.personId, { ...fresh.data, status: 'denied', decidedBy: 'system', decidedAt: Date.now() });
          return res.json({ status: 'denied' });
        }
        // Spent before the tokens are made.
        await store.secPut('clink', r.id, r.personId, { ...fresh.data, status: 'redeemed', pollHash: sha256(newId()) });
        const ds = await sec.createSession(r.personId, { ...fresh.data.device }, req.ip, 'companion-link');
        await audit(store, fresh.data.decidedBy ?? r.personId, 'COMPANION_LINKED', 'Person', r.personId, `Ministry Coordinates Tracker linked on "${fresh.data.device?.name ?? 'device'}"`);
        res.json({ status: 'approved', ...(await issue(r.personId, 0, ds.sessionId)), sessionId: ds.sessionId });
      } finally { redeeming.delete(r.id); }
    } catch (e) { fail(res, e, 'link status'); }
  });

  app.post('/v1/public/companion/link-cancel', enabled, pollLimit, async (req, res) => {
    try {
      const r = await ownRequest(req.body);
      if (r && statusOf(r.data) === 'pending') await store.secPut('clink', r.id, r.personId, { ...r.data, status: 'cancelled' });
      res.json({ ok: true });
    } catch (e) { fail(res, e, 'link cancel'); }
  });

  const mayDecide = async (actor, grant, personId) => actor.personId === personId || (await canManageCredentials(actor, grant, personId, get));

  app.get('/v1/companion/link-requests', enabled, auth, async (req, res) => {
    try {
      const actor = await loadActor(req.personId, get, list);
      if (!actor.known) return res.status(403).json({ error: 'Not allowed' });
      const grant = await loadGrant(req.personId, get);
      const out = [];
      for (const r of await store.secListKind('clink', { limit: 1000 })) {
        if (statusOf(r.data) !== 'pending' || !(await mayDecide(actor, grant, r.personId))) continue;
        const p = await get('people', r.personId);
        if (!p || p.deleted) continue;
        out.push({
          id: r.id, personId: r.personId, name: displayName(p.data), congregation: await congregationName(p.data.activeCongregationId), purpose: purposeOf(r.data),
          device: r.data.device?.name ?? null, os: r.data.device?.os ?? null, requestedAt: r.data.createdAt, expiresAt: r.data.expiresAt, self: r.personId === actor.personId,
        });
      }
      res.json({ requests: out });
    } catch (e) { fail(res, e, 'link list'); }
  });

  const decide = (status) => async (req, res) => {
    try {
      const r = await store.secGet('clink', String(req.params.id));
      if (!r || statusOf(r.data) !== 'pending') return res.status(404).json({ error: 'not-found' });
      const actor = await loadActor(req.personId, get, list);
      if (!actor.known || !(await mayDecide(actor, await loadGrant(req.personId, get), r.personId))) return res.status(403).json({ error: 'Not allowed' });
      await store.secPut('clink', r.id, r.personId, { ...r.data, status, decidedBy: req.personId, decidedAt: Date.now() });
      // A sign-up is recorded as such, so the person's history does not call it a Ministry Coordinates Tracker link.
      const kind = purposeOf(r.data) === 'signup' ? (status === 'approved' ? 'SIGNUP_APPROVED' : 'SIGNUP_DENIED') : (status === 'approved' ? 'COMPANION_LINK_APPROVED' : 'COMPANION_LINK_DENIED');
      await sec.event(r.personId, kind, { result: status === 'approved' ? 'success' : 'rejected', by: req.personId, notify: true, meta: { device: r.data.device?.name ?? null, requestId: r.id } });
      const what = purposeOf(r.data) === 'signup' ? 'GoPreach username set-up' : 'Ministry Coordinates Tracker';
      await audit(store, req.personId, kind, 'Person', r.personId, `${what} on "${r.data.device?.name ?? 'device'}"`);
      res.json({ ok: true, status });
    } catch (e) { fail(res, e, 'link decision'); }
  };
  app.post('/v1/companion/link-requests/:id/approve', enabled, auth, decide('approved'));
  app.post('/v1/companion/link-requests/:id/deny', enabled, auth, decide('denied'));

  // ---- a linked device ------------------------------------------------------------------------------------------------------------------------------------------------
  app.post('/v1/companion/refresh', enabled, refreshLimit, async (req, res) => {
    const token = req.body?.refreshToken;
    if (typeof token !== 'string' || token.length > 200) return res.status(401).json({ error: 'invalid-token' });
    try {
      const row = await store.takeRefreshToken(sha256(token));
      if (!row?.sessionId) return res.status(401).json({ error: 'invalid-token' });
      const device = await store.secGet('dsession', row.sessionId);
      if (!device || device.personId !== row.personId || device.data.status !== 'active') return res.status(401).json({ error: 'session-ended' });
      const account = await store.getAccount(row.personId);
      if (!personOk(await get('people', row.personId)) || account?.disabled) {
        await store.secPut('dsession', device.id, device.personId, { ...device.data, status: 'revoked', revokedAt: Date.now(), revokedBy: 'system', revokedReason: 'account-inactive' });
        return res.status(401).json({ error: 'account-inactive' });
      }
      await store.secPut('dsession', device.id, device.personId, { ...device.data, lastActiveAt: Date.now() });
      res.json(await issue(row.personId, row.authTime, row.sessionId));
    } catch (e) { fail(res, e, 'refresh'); }
  });

  app.get('/v1/companion/me', enabled, auth, async (req, res) => {
    try {
      const actor = await loadActor(req.personId, get, list);
      const person = await get('people', req.personId);
      if (!actor.known || !personOk(person)) return res.status(403).json({ error: 'account-inactive' });
      const scope = await companionScope(store, get, actor);
      const roles = [];
      if (actor.congregationId) {
        for (const r of await list('roleAssignments', actor.congregationId)) {
          const a = r.data ?? {};
          if (a.personId === req.personId && a.status === 'ACTIVE' && a.roleType) roles.push(String(a.roleType));
        }
      }
      if (actor.isSuperAdmin && !roles.includes('ADMIN:SUPER_ADMIN')) roles.push('ADMIN:SUPER_ADMIN');
      const grant = await loadGrant(req.personId, get);
      const groupId = (scope.kind === 'group' ? scope.groupId : null) ?? actor.groupId ?? (await list('roleAssignments', actor.congregationId ?? '')).map((r) => r.data ?? {}).find((a) => a.personId === req.personId && a.status === 'ACTIVE' && a.groupId)?.groupId ?? null;
      const group = groupId ? await get('groups', groupId) : null;
      const p = person.data;
      const account = await store.getAccount(req.personId);
      // Group House Holder Record: an Overseer, Servant or Assistant of the FS Group gets the group's publishers (names only, the people whose records the
      // scoped pull already sends), so the module can count the publishers who have no records yet. Nobody else gets the list.
      let groupRole = null;
      let groupMembers = null;
      // Overseer, Servant or Assistant of an FS Group, also for someone whose scope is the whole congregation (a Secretary who is a Group Servant too).
      const groupOfficer = actor.congregationId ? (await officerGroupOf(store, get, actor, actor.congregationId)) != null : false;
      if (scope.kind === 'group' && group && !group.deleted) {
        const g = group.data;
        groupRole = [['OVERSEER', g.overseerPersonId], ['SERVANT', g.servantPersonId], ['ASSISTANT', g.assistantPersonId]].find(([, id]) => id === req.personId)?.[0] ?? null;
        groupMembers = [];
        for (const id of scope.members) {
          const m = await get('people', id);
          if (!m || m.deleted) continue;
          const d = m.data;
          groupMembers.push({ personId: id, name: displayName(d), firstName: d.firstName ?? '', middleInitial: d.middleInitial ?? null, lastName: d.lastName ?? '', extensionName: d.extensionName ?? null });
        }
      }
      // FS Group Activity Log: offered to an Overseer, Servant or Assistant of an FS Group (also one with a congregation-wide role), for that group only.
      const activityGroupId = actor.congregationId ? await officerGroupOf(store, get, actor, actor.congregationId) : null;
      const activityGroup = activityGroupId ? await get('groups', activityGroupId) : null;
      // The FS Group's assigned territory (place names only, of the person's own group): the default Municipality / Barangay choices of the
      // Householder Records filters, the same ones GoPreach offers. Nobody gets another group's territory.
      const territories = [];
      if (group && !group.deleted && actor.congregationId) {
        const assignments = (await list('territoryAssignments', actor.congregationId)).filter((r) => !r.deleted && r.data?.groupId === groupId);
        const provinces = new Map(assignments.map((r) => [r.id, str(r.data.provinceName, 120)]));
        for (const r of await list('territoryAssignmentBarangays', actor.congregationId)) {
          const c = r.data ?? {};
          if (r.deleted || c.groupId !== groupId || !c.muncityName || !c.barangayName) continue;
          territories.push({
            provinceId: Number(c.provinceId) || null, province: provinces.get(c.assignmentId) ?? '',
            municipalityId: Number(c.muncityId) || null, municipality: str(c.muncityName, 120),
            barangayId: Number(c.barangayId) || null, barangay: str(c.barangayName, 120),
          });
        }
      }
      res.json({
        personId: req.personId,
        territories,
        name: displayName(p), firstName: p.firstName ?? '', middleInitial: p.middleInitial ?? null, lastName: p.lastName ?? '', extensionName: p.extensionName ?? null,
        congregationId: actor.congregationId, congregation: await congregationName(actor.congregationId),
        groupId, group: group && !group.deleted ? str(group.data.name, 120) || null : null, groupRole, groupOfficer, groupMembers,
        groupActivity: activityGroupId ? { groupId: activityGroupId, group: activityGroup && !activityGroup.deleted ? str(activityGroup.data.name, 120) || null : null } : null,
        // The FS Group's own colour (its territory on the Territory Map), as GoPreach draws it.
        groupColor: group && !group.deleted && /^#[0-9A-Fa-f]{6}$/.test(String(group.data.color ?? '')) ? String(group.data.color).toUpperCase() : null,
        activeRole: actor.adminRole, roles, wideRoles: actor.assignedWideRoles.filter((r) => CONGREGATION_WIDE_ROLES.includes(r)), circuitOverseer: grant.has,
        scope: { kind: scope.kind, hash: scope.hash },
        hasCredentials: !!account, credentialStamp: credentialStamp(req.personId, account), username: p.username || null,
        serverTime: Date.now(), validUntil: Date.now() + PRIVILEGE_TTL_MS,
      });
    } catch (e) { fail(res, e, 'me'); }
  });

  app.get('/v1/companion/pull', enabled, auth, async (req, res) => {
    const since = Number.parseInt(String(req.query.since ?? '0'), 10);
    const limit = Math.min(Number.parseInt(String(req.query.limit ?? '500'), 10) || 500, 1000);
    if (!Number.isFinite(since) || since < 0) return res.status(400).json({ error: 'since must be >= 0' });
    try {
      const cache = new Map();
      const cget = (c, i) => { const k = `${c}/${i}`; if (!cache.has(k)) cache.set(k, store.get(c, i)); return cache.get(k); };
      const actor = await loadActor(req.personId, cget, list);
      if (!actor.known || !personOk(await cget('people', req.personId))) return res.status(403).json({ error: 'account-inactive' });
      const scope = await companionScope(store, cget, actor);
      const rows = await store.changesSince(since, { collections: ['interestedPeople', 'savedLocations'], subcollections: ['interestedPeople/*/visits'], limit: limit + 1 });
      const hasMore = rows.length > limit;
      const page = hasMore ? rows.slice(0, limit) : rows;
      const changes = [];
      for (const r of page) {
        let ok = false;
        if (r.collection === 'savedLocations') ok = r.data?.publisherPersonId === req.personId;
        else if (r.collection === 'interestedPeople') ok = scope.visible(r.data);
        else {
          const m = VISITS_RE.exec(r.collection);
          const parent = m ? await cget('interestedPeople', m[1]) : null;
          ok = !!parent && scope.visible(parent.data);
        }
        if (ok) changes.push({ collection: r.collection, id: r.id, data: r.deleted ? null : r.data, deleted: !!r.deleted, version: r.version, seq: r.seq });
      }
      // The assigned publishers' names, so a group officer sees whose record it is (names only, of records the caller may already read).
      const publishers = {};
      for (const c of changes) {
        const owner = c.collection === 'interestedPeople' ? c.data?.publisherPersonId : null;
        if (owner && !(owner in publishers)) { const p = await cget('people', owner); publishers[owner] = p && !p.deleted ? displayName(p.data) : null; }
      }
      res.json({ changes, cursor: page.length ? page[page.length - 1].seq : since, hasMore, scopeHash: scope.hash, publishers, rules: RULES_VERSION });
    } catch (e) { fail(res, e, 'pull'); }
  });

  // Group House Holder Record: the phone reports each consolidated report it made (the audit trail of report generation and export). Only counts and the
  // scope are kept, never householder content; only an FS Group officer may write a group one, and only about their own group.
  app.post('/v1/companion/report-log', enabled, auth, async (req, res) => {
    const b = req.body ?? {};
    const n = (v) => (Number.isInteger(v) && v >= 0 && v < 1e6 ? v : 0);
    try {
      const actor = await loadActor(req.personId, get, list);
      if (!actor.known) return res.status(403).json({ error: 'Not allowed' });
      // A publisher's report of their own records (kind "personal"): anyone linked may note their own export, about themselves only.
      const personal = b.kind === 'personal';
      const scope = personal ? null : await companionScope(store, get, actor);
      if (!personal && scope.kind !== 'group') return res.status(403).json({ error: 'Not allowed' });
      const what = `${str(b.action, 20) || 'export'} ${str(b.scope, 60) || 'report'}, ${str(b.content, 60) || ''} (${str(b.format, 10) || 'pdf'}): ` +
        `${n(b.publishers)} publishers, ${n(b.householders)} householders, ${n(b.visits)} visits${b.offline ? ', from records on the phone' : ''}`;
      if (personal) await audit(store, req.personId, 'REPORT_EXPORTED', 'Person', req.personId, `Ministry Coordinates Tracker: ${what}`);
      else await audit(store, req.personId, 'GROUP_REPORT_EXPORTED', 'Group', scope.groupId ?? '', `Ministry Coordinates Tracker: ${what}`);
      res.json({ ok: true });
    } catch (e) { fail(res, e, 'report log'); }
  });

  app.post('/v1/companion/visible', enabled, auth, async (req, res) => {
    const ids = req.body?.ids;
    if (!Array.isArray(ids) || ids.length > 5000 || !ids.every((i) => typeof i === 'string' && i.length <= 190)) return res.status(400).json({ error: 'ids must be up to 5000 strings' });
    try {
      const actor = await loadActor(req.personId, get, list);
      if (!actor.known) return res.status(403).json({ error: 'Not allowed' });
      const scope = await companionScope(store, get, actor);
      const gone = [];
      for (const id of ids) {
        const r = await get('interestedPeople', id);
        if (!r || r.deleted || !scope.visible(r.data)) gone.push(id);
      }
      res.json({ gone, scopeHash: scope.hash });
    } catch (e) { fail(res, e, 'visible'); }
  });

  // A linked phone may end the caller's OTHER Ministry Coordinates Tracker sessions (a lost phone) without a recently typed password, which a publisher without
  // credentials does not have. Never a GoPreach session: those keep needing GoPreach's own "recent sign-in" rule.
  app.post('/v1/companion/devices/:sessionId/revoke', enabled, auth, async (req, res) => {
    try {
      const s = await store.secGet('dsession', String(req.params.sessionId));
      if (!s || s.personId !== req.personId || s.data.authMethod !== 'companion-link' || s.id === req.sessionId) return res.status(404).json({ error: 'not-found' });
      if (s.data.status !== 'revoked') {
        await store.secPut('dsession', s.id, s.personId, { ...s.data, status: 'revoked', revokedAt: Date.now(), revokedBy: 'self', revokedReason: 'companion-device-removed' });
        await store.deleteRefreshTokensBySession(s.personId, s.id);
        await sec.event(req.personId, 'COMPANION_DEVICE_REVOKED', { sessionId: req.sessionId, notify: true, meta: { device: s.data.name ?? null } });
      }
      res.json({ ok: true });
    } catch (e) { fail(res, e, 'device revoke'); }
  });

  /** Creates the shared sign-in of [personId] (only if none exists): the username on the publisher record, the password in accounts. Null, or the refusal to send. */
  async function createCredentials(personId, username, password) {
    const bad = credentialProblem(username, password);
    if (bad) return { status: 422, body: bad };
    if (await store.getAccount(personId)) return { status: 409, body: { error: 'account-exists' } };
    const pwHash = await hashPassword(password); // slow: before the transaction
    // The username on the publisher record and the password account are written together or not at all (every check comes before the first write).
    const refused = await store.transaction(async (tx) => {
      const person = await tx.get('people', personId);
      if (!personOk(person)) return { status: 403, body: { error: 'account-inactive' } };
      if (await tx.getAccount(personId)) return { status: 409, body: { error: 'account-exists' } };
      const taken = (await tx.list('people')).some((r) => r.id !== personId && String(r.data.username ?? '').toLowerCase() === username.toLowerCase());
      if (taken) return { status: 409, body: { error: 'username-taken' } };
      if (!(await tx.createAccount(personId, pwHash))) return { status: 409, body: { error: 'account-exists' } };
      await tx.put('people', personId, { ...person.data, username, isTemporaryCredential: false, temporaryPassword: null }, personId);
      return null;
    });
    if (refused) return refused;
    await store.notePasswordChanged?.(personId);
    return null;
  }

  app.post('/v1/companion/credentials', enabled, auth, async (req, res) => {
    const username = str(req.body?.username, 40);
    try {
      const refused = await createCredentials(req.personId, username, req.body?.password);
      if (refused) return res.status(refused.status).json(refused.body);
      await sec.event(req.personId, 'COMPANION_CREDENTIALS_CREATED', { sessionId: req.sessionId, notify: true, meta: { username } });
      await audit(store, req.personId, 'ACCOUNT_CREATED_FROM_COMPANION', 'Person', req.personId, `username "${username}" created from Ministry Coordinates Tracker`);
      // The password was just typed: the new tokens count as a recent sign-in (needed to add a recovery e-mail next).
      res.status(201).json({ ok: true, username, credentialStamp: credentialStamp(req.personId, await store.getAccount(req.personId)), ...(await issue(req.personId, Date.now(), req.sessionId)) });
    } catch (e) { fail(res, e, 'credentials'); }
  });

  // ---- Security Login: Ministry Coordinates Tracker's optional app lock with the publisher's own GoPreach username and password ------------------------------------------------
  // The linked app proves the person knows them (never the password back, and a wrong guess never says which part was wrong). A few wrong tries in a row pause
  // the checks for that person; the global sign-in limits are untouched.
  const credFails = new Map(); // personId -> recent wrong tries
  const credRecent = (id) => (credFails.get(id) ?? []).filter((t) => Date.now() - t < CRED_FAIL_WINDOW_MS);
  async function checkOwnCredentials(personId, username, password) {
    if (credRecent(personId).length >= CRED_MAX_FAILS) return { status: 429, body: { error: 'too-many-requests' } };
    const person = await get('people', personId);
    if (!personOk(person)) return { status: 403, body: { error: 'account-inactive' } };
    const account = await store.getAccount(personId);
    if (!account) return { status: 404, body: { error: 'no-credentials' } };
    const typed = typeof username === 'string' ? username.trim().toLowerCase() : '';
    const sameName = typed !== '' && String(person.data.username ?? '').toLowerCase() === typed;
    let ok = false;
    if (!account.disabled && typeof password === 'string' && password.length > 0 && password.length <= 200) {
      ({ ok } = await verifyPassword(password, account.pwHash, config.firebaseHash));
      // A phone keyboard often adds a space after the last character, as on the sign-in.
      if (!ok && password.trim() !== password && password.trim()) ({ ok } = await verifyPassword(password.trim(), account.pwHash, config.firebaseHash));
    }
    if (!sameName || !ok) {
      credFails.set(personId, [...credRecent(personId), Date.now()]);
      await sec.event(personId, 'COMPANION_CREDENTIALS_FAILED', { result: 'failure' });
      return { status: 401, body: { error: 'invalid-credentials' } };
    }
    credFails.delete(personId);
    return null;
  }

  /** Use Existing Credentials: the typed username and password are the account's. Fresh tokens (a recent sign-in) for what follows. */
  app.post('/v1/companion/credentials/verify', enabled, credLimit, auth, async (req, res) => {
    try {
      const refused = await checkOwnCredentials(req.personId, req.body?.username, req.body?.password);
      if (refused) return res.status(refused.status).json(refused.body);
      await sec.event(req.personId, 'COMPANION_CREDENTIALS_VERIFIED', { sessionId: req.sessionId, meta: { use: 'security-login' } });
      const person = await get('people', req.personId);
      res.json({ ok: true, username: person.data.username ?? null, credentialStamp: credentialStamp(req.personId, await store.getAccount(req.personId)), ...(await issue(req.personId, Date.now(), req.sessionId)) });
    } catch (e) { fail(res, e, 'credentials verify'); }
  });

  /**
   * Update Credentials: the current username and password first, then a new username, a new password or both. Valid in both apps at once. A new password ends
   * every other session (as GoPreach's own password change does) and the PINs / patterns made with the old one; this device gets fresh tokens.
   */
  app.post('/v1/companion/credentials/update', enabled, credLimit, auth, async (req, res) => {
    const b = req.body ?? {};
    const wantsName = typeof b.newUsername === 'string' && b.newUsername.trim() !== '';
    const wantsPassword = typeof b.newPassword === 'string' && b.newPassword !== '';
    if (!wantsName && !wantsPassword) return res.status(400).json({ error: 'nothing-to-change' });
    const newUsername = wantsName ? str(b.newUsername, 41) : null;
    if (wantsName && !USERNAME_RE.test(newUsername)) return res.status(422).json({ error: 'bad-username', message: 'A username has 3 to 40 letters, numbers, dots, dashes or underscores' });
    if (wantsPassword) {
      const weak = passwordProblem(b.newPassword);
      if (weak) return res.status(422).json(weak);
    }
    try {
      const refused = await checkOwnCredentials(req.personId, b.username, b.password);
      if (refused) return res.status(refused.status).json(refused.body);
      const pwHash = wantsPassword ? await hashPassword(b.newPassword) : null; // slow: before the transaction
      // The new username and the new password are written together or not at all: any failure keeps the current sign-in.
      const outcome = await store.transaction(async (tx) => {
        const person = await tx.get('people', req.personId);
        if (!personOk(person)) return { status: 403, body: { error: 'account-inactive' } };
        if (!(await tx.getAccount(req.personId))) return { status: 404, body: { error: 'no-credentials' } };
        const nameChanged = wantsName && newUsername !== person.data.username;
        if (nameChanged) {
          const taken = (await tx.list('people')).some((r) => r.id !== req.personId && String(r.data.username ?? '').toLowerCase() === newUsername.toLowerCase());
          if (taken) return { status: 409, body: { error: 'username-taken' } };
        }
        if (nameChanged || (wantsPassword && person.data.temporaryPassword != null)) {
          await tx.put('people', req.personId, { ...person.data, ...(nameChanged ? { username: newUsername } : {}), ...(wantsPassword ? { temporaryPassword: null } : {}) }, req.personId);
        }
        if (pwHash) await tx.setPassword(req.personId, pwHash);
        return { nameChanged, username: nameChanged ? newUsername : person.data.username };
      });
      if (outcome.status) return res.status(outcome.status).json(outcome.body);
      if (wantsPassword) {
        await store.notePasswordChanged?.(req.personId);
        // Every GoPreach sign-in made with the old password ends; this publisher's other MCT links stay (each asks for the new password at its next unlock).
        await store.deleteRefreshTokens(req.personId, { keepSessionIds: await sec.companionSessionIds(req.personId) });
        await quick?.revokeAll(req.personId);
        await sec.onPasswordChanged(req.personId, req.sessionId);
      }
      const what = [outcome.nameChanged && `username changed to "${outcome.username}"`, wantsPassword && 'password changed'].filter(Boolean).join(', ') || 'no change';
      await sec.event(req.personId, 'COMPANION_CREDENTIALS_UPDATED', { sessionId: req.sessionId, notify: true, meta: { usernameChanged: outcome.nameChanged, passwordChanged: wantsPassword } });
      await audit(store, req.personId, 'CREDENTIALS_UPDATED_FROM_COMPANION', 'Person', req.personId, `${what} from Ministry Coordinates Tracker`);
      res.json({ ok: true, username: outcome.username, usernameChanged: outcome.nameChanged, passwordChanged: wantsPassword, credentialStamp: credentialStamp(req.personId, await store.getAccount(req.personId)), ...(await issue(req.personId, Date.now(), req.sessionId)) });
    } catch (e) { fail(res, e, 'credentials update'); }
  });

  // GoPreach sign-up: an approved "signup" request becomes a username and password, once. Nothing is issued: the app then signs in with them like anyone else
  // (so new-device approval, two-factor and the device session all apply as for any sign-in).
  app.post('/v1/public/companion/signup', enabled, signupLimit, async (req, res) => {
    const username = str(req.body?.username, 40);
    try {
      const r = await ownRequest(req.body);
      if (!r) return res.status(404).json({ error: 'not-found' });
      const status = statusOf(r.data);
      if (purposeOf(r.data) !== 'signup' || status !== 'approved') return res.status(409).json({ error: 'not-approved', status });
      const bad = credentialProblem(username, req.body?.password);
      if (bad) return res.status(422).json(bad); // checked before the lock: a typo does not spend anything
      if (!take(r.id)) return res.status(409).json({ error: 'busy' });
      try {
        const fresh = await store.secGet('clink', r.id);
        if (!fresh || statusOf(fresh.data) !== 'approved') return res.status(409).json({ error: 'not-approved', status: fresh ? statusOf(fresh.data) : 'expired' });
        const refused = await createCredentials(r.personId, username, req.body?.password);
        if (refused) return res.status(refused.status).json(refused.body);
        await store.secPut('clink', r.id, r.personId, { ...fresh.data, status: 'redeemed', pollHash: sha256(newId()) });
        await sec.event(r.personId, 'SIGNUP_COMPLETED', { notify: true, meta: { username, device: fresh.data.device?.name ?? null } });
        await audit(store, fresh.data.decidedBy ?? r.personId, 'ACCOUNT_CREATED_FROM_SIGNUP', 'Person', r.personId, `username "${username}" set up from GoPreach sign-in (approved request)`);
        res.status(201).json({ ok: true, username });
      } finally { redeeming.delete(r.id); }
    } catch (e) { fail(res, e, 'signup'); }
  });
}
