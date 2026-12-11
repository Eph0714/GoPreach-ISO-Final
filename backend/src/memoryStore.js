import { congregationOf, pickUsername, subcollectionPattern } from './store.js';
import { MemoryCoData, attachCo } from './coStore.js';

/** In-memory store with the same contract as MysqlStore — for tests and for running the API with no database. */
export class MemoryStore {
  constructor() {
    this.docs = new Map(); // "collection/id" -> { collection, id, data, version, seq, deleted, congregationId, updatedAt, updatedBy }
    this.seq = 0;
    this.queue = Promise.resolve();
    this.co = new MemoryCoData(); // the Circuit Overseer's File Manager and Previous Manual Record (see coStore.js)
  }

  key(collection, id) { return `${collection}/${id}`; }

  async get(collection, id) {
    const d = this.docs.get(this.key(collection, id));
    return d ? { data: structuredClone(d.data), version: d.version, seq: d.seq, deleted: d.deleted } : null;
  }

  /** Live (not deleted) documents of one collection, optionally only one congregation's. */
  async list(collection, congregationId) {
    return [...this.docs.values()]
      .filter((d) => d.collection === collection && !d.deleted && (congregationId === undefined || d.congregationId === congregationId))
      .map((d) => ({ id: d.id, data: structuredClone(d.data), version: d.version, seq: d.seq }));
  }

  /** The people document for [username] (exact match first, else ignoring case and surrounding spaces; see pickUsername). */
  async findPersonByUsername(username) {
    const people = [...this.docs.values()].filter((d) => d.collection === 'people' && !d.deleted).map((d) => ({ id: d.id, data: d.data }));
    const hit = pickUsername(people, username);
    return hit ? { id: hit.id, data: structuredClone(hit.data) } : null;
  }

  /** Writers run one at a time (like the MySQL counter row lock). */
  transaction(fn) {
    const run = this.queue.then(async () => {
      const staged = new Map();
      const tx = {
        get: async (collection, id) => {
          const k = this.key(collection, id);
          if (staged.has(k)) {
            const s = staged.get(k);
            return s ? { data: structuredClone(s.data), version: s.version, seq: s.seq, deleted: s.deleted } : null;
          }
          return this.get(collection, id);
        },
        list: async (collection, congregationId) => {
          const rows = new Map((await this.list(collection, congregationId)).map((r) => [r.id, r]));
          for (const [k, s] of staged) {
            if (!k.startsWith(collection + '/') || k.slice(collection.length + 1).includes('/')) continue;
            const id = k.slice(collection.length + 1);
            if (!s || s.deleted || (congregationId !== undefined && s.congregationId !== congregationId)) rows.delete(id);
            else rows.set(id, { id, data: structuredClone(s.data), version: s.version, seq: s.seq });
          }
          return [...rows.values()];
        },
        put: async (collection, id, data, actor) => this.stage(staged, collection, id, data, false, actor),
        remove: async (collection, id, actor) => {
          const cur = await tx.get(collection, id);
          return this.stage(staged, collection, id, cur?.data ?? {}, true, actor);
        },
        // Sign-in accounts change with the documents, at commit (see MysqlStore.transaction).
        getAccount: async (personId) => {
          if (accounts.has(personId)) { const a = accounts.get(personId); return { personId, pwHash: a.pwHash, disabled: !!a.disabled }; }
          return this.getAccount(personId);
        },
        createAccount: async (personId, pwHash) => {
          if (accounts.has(personId) || (this.accounts ??= new Map()).has(personId)) return false;
          accounts.set(personId, { pwHash, disabled: false });
          return true;
        },
        setPassword: async (personId, pwHash) => {
          const cur = accounts.get(personId) ?? (this.accounts ??= new Map()).get(personId);
          if (cur) accounts.set(personId, { ...cur, pwHash, passwordChangedAt: Date.now() });
        },
      };
      const accounts = new Map();
      const result = await fn(tx);
      for (const [k, v] of staged) this.docs.set(k, v);
      for (const [id, a] of accounts) (this.accounts ??= new Map()).set(id, a);
      return result;
    });
    this.queue = run.catch(() => {});
    return run;
  }

  stage(staged, collection, id, data, deleted, actor) {
    const k = this.key(collection, id);
    const prev = staged.get(k) ?? this.docs.get(k);
    const next = {
      collection, id, data: structuredClone(data), deleted,
      version: (prev?.version ?? 0) + 1,
      seq: ++this.seq,
      congregationId: congregationOf(collection, data),
      updatedAt: Date.now(),
      updatedBy: actor ?? null,
    };
    staged.set(k, next);
    return { version: next.version, seq: next.seq };
  }

  /** The sequence number of the latest change (0 when there is none): where a new watcher starts. */
  async headSeq() { return this.seq; }

  /** [subcollections]: patterns like "interestedPeople/*\/visits" (see subcollectionPattern), matched in addition to [collections]. */
  async changesSince(seq, { collections = null, subcollections = null, congregations = null, limit = 500 } = {}) {
    const patterns = (subcollections ?? []).map((p) => new RegExp(subcollectionPattern(p)));
    const wanted = (c) => (!collections && !patterns.length) || (collections ?? []).includes(c) || patterns.some((re) => re.test(c));
    return [...this.docs.values()]
      .filter((d) => d.seq > seq)
      .filter((d) => wanted(d.collection))
      .sort((a, b) => a.seq - b.seq)
      .slice(0, limit)
      .map((d) => ({ collection: d.collection, id: d.id, data: structuredClone(d.data), version: d.version, seq: d.seq, deleted: d.deleted }));
  }

  async putFile({ path, token, owner, mime, data }) { (this.files ??= new Map()).set(path, { token, owner, mime, data }); }

  async getFileByToken(token) {
    for (const f of (this.files ?? new Map()).values()) if (f.token === token) return { mime: f.mime, data: f.data };
    return null;
  }

  async getFileByPath(path) { const f = this.files?.get(path); return f ? { mime: f.mime, data: f.data } : null; }
  async getFileOwner(path) { return this.files?.get(path)?.owner ?? null; }

  async deleteFile(path) { this.files?.delete(path); }

  // ---- sign-in accounts ----
  async getAccount(personId) { const a = (this.accounts ??= new Map()).get(personId); return a ? { personId, pwHash: a.pwHash, disabled: !!a.disabled } : null; }

  async createAccount(personId, pwHash) {
    const m = (this.accounts ??= new Map());
    if (m.has(personId)) return false;
    m.set(personId, { pwHash, disabled: false });
    return true;
  }

  async setPassword(personId, pwHash) { const a = (this.accounts ??= new Map()).get(personId); if (a) a.pwHash = pwHash; }

  async touchLogin(personId) { const a = (this.accounts ??= new Map()).get(personId); if (a) { const now = Date.now(); a.lastLoginAt = now; a.firstLoginAt ??= now; } }

  async notePasswordChanged(personId) { const a = (this.accounts ??= new Map()).get(personId); if (a) a.passwordChangedAt = Date.now(); }

  async noteTemporaryPassword(personId) { const a = (this.accounts ??= new Map()).get(personId); if (a) { a.firstLoginAt = null; a.passwordChangedAt = null; } }

  async accountUsage() {
    return new Map([...(this.accounts ??= new Map())].map(([id, a]) => [id, { disabled: !!a.disabled, firstLoginAt: a.firstLoginAt ?? null, lastLoginAt: a.lastLoginAt ?? null, passwordChangedAt: a.passwordChangedAt ?? null }]));
  }

  // ---- passkeys (WebAuthn public keys; the private key never leaves the phone) ----
  async addPasskey(p) { (this.passkeys ??= new Map()).set(p.credentialId, { ...p, lastUsedAt: null }); }
  async getPasskey(credentialId) { const p = (this.passkeys ??= new Map()).get(credentialId); return p ? structuredClone(p) : null; }
  async listPasskeys(personId) { return [...(this.passkeys ??= new Map()).values()].filter((p) => p.personId === personId).map((p) => structuredClone(p)); }
  async updatePasskeyCounter(credentialId, counter) { const p = (this.passkeys ??= new Map()).get(credentialId); if (p) { p.counter = counter; p.lastUsedAt = Date.now(); } }
  async deletePasskey(personId, credentialId) {
    const m = (this.passkeys ??= new Map());
    const p = m.get(credentialId);
    if (!p || p.personId !== personId) return false;
    return m.delete(credentialId);
  }

  async addRefreshToken({ tokenHash, personId, authTime, expiresAt, sessionId = null }) { (this.refresh ??= new Map()).set(tokenHash, { personId, authTime, expiresAt, sessionId }); }

  async takeRefreshToken(tokenHash) {
    const m = (this.refresh ??= new Map());
    const r = m.get(tokenHash);
    m.delete(tokenHash);
    return r && r.expiresAt >= Date.now() ? { personId: r.personId, authTime: r.authTime, sessionId: r.sessionId ?? null } : null;
  }

  // ---- the one active sign-in session of an account (see accounts.js) ----
  async getSession(personId) { const s = (this.sessions ??= new Map()).get(personId); return s ? { ...s } : null; }

  /** Starts the account's session unless a live one exists (then { ok: false, active }); [replace] takes it over. No await inside, so two callers cannot both win. */
  async claimSession(personId, { sessionId, device, now, idleMs, replace }) {
    const m = (this.sessions ??= new Map());
    const cur = m.get(personId);
    const live = cur && now - cur.lastActiveAt < idleMs;
    if (live && !replace) return { ok: false, active: { device: cur.device, lastActiveAt: cur.lastActiveAt } };
    m.set(personId, { sessionId, device: device ?? null, createdAt: now, lastActiveAt: now });
    return { ok: true, replaced: !!cur };
  }

  async touchSession(personId, sessionId, now) { const s = (this.sessions ??= new Map()).get(personId); if (s && s.sessionId === sessionId) s.lastActiveAt = now; }

  /** Ends the session ([sessionId] given: only if it is still that one). */
  async endSession(personId, sessionId) {
    const m = (this.sessions ??= new Map());
    if (sessionId === undefined || m.get(personId)?.sessionId === sessionId) m.delete(personId);
  }

  // ---- short-lived sign-in challenges: a pending login request, an e-mail code (see loginApproval.js) ----
  async putChallenge(id, { personId, kind, data, expiresAt }) { (this.challenges ??= new Map()).set(id, { id, personId, kind, data: structuredClone(data), expiresAt }); }
  async getChallenge(id) { const c = (this.challenges ??= new Map()).get(id); return c && c.expiresAt > Date.now() ? structuredClone(c) : null; }
  async listChallenges(personId, kind) { return [...(this.challenges ??= new Map()).values()].filter((c) => c.personId === personId && c.kind === kind && c.expiresAt > Date.now()).map((c) => structuredClone(c)); }
  async deleteChallenge(id) { (this.challenges ??= new Map()).delete(id); }
  /** Drops every challenge that expired more than `graceMs` ago; returns how many. */
  async purgeChallenges(graceMs = 3_600_000) { const m = (this.challenges ??= new Map()); let n = 0; for (const [k, c] of m) if (c.expiresAt < Date.now() - graceMs) { m.delete(k); n += 1; } return n; }

  async deleteRefreshTokens(personId, { keepSessionIds = [] } = {}) {
    for (const [k, v] of (this.refresh ??= new Map())) if (v.personId === personId && !(v.sessionId && keepSessionIds.includes(v.sessionId))) this.refresh.delete(k);
  }

  // ---- security documents: device sessions, 2FA settings, trusted devices and the append-only security log (see security.js) ----
  // kind: 'dsession' | 'a2fa' | 'trusted' | 'secevent'. Documents are small JSON objects owned by one person.
  async secPut(kind, id, personId, data) {
    const m = (this.sec ??= new Map());
    const key = `${kind}/${id}`;
    const old = m.get(key);
    m.set(key, { kind, id, personId, data: structuredClone(data), createdAt: old?.createdAt ?? Date.now(), updatedAt: Date.now(), n: old?.n ?? (this.secN = (this.secN ?? 0) + 1) });
  }
  async secGet(kind, id) { const r = (this.sec ??= new Map()).get(`${kind}/${id}`); return r ? { id: r.id, personId: r.personId, data: structuredClone(r.data), createdAt: r.createdAt, updatedAt: r.updatedAt } : null; }
  async secList(kind, personId, { limit = 500 } = {}) {
    return [...(this.sec ??= new Map()).values()].filter((r) => r.kind === kind && r.personId === personId).sort((a, b) => b.n - a.n).slice(0, limit)
      .map((r) => ({ id: r.id, personId: r.personId, data: structuredClone(r.data), createdAt: r.createdAt, updatedAt: r.updatedAt }));
  }
  /** Every document of a kind, newest first (the Super Admin's views). */
  async secListKind(kind, { limit = 1000, before = null } = {}) {
    return [...(this.sec ??= new Map()).values()].filter((r) => r.kind === kind && (before === null || r.n < before)).sort((a, b) => b.n - a.n).slice(0, limit)
      .map((r) => ({ id: r.id, personId: r.personId, data: structuredClone(r.data), createdAt: r.createdAt, updatedAt: r.updatedAt, n: r.n }));
  }
  async secDelete(kind, id) { (this.sec ??= new Map()).delete(`${kind}/${id}`); }
  /** Housekeeping: removes the documents of [kind] not written since [before] (ms). */
  async secPurgeKind(kind, before) { const m = (this.sec ??= new Map()); let n = 0; for (const [k, r] of m) if (r.kind === kind && r.updatedAt < before) { m.delete(k); n += 1; } return n; }
  async deleteRefreshTokensBySession(personId, sessionId) { for (const [k, v] of (this.refresh ??= new Map())) if (v.personId === personId && v.sessionId === sessionId) this.refresh.delete(k); }

  async close() {}
}

attachCo(MemoryStore);
