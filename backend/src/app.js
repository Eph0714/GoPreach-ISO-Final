import express from 'express';
import { EventEmitter } from 'node:events';
import helmet from 'helmet';
import { authenticate } from './auth.js';
import { randomBytes } from 'node:crypto';
import { loadActor, authorizeWrite, canReadRow, loadGrant } from './policy/index.js';
import { rateLimit } from './rateLimit.js';
import { config } from './config.js';
import { mayViewTemporaryPassword } from './policy/rules.js';
import { mountFiles } from './files.js';
import { mountVoice } from './voice.js';
import { mountVision } from './vision.js';
import { mountAnnouncementFiles } from './announcementFiles.js';
import { mountPresence } from './presence.js';
import { mountLandmarks } from './landmarks.js';
import { mountPlaceSearch } from './placeSearch.js';
import { mountCoCongregations } from './coCongregations.js';
import { mountCoFiles } from './coFiles.js';
import { mountCoManual } from './coManual.js';
import { mountPublisherEdit } from './publisherEdit.js';
import { mountDuplicates, confirmedDuplicateOf } from './duplicates.js';
import { mountMinistryHistory, recordMinistryEvents } from './ministryHistory.js';
import { mountAppReleases } from './appReleases.js';
import { mountGroupActivity, activitiesFor, logActivities, memberGroupOf, activityTime } from './groupActivity.js';
import { mountAccounts } from './accounts.js';
import { companionScope, officerGroupOf } from './companion.js';
import { saveGroupTerritory, removeGroupTerritory, removeAssignment, validateSave } from './territory.js';

const MAX_OPS = 200;
const MAX_PULL = 1000;
const MAX_WATCH_SECONDS = 25;
// Top-level names, or subcollection paths like "interestedPeople/abc/visits".
const COLLECTION_RE = new RegExp("^[A-Za-z][A-Za-z0-9_]{0,63}(/[A-Za-z0-9_-]{1,100}/[A-Za-z][A-Za-z0-9_]{0,63})?$");
const ID_RE = /^[^/\\\s][^/\\]{0,189}$/;
const OP_ID_RE = /^[A-Za-z0-9_-]{8,64}$/;
// Also MCT's Account Management: Forgot Password (GoPreach's e-mail recovery), the reset request to the Admin, the recovery e-mail.
const COMPANION_CORS_PATH = /^\/v1\/(companion\/|public\/companion\/|sync\/push$|duplicates\/check$|security\/devices$|auth\/logout$|public\/recovery\/(request|verify|status|cancel|complete)$|public\/password-reset-request$|security\/status$|security\/recovery-email(\/verify)?$|map\/landmarks$)/;
/** The congregation's Meeting and Cart Assignment, which MCT shows read only. */
const MEETING_COLLECTIONS = new Set(['midweekMeetingSchedules', 'publicTalkSchedules', 'cartAssignments', 'meetingAssignmentSettings']);
/** My Planner, Field Service Report and Meeting and Cart Assignment collections the MCT web app may download with /v1/sync/pull (never householder records). */
const COMPANION_PULL_COLLECTIONS = new Set([
  'monthlyReports', 'plannerDays', 'monthlyPlannerGoals', 'weeklyPlannerGoals', 'yearlyPlannerGoals', 'ministryTimerSessions', 'creditHourRecords',
  'creditHourCategories', 'manualMinistryCounts', 'preachingTimeRecords', 'coFieldServiceMonthStatus', 'schedules', 'publisherCategoryHistory', 'preachingActivities',
  ...MEETING_COLLECTIONS,
  // the territory drawings of the congregation (MCT keeps its own FS Group's, read only)
  'territoryDrawings',
  // the person's own starred householder records (owner only: the read rules send only their own)
  'favorites',
]);
/** What /v1/companion/watch looks at: everything MCT downloads, plus people, FS Groups and role assignments (they can change whose records MCT may hold). */
/** The territory an FS Group holds: MCT reads it again (its place names come with /v1/companion/me) when the congregation's changes. */
const TERRITORY_ASSIGNMENT_COLLECTIONS = new Set(['territoryAssignments', 'territoryAssignmentBarangays']);
const COMPANION_WATCH_COLLECTIONS = ['interestedPeople', 'savedLocations', 'people', 'groups', 'roleAssignments', ...COMPANION_PULL_COLLECTIONS, ...TERRITORY_ASSIGNMENT_COLLECTIONS];
const COMPANION_VISITS_RE = /^interestedPeople\/([^/]+)\/visits$/;
const SCOPE_COLLECTIONS = new Set(['people', 'groups', 'roleAssignments']);
/** A /v1/sync/pull the web app may make: it names its collections, and every one is a ministry collection above. */
const companionPull = (req) => {
  if (req.path !== '/v1/sync/pull') return false;
  const names = String(req.query.collections ?? '').split(',').filter(Boolean);
  return names.length > 0 && names.every((c) => COMPANION_PULL_COLLECTIONS.has(c));
};
/** Fields only Ministry Coordinates Tracker writes (companion.js); kept on Searching / Return Visit / Bible Study records and their visits. */
export const COMPANION_FIELDS = ['visitedByNames', 'companionOrigin', 'dateFound'];
const keepsCompanionFields = (collection) => collection === 'interestedPeople' || /^interestedPeople\/[^/]+\/visits$/.test(collection);

const PIPELINE_STAGES = new Set(['SEARCHING', 'RETURN_VISIT', 'BIBLE_STUDY', 'UNASSIGNED_HH']);

/**
 * A visit keeps the householder's stage at the time it was made (`stageAtVisit`), so a month's Bible Study count does
 * not change when the householder's status changes later (MCT and GoPreach count a Bible Study visit by it, and fall
 * back to the current status only for older visits that have none). Stamped once: a new visit takes the stage its app
 * sent (made offline, it knows the stage of that moment), else the householder's current stage; every later write keeps
 * the first value, whatever the writing app sends or leaves out. Older visits without it are left without it (their
 * stage at the time is unknown).
 */
export async function withStageAtVisit(collection, data, existing, get) {
  const m = /^interestedPeople\/([^/]+)\/visits$/.exec(collection);
  if (!m || data == null) return data;
  if (existing && !existing.deleted) {
    const kept = existing.data?.stageAtVisit;
    if (kept == null) {
      const { stageAtVisit, ...rest } = data;
      return stageAtVisit === undefined ? data : rest;
    }
    return data.stageAtVisit === kept ? data : { ...data, stageAtVisit: kept };
  }
  if (PIPELINE_STAGES.has(data.stageAtVisit)) return data;
  const parent = await get('interestedPeople', m[1]);
  const stage = parent && !parent.deleted ? parent.data?.pipelineStage : null;
  const { stageAtVisit, ...rest } = data;
  return PIPELINE_STAGES.has(stage) ? { ...rest, stageAtVisit: stage } : rest;
}

/** Visit outcomes that count as a completed visit (the householder was met). MCT's completedVisitOutcomes: keep alike. */
export const COMPLETED_VISIT_OUTCOMES = new Set(['CALL_AGAIN', 'NEXT_TOPIC', 'BUSY']);
const MANILA_MS = 8 * 3600_000;
const dayOf = (ms) => Math.floor((Number(ms) + MANILA_MS) / 86_400_000);

/**
 * A Searching record becomes a Return Visit when a NEW completed visit gives it completed visits on two different days
 * (Asia/Manila). Same record (Date Found, details, visits kept); never the other way, never on an edit or a delete, never
 * an Unassigned House Holder or an Inactive record. Applied here so GoPreach, its website, older apps and MCT all agree,
 * whichever device sent the visit and in whatever order offline devices catch up. Returns the parent write, or null.
 */
export async function promoteAfterVisit(tx, collection, data, existing, actorId) {
  const m = /^interestedPeople\/([^/]+)\/visits$/.exec(collection);
  if (!m || !data || (existing && !existing.deleted) || !COMPLETED_VISIT_OUTCOMES.has(data.outcome)) return null;
  const parent = await tx.get('interestedPeople', m[1]);
  if (!parent || parent.deleted || parent.data?.pipelineStage !== 'SEARCHING' || parent.data?.status === 'INACTIVE') return null;
  const days = new Set((await tx.list(collection)).filter((v) => COMPLETED_VISIT_OUTCOMES.has(v.data?.outcome) && Number.isFinite(Number(v.data?.visitDate))).map((v) => dayOf(v.data.visitDate)));
  if (days.size < 2) return null;
  const now = Date.now();
  const before = parent.data;
  const after = { ...before, pipelineStage: 'RETURN_VISIT', stageEnteredAt: now, updatedAt: now };
  const written = await tx.put('interestedPeople', m[1], after, actorId);
  await recordMinistryEvents(tx, { collection: 'interestedPeople', id: m[1], op: 'set', before, after, version: written.version, actorId });
  return written;
}

/**
 * Builds the API. `store` is a MemoryStore or MysqlStore (see store.js).
 *
 *   GET  /v1/health
 *   POST /v1/sync/push   { ops: [{ collection, id, op: "set" | "delete", data? }] }
 *        -> { results: [{ collection, id, status: "ok" | "denied" | "invalid", version?, seq?, reason? }] }
 *        An op may carry "baseVersion" (the version the device last saw): if the stored document is newer the op is refused with
 *        status "conflict" (and { current: { version, deleted } }), and a document that was deleted since is never brought back by an op that
 *        carries it (status "gone"). Ops without it behave as they always did.
 *   GET  /v1/sync/pull?since=<seq>&collections=a,b&limit=500
 *        -> { changes: [{ collection, id, data, deleted, version, seq }], cursor, hasMore }
 *   GET  /v1/sync/watch?since=<seq|head>&collections=a,b&timeout=<0..25 seconds>
 *        -> { changed: [{ collection, count, deletes, ids }], cursor }   the change feed: WHAT changed that the caller may read (never the contents),
 *        held open until something changes (long poll: works on plain HTTP hosting). Fetch the changed collections with /pull.
 *   GET  /v1/companion/watch?since=<seq|head>&scope=<hash>&timeout=<0..25 seconds>
 *        -> { changed, cursor, scope, scopeChanged? }   Ministry Coordinates Tracker's change feed: only what that app holds for the
 *        person (their companion scope), never the contents; scopeChanged when their access changed (download again).
 *   POST /v1/public/lookup-username, /v1/public/password-reset-request   (no login, rate limited)
 *   POST /v1/territory/save | remove-group | remove                         (atomic barangay claims)
 *
 * Every push op is authorized individually (role → congregation → FS Group → territory); a denied op never writes
 * and never blocks the others. Every pull is filtered to what the caller may read.
 */
export function createApp(store, { devAuth = false, health = () => ({}), publicLimits = {}, authOptions = {}, voiceOptions = {}, landmarkService, placeSearchService, appReleases = {} } = {}) {
  const app = express();
  app.disable('x-powered-by');
  app.set('trust proxy', 1); // Hostinger's HTTPS proxy sits in front: use the real client address for rate limiting
  app.use(helmet());
  // The Ministry Coordinates Tracker web app (another origin) may call ONLY the companion endpoints and push; bearer tokens, never cookies.
  const companionOrigins = new Set(authOptions.companionOrigins ?? config.companionOrigins);
  app.use((req, res, next) => {
    const origin = req.headers.origin;
    if (!origin || !companionOrigins.has(origin) || !(COMPANION_CORS_PATH.test(req.path) || companionPull(req))) return next();
    res.set({ 'Access-Control-Allow-Origin': origin, Vary: 'Origin', 'Access-Control-Allow-Headers': 'Authorization, Content-Type', 'Access-Control-Allow-Methods': 'GET, POST, OPTIONS', 'Access-Control-Max-Age': '600' });
    if (req.method === 'OPTIONS') return res.status(204).end();
    next();
  });
  app.use(express.json({ limit: '2mb' }));

  app.get('/v1/health', (req, res) => res.json({ ok: true, ...health() }));

  // Every committed write wakes the watchers (the change feed below). One process: a short check interval covers anything this misses.
  const commits = new EventEmitter();
  commits.setMaxListeners(0);
  const runTransaction = store.transaction.bind(store);
  store.transaction = async (fn) => {
    const result = await runTransaction(fn);
    commits.emit('commit');
    return result;
  };

  const auth = authenticate({ devMode: devAuth, secret: authOptions.secret, store });
  // The authoritative date and time (never the caller's device clock): used to decide which service months may be reported.
  app.post('/v1/time', auth, (req, res) => res.json({ now: Date.now() }));

  // ---- No login needed ---------------------------------------------------------------------------------------------
  // Firestore let anyone read `people` and create password-reset requests, because a person cannot sign in before the app
  // has turned their username into a sign-in identity. These two endpoints replace that, rate limited per IP.
  const usernameOk = (u) => typeof u === 'string' && u.length > 0 && u.length <= 100;
  // The website calls from ONE server address for every visitor, so the cap is per address AND username (one person typing cannot lock out the rest),
  // with a much looser per-address cap against one address sweeping many usernames.
  const lookupPerName = rateLimit({ windowMs: 10 * 60_000, max: 30, key: (req) => `${req.ip}|${String(req.body?.username ?? '').toLowerCase().slice(0, 100)}`, ...publicLimits.lookup });
  const lookupSweep = rateLimit({ windowMs: 10 * 60_000, max: 1500, ...publicLimits.lookupSweep });
  const lookupLimit = (req, res, next) => lookupSweep(req, res, (err) => (err ? next(err) : lookupPerName(req, res, next)));
  const resetLimit = rateLimit({ windowMs: 60 * 60_000, max: 5, ...publicLimits.reset });

  /** POST { username } -> { person: { id, ...fields } | null }. The same person record Firestore returned to the sign-in screen. */
  app.post('/v1/public/lookup-username', lookupLimit, async (req, res) => {
    const username = req.body?.username;
    if (!usernameOk(username)) return res.status(400).json({ error: 'username is required' });
    try {
      const found = await store.findPersonByUsername(username);
      res.json({ person: found ? { ...found.data, id: found.id } : null });
    } catch (e) {
      console.error('lookup failed', e);
      res.status(500).json({ error: 'Server error' });
    }
  });

  /** POST { username } -> 202 always (it never reveals whether the username exists). Spec §4.5: the enrolling role sees the request. */
  app.post('/v1/public/password-reset-request', resetLimit, async (req, res) => {
    const username = req.body?.username;
    if (!usernameOk(username)) return res.status(400).json({ error: 'username is required' });
    try {
      const found = await store.findPersonByUsername(username);
      const id = randomBytes(15).toString('base64url');
      await store.transaction((tx) => tx.put('passwordResetRequests', id, {
        requestedUsername: username,
        personId: found?.id ?? null,
        targetPersonId: found?.data?.createdByPersonId ?? null,
        status: 'PENDING',
        requestedAt: Date.now(),
      }, 'public'));
      res.status(202).json({ ok: true });
    } catch (e) {
      console.error('password reset request failed', e);
      res.status(500).json({ error: 'Server error' });
    }
  });

  // ---- Territory assignment (atomic claims) -----------------------------------------------------------------------
  const HTTP = { success: 200, conflict: 409, denied: 403, error: 400 };
  const territory = (fn, validate = () => null) => async (req, res) => {
    const bad = validate(req.body);
    if (bad) return res.status(400).json({ status: 'error', message: bad });
    try {
      const result = await store.transaction(async (tx) => {
        const actor = await loadActor(req.personId, tx.get, tx.list);
        if (!actor.known) return { status: 'denied', message: 'Unknown user' };
        return fn(tx, actor, req.body);
      });
      res.status(HTTP[result.status] ?? 400).json(result);
    } catch (e) {
      console.error('territory request failed', e);
      res.status(500).json({ status: 'error', message: 'Server error' });
    }
  };
  /** POST the full desired barangay set for a group inside one province. 409 { barangayName, takenByGroupName } when one is taken. */
  app.post('/v1/territory/save', auth, territory(saveGroupTerritory, validateSave));
  app.post('/v1/territory/remove-group', auth, territory(removeGroupTerritory));
  app.post('/v1/territory/remove', auth, territory(removeAssignment));

  mountFiles(app, store, auth);
  mountVoice(app, store, auth, voiceOptions);
  mountVision(app, store, auth, voiceOptions.vision ?? {});
  mountAnnouncementFiles(app, store, auth);
  mountPresence(app, store, auth);
  mountLandmarks(app, auth, landmarkService);
  mountPlaceSearch(app, auth, placeSearchService);
  mountCoCongregations(app, store, auth);
  mountCoFiles(app, store, auth);
  mountCoManual(app, store, auth, { ai: authOptions.ai });
  mountAccounts(app, store, auth, authOptions);
  mountPublisherEdit(app, store, auth);
  mountDuplicates(app, store, auth);
  mountMinistryHistory(app, store, auth);
  mountGroupActivity(app, store, auth);
  mountAppReleases(app, appReleases);

  app.post('/v1/sync/push', auth, async (req, res) => {
    const ops = req.body?.ops;
    if (!Array.isArray(ops) || ops.length === 0 || ops.length > MAX_OPS) {
      return res.status(400).json({ error: `ops must be an array of 1..${MAX_OPS}` });
    }
    const results = [];
    // The FS Group Activity Log: the pusher's congregation and FS Group, looked up once per request and only when something is logged.
    let pusherGroup = null;
    const whereOf = async () => (pusherGroup ??= await memberGroupOf(store, req.personId));
    // A householder deleted in this request takes its visits with it: one "Deleted a householder record", not one line per visit.
    const deletedRecords = new Set(ops.filter((o) => o?.collection === 'interestedPeople' && o.op === 'delete').map((o) => String(o.id)));
    // One transaction per op: a rejected or malformed op can't poison the rest of the batch.
    for (const op of ops) {
      const { collection, id } = op ?? {};
      if (!COLLECTION_RE.test(collection ?? '') || !ID_RE.test(String(id ?? '')) || !['set', 'delete'].includes(op.op)) {
        results.push({ collection, id, status: 'invalid', reason: 'Bad collection, id or op' });
        continue;
      }
      if (op.op === 'set' && (typeof op.data !== 'object' || op.data === null || Array.isArray(op.data))) {
        results.push({ collection, id, status: 'invalid', reason: 'data must be an object' });
        continue;
      }
      // An op may carry an "opId" (the companion app's queue id): an op that already succeeded is answered from its first result, never applied twice.
      const opKey = typeof op.opId === 'string' && OP_ID_RE.test(op.opId) ? `${req.personId}:${op.opId}` : null;
      if (opKey) {
        const done = await store.secGet('cop', opKey).catch(() => null);
        if (done && done.personId === req.personId) { results.push({ collection, id, ...done.data.result, replayed: true }); continue; }
      }
      let logged = null; // what was written, for the FS Group Activity Log (after the commit)
      try {
        const result = await store.transaction(async (tx) => {
          const actor = await loadActor(req.personId, tx.get, tx.list);
          const existing = await tx.get(collection, id);
          // The GoPreach app rewrites whole records and drops fields it does not know: the fields only the companion app writes are kept when a write leaves them out.
          if (op.op === 'set' && existing && !existing.deleted && keepsCompanionFields(collection)) {
            const kept = Object.fromEntries(COMPANION_FIELDS.filter((k) => existing.data?.[k] !== undefined && !(k in op.data)).map((k) => [k, existing.data[k]]));
            if (Object.keys(kept).length) op.data = { ...op.data, ...kept };
          }
          // Someone who is never sent a person's temporary password saves the person without it: that must not erase it for the Admin, nor look like a change they are not allowed to make.
          // (It is cleared on the server when the person changes their own password; an Admin writing the record decides it themselves.)
          let data = op.data;
          if (op.op === 'set' && collection === 'people' && existing && !existing.deleted && existing.data?.temporaryPassword != null && !('temporaryPassword' in data) && !(await mayViewTemporaryPassword(actor, await loadGrant(req.personId, tx.get), id, tx.get))) {
            data = { ...data, temporaryPassword: existing.data.temporaryPassword };
          }
          if (op.op === 'set') data = await withStageAtVisit(collection, data, existing, tx.get);
          const verdict = await authorizeWrite(actor, op.op, collection, id, data, existing, tx.get);
          if (!verdict.ok) return { status: 'denied', reason: verdict.reason };
          // A device that says which version it last saw never overwrites a newer one, and never brings back a document that was deleted since.
          if (Number.isInteger(op.baseVersion) && existing && existing.version > op.baseVersion) {
            return existing.deleted
              ? { status: 'gone', reason: 'This record was deleted on another device.', current: { version: existing.version, deleted: true } }
              : { status: 'conflict', reason: 'This record was changed on another device.', current: { version: existing.version, deleted: false } };
          }
          // A NEW householder record that is the same person (name at least 98% alike + matching address) as an active saved one is
          // refused, whichever app sends it, also when it was made offline: "This householder is already assigned to [publisher]."
          if (op.op === 'set' && collection === 'interestedPeople' && (!existing || existing.deleted)) {
            let dup = await confirmedDuplicateOf(tx, id, data, [data.congregationId ?? null, actor.congregationId ?? null]);
            // The Overseer, Servant or Assistant of an FS Group may save it all the same, unless it is their own record already.
            if (dup && actor.congregationId && (await officerGroupOf(tx, tx.get, actor, actor.congregationId))) {
              dup = await confirmedDuplicateOf(tx, id, data, [data.congregationId ?? null, actor.congregationId], { onlyOwnedBy: actor.personId });
            }
            if (dup) return { status: 'denied', reason: dup.message, duplicate: dup };
          }
          if (op.op === 'delete') {
            if (!existing || existing.deleted) return { status: 'ok', version: existing?.version ?? 0, seq: existing?.seq ?? 0 };
            const removed = await tx.remove(collection, id, req.personId);
            await recordMinistryEvents(tx, { collection, id, op: 'delete', before: existing.data, after: null, version: removed.version, actorId: req.personId });
            logged = { before: existing.data, after: null };
            return { status: 'ok', ...removed };
          }
          const written = await tx.put(collection, id, data, req.personId);
          await recordMinistryEvents(tx, { collection, id, op: 'set', before: existing && !existing.deleted ? existing.data : null, after: data, version: written.version, actorId: req.personId });
          const promoted = await promoteAfterVisit(tx, collection, data, existing, req.personId);
          logged = { before: existing && !existing.deleted ? existing.data : null, after: data, promoted: promoted ? /^interestedPeople\/([^/]+)\/visits$/.exec(collection)?.[1] : null };
          return { status: 'ok', ...written };
        });
        results.push({ collection, id, ...result });
        // Saved: from here on nothing may add a second answer for this op (the apps match answers to ops by position).
        if (opKey && result.status === 'ok') await store.secPut('cop', opKey, req.personId, { result, at: Date.now() }).catch((e) => console.error('op id not saved', e.message));
        if (logged && result.status === 'ok') {
          try {
            const parentGone = !logged.after && deletedRecords.has(/^interestedPeople\/([^/]+)\/visits$/.exec(collection)?.[1]);
            const entries = parentGone ? [] : activitiesFor({ collection, id, before: logged.before, after: logged.after });
            if (logged.promoted) {
              entries.push({ type: 'STATUS_CHANGED', summary: 'Householder status automatically changed to Return Visit', recordId: logged.promoted, parentId: null,
                details: [{ label: 'From', value: 'Searching' }, { label: 'To', value: 'Return Visit' }] });
            }
            // The time it happened on the device (a change made offline arrives later), when believable.
            if (entries.length) {
              await logActivities(store, { actorId: req.personId, where: await whereOf().catch(() => null), key: `${collection}_${id}_v${result.version}`, at: activityTime([op.at, logged.after?.updatedAt]), entries });
            }
          } catch (e) {
            console.error('group activity not logged', collection, id, e?.message ?? e);
          }
        }
      } catch (e) {
        console.error('push op failed', collection, id, e);
        // A problem on this side, not in the change: "retry" tells the apps to keep it queued and send it again (the opId keeps that safe).
        results.push({ collection, id, status: 'invalid', reason: 'Server error', retry: true });
      }
    }
    res.json({ results });
  });

  app.get('/v1/sync/pull', auth, async (req, res) => {
    const since = Number.parseInt(String(req.query.since ?? '0'), 10);
    const limit = Math.min(Number.parseInt(String(req.query.limit ?? '500'), 10) || 500, MAX_PULL);
    const collections = req.query.collections ? String(req.query.collections).split(',').filter((c) => COLLECTION_RE.test(c)) : null;
    if (!Number.isFinite(since) || since < 0) return res.status(400).json({ error: 'since must be >= 0' });
    try {
      // Lookups made while judging one pull are cached for that pull (the same group or chat is checked for many rows).
      const cache = new Map();
      const get = (c, i) => {
        const key = c + '/' + i;
        if (!cache.has(key)) cache.set(key, store.get(c, i));
        return cache.get(key);
      };
      const actor = await loadActor(req.personId, get, (c, cong) => store.list(c, cong));
      if (!actor.known) return res.status(403).json({ error: 'Unknown user' });
      const grant = await loadGrant(req.personId, get);
      // Over-fetch a little so filtering rarely returns a short page; the cursor always advances past what was examined.
      const rows = await store.changesSince(since, { collections, limit: limit + 1 });
      const hasMore = rows.length > limit;
      const page = hasMore ? rows.slice(0, limit) : rows;
      const readable = await Promise.all(page.map((r) => canReadRow(actor, grant, r, get)));
      // A person's temporary password goes only to the Super Admin and that congregation's Admin; everyone else gets the record without it.
      const changes = await Promise.all(page
        .filter((_, i) => readable[i])
        .map(async (r) => {
          let data = r.deleted ? null : r.data;
          if (data && r.collection === 'people' && data.temporaryPassword != null && !(await mayViewTemporaryPassword(actor, grant, r.id, get))) {
            const { temporaryPassword, ...rest } = data;
            data = rest;
          }
          return { collection: r.collection, id: r.id, data, deleted: r.deleted, version: r.version, seq: r.seq };
        }));
      const cursor = page.length ? page[page.length - 1].seq : since;
      res.json({ changes, cursor, hasMore });
    } catch (e) {
      console.error('pull failed', e);
      res.status(500).json({ error: 'Server error' });
    }
  });

  // The change feed. Holds the request open (at most MAX_WATCH_SECONDS) until a change the caller may read exists after `since`, then answers which
  // collections and ids changed - never the contents - so a device pulls only what it needs. `since=head` answers at once with the current position.
  // Each row is authorized exactly as in /pull, so a person is never told that a record they may not read changed.
  app.get('/v1/sync/watch', auth, async (req, res) => {
    const collections = req.query.collections ? String(req.query.collections).split(',').filter((c) => COLLECTION_RE.test(c)) : null;
    const seconds = Math.max(0, Math.min(Number.parseInt(String(req.query.timeout ?? '0'), 10) || 0, MAX_WATCH_SECONDS));
    try {
      if (req.query.since === 'head') return res.json({ changed: [], cursor: await store.headSeq() });
      let since = Number.parseInt(String(req.query.since ?? '0'), 10);
      if (!Number.isFinite(since) || since < 0) return res.status(400).json({ error: 'since must be >= 0 or "head"' });
      const cache = new Map();
      const get = (c, i) => {
        const key = c + '/' + i;
        if (!cache.has(key)) cache.set(key, store.get(c, i));
        return cache.get(key);
      };
      const actor = await loadActor(req.personId, get, (c, cong) => store.list(c, cong));
      if (!actor.known) return res.status(403).json({ error: 'Unknown user' });
      const deadline = Date.now() + seconds * 1000;
      let closed = false;
      req.on('close', () => { closed = true; });
      for (;;) {
        cache.clear();
        const grant = await loadGrant(req.personId, get);
        const rows = await store.changesSince(since, { collections, limit: 500 });
        if (rows.length) {
          const readable = await Promise.all(rows.map((r) => canReadRow(actor, grant, r, get)));
          const byCollection = new Map();
          rows.forEach((r, i) => {
            if (!readable[i]) return;
            const e = byCollection.get(r.collection) ?? { collection: r.collection, count: 0, deletes: 0, ids: [] };
            e.count += 1;
            if (r.deleted) e.deletes += 1;
            if (e.ids.length < 50) e.ids.push(r.id);
            byCollection.set(r.collection, e);
          });
          const cursor = rows[rows.length - 1].seq;
          if (byCollection.size) return res.json({ changed: [...byCollection.values()], cursor });
          since = cursor; // nothing here for this person: move past it and keep waiting
        }
        if (closed || Date.now() >= deadline) return res.json({ changed: [], cursor: since });
        await new Promise((resolve) => {
          const done = () => { clearTimeout(timer); commits.off('commit', done); resolve(); };
          const timer = setTimeout(done, Math.min(3000, Math.max(0, deadline - Date.now())));
          commits.once('commit', done);
          req.once('close', done);
        });
      }
    } catch (e) {
      console.error('watch failed', e);
      if (!res.headersSent) res.status(500).json({ error: 'Server error' });
    }
  });

  // Ministry Coordinates Tracker's change feed: the same long poll as /v1/sync/watch, but over exactly what MCT downloads - its Householder Records
  // (the strict companion scope, as /v1/companion/pull), their visits, the person's saved locations, the My Planner / Field Service Report collections
  // (authorized as /v1/sync/pull), and the person's own account record. It never sends contents. "scope" is the scope hash MCT last saw: when the
  // person's scope changes (a group assignment, a privilege) the answer says so at once, so MCT re-checks what it may keep.
  app.get('/v1/companion/watch', auth, async (req, res) => {
    const seconds = Math.max(0, Math.min(Number.parseInt(String(req.query.timeout ?? '0'), 10) || 0, MAX_WATCH_SECONDS));
    const knownScope = typeof req.query.scope === 'string' && req.query.scope ? req.query.scope : null;
    try {
      const cache = new Map();
      const get = (c, i) => {
        const key = c + '/' + i;
        if (!cache.has(key)) cache.set(key, store.get(c, i));
        return cache.get(key);
      };
      const load = async () => {
        cache.clear();
        const actor = await loadActor(req.personId, get, (c, cong) => store.list(c, cong));
        const me = await get('people', req.personId);
        const active = actor.known && me && !me.deleted && (me.data?.accountStatus ?? 'ACTIVE') === 'ACTIVE';
        return active ? { actor, scope: await companionScope(store, get, actor), grant: await loadGrant(req.personId, get) } : null;
      };
      let who = await load();
      if (!who) return res.status(403).json({ error: 'account-inactive' });
      if (req.query.since === 'head') return res.json({ changed: [], cursor: await store.headSeq(), scope: who.scope.hash });
      let since = Number.parseInt(String(req.query.since ?? '0'), 10);
      if (!Number.isFinite(since) || since < 0) return res.status(400).json({ error: 'since must be >= 0 or "head"' });
      if (knownScope && knownScope !== who.scope.hash) return res.json({ changed: [], cursor: since, scope: who.scope.hash, scopeChanged: true });
      const deadline = Date.now() + seconds * 1000;
      let closed = false;
      req.on('close', () => { closed = true; });
      for (;;) {
        const rows = await store.changesSince(since, { collections: COMPANION_WATCH_COLLECTIONS, subcollections: ['interestedPeople/*/visits'], limit: 500 });
        if (rows.length) {
          // A change to a person or an FS Group can change whose records this person may hold: the scope is worked out again.
          if (rows.some((r) => SCOPE_COLLECTIONS.has(r.collection))) {
            who = await load();
            if (!who) return res.status(403).json({ error: 'account-inactive' });
            if (knownScope && knownScope !== who.scope.hash) return res.json({ changed: [], cursor: since, scope: who.scope.hash, scopeChanged: true });
          }
          const { actor, scope, grant } = who;
          const readable = await Promise.all(rows.map(async (r) => {
            if (r.collection === 'people') return r.id === req.personId;
            if (r.collection === 'groups' || r.collection === 'roleAssignments') return false;
            if (r.collection === 'savedLocations') return r.data?.publisherPersonId === req.personId;
            // Every congregation's schedules are readable by any signed-in user: only the person's own congregation's wake MCT.
            if (MEETING_COLLECTIONS.has(r.collection) || TERRITORY_ASSIGNMENT_COLLECTIONS.has(r.collection)) return !!actor.congregationId && r.data?.congregationId === actor.congregationId;
            if (r.collection === 'interestedPeople') return scope.visible(r.data);
            const m = COMPANION_VISITS_RE.exec(r.collection);
            if (m) { const parent = await get('interestedPeople', m[1]); return !!parent && scope.visible(parent.data); }
            return canReadRow(actor, grant, r, get);
          }));
          const byCollection = new Map();
          rows.forEach((r, i) => {
            if (!readable[i]) return;
            const name = COMPANION_VISITS_RE.test(r.collection) ? 'interestedPeople/*/visits' : r.collection;
            const e = byCollection.get(name) ?? { collection: name, count: 0, deletes: 0, ids: [] };
            e.count += 1;
            if (r.deleted) e.deletes += 1;
            if (e.ids.length < 50) e.ids.push(r.id);
            byCollection.set(name, e);
          });
          const cursor = rows[rows.length - 1].seq;
          if (byCollection.size) return res.json({ changed: [...byCollection.values()], cursor, scope: who.scope.hash });
          since = cursor; // nothing here for this person: move past it and keep waiting
          if (rows.length >= 500 && !closed && Date.now() < deadline) continue; // a full page: read the next one at once
        }
        if (closed || Date.now() >= deadline) return res.json({ changed: [], cursor: since, scope: who.scope.hash });
        await new Promise((resolve) => {
          const done = () => { clearTimeout(timer); commits.off('commit', done); resolve(); };
          const timer = setTimeout(done, Math.min(3000, Math.max(0, deadline - Date.now())));
          commits.once('commit', done);
          req.once('close', done);
        });
      }
    } catch (e) {
      console.error('companion watch failed', e);
      if (!res.headersSent) res.status(500).json({ error: 'Server error' });
    }
  });

  app.use((req, res) => res.status(404).json({ error: 'Not found' }));
  return app;
}
