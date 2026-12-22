import mysql from 'mysql2/promise';
import { congregationOf, pickUsername, subcollectionPattern } from './store.js';
import { MysqlCoData, attachCo } from './coStore.js';

/** MySQL implementation of the store contract (see store.js). */
export class MysqlStore {
  static async connect(db) {
    // A test never touches a real database, whatever the environment says.
    if (process.env.NODE_TEST_CONTEXT !== undefined) throw new Error('Tests never connect to a MySQL database (use the memory store)');
    const pool = mysql.createPool({
      host: db.host, port: db.port, user: db.user, password: db.password, database: db.database,
      waitForConnections: true, connectionLimit: 8, charset: 'utf8mb4',
      // JSON columns come back already parsed.
    });
    await pool.query('SELECT 1');
    // Uploaded files live in the database (the web server's folder is replaced on every deploy). Created on first start; safe to repeat.
    await pool.query(`CREATE TABLE IF NOT EXISTS file_blobs (
      path VARCHAR(500) NOT NULL PRIMARY KEY, token VARCHAR(64) NOT NULL, owner VARCHAR(190) NOT NULL, mime VARCHAR(100) NOT NULL,
      size_bytes INT NOT NULL, data LONGBLOB NOT NULL, updated_at BIGINT NOT NULL, UNIQUE KEY idx_token (token)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4`);
    // Sign-in accounts (the person id is the key) and the long-lived refresh tokens that keep a phone signed in. Created on first start.
    await pool.query(`CREATE TABLE IF NOT EXISTS accounts (
      person_id VARCHAR(190) NOT NULL PRIMARY KEY, pw_hash VARCHAR(400) NOT NULL, disabled TINYINT(1) NOT NULL DEFAULT 0,
      created_at BIGINT NOT NULL, updated_at BIGINT NOT NULL, last_login BIGINT NULL
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4`);
    // Temporary-password tracking: when the account first accepted its password (the temporary one, until it is changed) and when the person set their own. A new column is
    // filled once from last_login, so accounts that signed in before this existed read "temporary password used", not "never used".
    try { await pool.query('ALTER TABLE accounts ADD COLUMN first_login_at BIGINT NULL'); await pool.query('UPDATE accounts SET first_login_at = last_login WHERE last_login IS NOT NULL'); } catch (e) { if (e?.code !== 'ER_DUP_FIELDNAME') throw e; }
    try { await pool.query('ALTER TABLE accounts ADD COLUMN password_changed_at BIGINT NULL'); } catch (e) { if (e?.code !== 'ER_DUP_FIELDNAME') throw e; }
    // Passkeys: only the PUBLIC key is stored. credential_id is WebAuthn's base64url id.
    await pool.query(`CREATE TABLE IF NOT EXISTS passkeys (
      credential_id VARCHAR(512) NOT NULL PRIMARY KEY,
      person_id VARCHAR(190) NOT NULL,
      public_key TEXT NOT NULL,
      counter BIGINT NOT NULL DEFAULT 0,
      transports VARCHAR(200) NULL,
      name VARCHAR(100) NULL,
      created_at BIGINT NOT NULL,
      last_used_at BIGINT NULL,
      KEY idx_person (person_id)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4`);
    await pool.query(`CREATE TABLE IF NOT EXISTS refresh_tokens (
      token_hash CHAR(64) NOT NULL PRIMARY KEY, person_id VARCHAR(190) NOT NULL, auth_time BIGINT NOT NULL, expires_at BIGINT NOT NULL,
      KEY idx_person (person_id)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4`);
    try { await pool.query('ALTER TABLE refresh_tokens ADD COLUMN session_id VARCHAR(64) NULL'); } catch (e) { if (e?.code !== 'ER_DUP_FIELDNAME') throw e; }
    // The one active sign-in session of an account: its id rides inside the access token and every request is checked against it.
    await pool.query(`CREATE TABLE IF NOT EXISTS sessions (
      person_id VARCHAR(190) NOT NULL PRIMARY KEY, session_id VARCHAR(64) NOT NULL, device VARCHAR(120) NULL, created_at BIGINT NOT NULL, last_active_at BIGINT NOT NULL
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4`);
    await pool.query(`CREATE TABLE IF NOT EXISTS auth_challenges (
      id VARCHAR(64) NOT NULL PRIMARY KEY, person_id VARCHAR(190) NOT NULL, kind VARCHAR(30) NOT NULL, data TEXT NOT NULL, expires_at BIGINT NOT NULL,
      KEY idx_person_kind (person_id, kind)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4`);
    await pool.query(`CREATE TABLE IF NOT EXISTS security_docs (
      n BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, kind VARCHAR(16) NOT NULL, doc_id VARCHAR(100) NOT NULL, person_id VARCHAR(190) NOT NULL, data MEDIUMTEXT NOT NULL,
      created_at BIGINT NOT NULL, updated_at BIGINT NOT NULL, UNIQUE KEY uq_doc (kind, doc_id), KEY idx_person_kind (person_id, kind)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4`);
    await MysqlCoData.migrate(pool);
    return new MysqlStore(pool);
  }

  constructor(pool) { this.pool = pool; this.co = new MysqlCoData(pool); }

  static row(r) {
    const data = typeof r.data === 'string' ? JSON.parse(r.data) : r.data;
    return { data, version: r.version, seq: Number(r.seq), deleted: !!r.deleted };
  }

  async get(collection, id) {
    const [rows] = await this.pool.query('SELECT data, version, seq, deleted FROM documents WHERE collection = ? AND doc_id = ?', [collection, id]);
    return rows.length ? MysqlStore.row(rows[0]) : null;
  }

  /** Live (not deleted) documents of one collection, optionally only one congregation's. */
  async list(collection, congregationId, runner = this.pool) {
    const params = [collection];
    let where = 'collection = ? AND deleted = 0';
    if (congregationId !== undefined) { where += ' AND congregation_id = ?'; params.push(congregationId); }
    const [rows] = await runner.query(`SELECT doc_id, data, version, seq FROM documents WHERE ${where}`, params);
    return rows.map((r) => ({ id: r.doc_id, ...MysqlStore.row({ ...r, deleted: 0 }) }));
  }

  /** The people document for [username] (exact match first, else ignoring case and surrounding spaces; see pickUsername). */
  async findPersonByUsername(username) {
    const [rows] = await this.pool.query(
      "SELECT doc_id, data, version, seq FROM documents WHERE collection = 'people' AND deleted = 0 AND LOWER(TRIM(JSON_UNQUOTE(JSON_EXTRACT(data, '$.username')))) = LOWER(?) LIMIT 20",
      [String(username).trim()],
    );
    const hit = pickUsername(rows.map((r) => ({ id: r.doc_id, ...MysqlStore.row({ ...r, deleted: 0 }) })), username);
    return hit ? { id: hit.id, data: hit.data } : null;
  }

  /** All writes in one transaction that first locks the counter row, so sequence numbers follow commit order. */
  async transaction(fn) {
    const conn = await this.pool.getConnection();
    try {
      await conn.beginTransaction();
      const [[counter]] = await conn.query("SELECT value FROM counters WHERE name = 'seq' FOR UPDATE");
      let seq = Number(counter.value);
      const nextSeq = () => ++seq;
      const write = async (collection, id, data, deleted, actor) => {
        const [rows] = await conn.query('SELECT version FROM documents WHERE collection = ? AND doc_id = ? FOR UPDATE', [collection, id]);
        const version = (rows.length ? rows[0].version : 0) + 1;
        const s = nextSeq();
        await conn.query(
          `INSERT INTO documents (collection, doc_id, data, version, seq, deleted, congregation_id, updated_at, updated_by)
           VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
           ON DUPLICATE KEY UPDATE data = VALUES(data), version = VALUES(version), seq = VALUES(seq), deleted = VALUES(deleted),
             congregation_id = VALUES(congregation_id), updated_at = VALUES(updated_at), updated_by = VALUES(updated_by)`,
          [collection, id, JSON.stringify(data), version, s, deleted ? 1 : 0, congregationOf(collection, data), Date.now(), actor ?? null],
        );
        return { version, seq: s };
      };
      const tx = {
        get: async (collection, id) => {
          const [rows] = await conn.query('SELECT data, version, seq, deleted FROM documents WHERE collection = ? AND doc_id = ?', [collection, id]);
          return rows.length ? MysqlStore.row(rows[0]) : null;
        },
        list: (collection, congregationId) => this.list(collection, congregationId, conn),
        put: (collection, id, data, actor) => write(collection, id, data, false, actor),
        remove: async (collection, id, actor) => {
          const cur = await tx.get(collection, id);
          return write(collection, id, cur?.data ?? {}, true, actor);
        },
        // The sign-in account, in the same transaction as the documents: a username and its password change together or not at all.
        getAccount: async (personId) => {
          const [rows] = await conn.query('SELECT person_id, pw_hash, disabled FROM accounts WHERE person_id = ? FOR UPDATE', [personId]);
          return rows.length ? { personId: rows[0].person_id, pwHash: rows[0].pw_hash, disabled: !!rows[0].disabled } : null;
        },
        createAccount: async (personId, pwHash) => {
          const now = Date.now();
          const [res] = await conn.query('INSERT IGNORE INTO accounts (person_id, pw_hash, created_at, updated_at) VALUES (?, ?, ?, ?)', [personId, pwHash, now, now]);
          return res.affectedRows === 1;
        },
        setPassword: async (personId, pwHash) => {
          const now = Date.now();
          await conn.query('UPDATE accounts SET pw_hash = ?, updated_at = ?, password_changed_at = ? WHERE person_id = ?', [pwHash, now, now, personId]);
        },
      };
      const result = await fn(tx);
      await conn.query("UPDATE counters SET value = ? WHERE name = 'seq'", [seq]);
      await conn.commit();
      return result;
    } catch (e) {
      await conn.rollback();
      throw e;
    } finally {
      conn.release();
    }
  }

  /** The sequence number of the latest change (0 when there is none): where a new watcher starts. */
  async headSeq() {
    const [[row]] = await this.pool.query("SELECT value FROM counters WHERE name = 'seq'");
    return Number(row?.value ?? 0);
  }

  /** [subcollections]: patterns like "interestedPeople/*\/visits" (see subcollectionPattern), matched in addition to [collections]. */
  async changesSince(seq, { collections = null, subcollections = null, limit = 500 } = {}) {
    const params = [seq];
    let where = 'seq > ?';
    const any = [];
    if (collections?.length) { any.push(`collection IN (${collections.map(() => '?').join(',')})`); params.push(...collections); }
    for (const p of subcollections ?? []) { any.push('collection REGEXP ?'); params.push(subcollectionPattern(p)); }
    if (any.length) where += ` AND (${any.join(' OR ')})`;
    params.push(limit);
    const [rows] = await this.pool.query(
      `SELECT collection, doc_id, data, version, seq, deleted FROM documents WHERE ${where} ORDER BY seq ASC LIMIT ?`, params,
    );
    return rows.map((r) => ({ collection: r.collection, id: r.doc_id, ...MysqlStore.row(r) }));
  }

  /** Stores (or replaces) the file at [path]; the new random [token] is its public download address. */
  async putFile({ path, token, owner, mime, data }) {
    await this.pool.query(
      'INSERT INTO file_blobs (path, token, owner, mime, size_bytes, data, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE token = VALUES(token), owner = VALUES(owner), mime = VALUES(mime), size_bytes = VALUES(size_bytes), data = VALUES(data), updated_at = VALUES(updated_at)',
      [path, token, owner, mime, data.length, data, Date.now()],
    );
  }

  async getFileByToken(token) {
    const [rows] = await this.pool.query('SELECT mime, data FROM file_blobs WHERE token = ? LIMIT 1', [token]);
    return rows.length ? { mime: rows[0].mime, data: rows[0].data } : null;
  }

  async getFileByPath(path) {
    const [rows] = await this.pool.query('SELECT mime, data FROM file_blobs WHERE path = ? LIMIT 1', [path]);
    return rows.length ? { mime: rows[0].mime, data: rows[0].data } : null;
  }

  async getFileOwner(path) {
    const [rows] = await this.pool.query('SELECT owner FROM file_blobs WHERE path = ? LIMIT 1', [path]);
    return rows.length ? rows[0].owner : null;
  }

  async deleteFile(path) { await this.pool.query('DELETE FROM file_blobs WHERE path = ?', [path]); }

  // ---- sign-in accounts ----
  async getAccount(personId) {
    const [rows] = await this.pool.query('SELECT person_id, pw_hash, disabled FROM accounts WHERE person_id = ?', [personId]);
    return rows.length ? { personId: rows[0].person_id, pwHash: rows[0].pw_hash, disabled: !!rows[0].disabled } : null;
  }

  /** Creates the account; false when one already exists for [personId]. */
  async createAccount(personId, pwHash) {
    const now = Date.now();
    const [res] = await this.pool.query('INSERT IGNORE INTO accounts (person_id, pw_hash, created_at, updated_at) VALUES (?, ?, ?, ?)', [personId, pwHash, now, now]);
    return res.affectedRows === 1;
  }

  async setPassword(personId, pwHash) {
    await this.pool.query('UPDATE accounts SET pw_hash = ?, updated_at = ? WHERE person_id = ?', [pwHash, Date.now(), personId]);
  }

  // ---- passkeys ----
  static passkeyRow(r) {
    return {
      credentialId: r.credential_id, personId: r.person_id, publicKey: r.public_key, counter: Number(r.counter),
      transports: r.transports ? JSON.parse(r.transports) : [], name: r.name, createdAt: Number(r.created_at), lastUsedAt: r.last_used_at == null ? null : Number(r.last_used_at),
    };
  }

  async addPasskey(p) {
    await this.pool.query(
      'INSERT INTO passkeys (credential_id, person_id, public_key, counter, transports, name, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)',
      [p.credentialId, p.personId, p.publicKey, p.counter, JSON.stringify(p.transports ?? []), p.name ?? null, p.createdAt],
    );
  }

  async getPasskey(credentialId) {
    const [rows] = await this.pool.query('SELECT * FROM passkeys WHERE credential_id = ?', [credentialId]);
    return rows.length ? MysqlStore.passkeyRow(rows[0]) : null;
  }

  async listPasskeys(personId) {
    const [rows] = await this.pool.query('SELECT * FROM passkeys WHERE person_id = ? ORDER BY created_at', [personId]);
    return rows.map(MysqlStore.passkeyRow);
  }

  async updatePasskeyCounter(credentialId, counter) {
    await this.pool.query('UPDATE passkeys SET counter = ?, last_used_at = ? WHERE credential_id = ?', [counter, Date.now(), credentialId]);
  }

  async deletePasskey(personId, credentialId) {
    const [res] = await this.pool.query('DELETE FROM passkeys WHERE credential_id = ? AND person_id = ?', [credentialId, personId]);
    return res.affectedRows === 1;
  }

  async touchLogin(personId) { const now = Date.now(); await this.pool.query('UPDATE accounts SET last_login = ?, first_login_at = COALESCE(first_login_at, ?) WHERE person_id = ?', [now, now, personId]); }

  /** The person set their own password. */
  async notePasswordChanged(personId) { await this.pool.query('UPDATE accounts SET password_changed_at = ? WHERE person_id = ?', [Date.now(), personId]); }

  /** An administrator set a new temporary password: it has not been used yet. */
  async noteTemporaryPassword(personId) { await this.pool.query('UPDATE accounts SET first_login_at = NULL, password_changed_at = NULL WHERE person_id = ?', [personId]); }

  /** personId -> { disabled, firstLoginAt, lastLoginAt, passwordChangedAt } for every account (never a hash). */
  async accountUsage() {
    const [rows] = await this.pool.query('SELECT person_id, disabled, first_login_at, last_login, password_changed_at FROM accounts');
    const n = (v) => (v == null ? null : Number(v));
    return new Map(rows.map((r) => [r.person_id, { disabled: !!r.disabled, firstLoginAt: n(r.first_login_at), lastLoginAt: n(r.last_login), passwordChangedAt: n(r.password_changed_at) }]));
  }

  async addRefreshToken({ tokenHash, personId, authTime, expiresAt, sessionId = null }) {
    await this.pool.query('INSERT INTO refresh_tokens (token_hash, person_id, auth_time, expires_at, session_id) VALUES (?, ?, ?, ?, ?)', [tokenHash, personId, authTime, expiresAt, sessionId]);
    await this.pool.query('DELETE FROM refresh_tokens WHERE expires_at < ?', [Date.now()]);
  }

  /** Returns and removes the refresh token (each one is used once), or null when unknown / expired. */
  async takeRefreshToken(tokenHash) {
    const [rows] = await this.pool.query('SELECT person_id, auth_time, expires_at, session_id FROM refresh_tokens WHERE token_hash = ?', [tokenHash]);
    if (!rows.length) return null;
    const [res] = await this.pool.query('DELETE FROM refresh_tokens WHERE token_hash = ?', [tokenHash]);
    if (res.affectedRows !== 1 || Number(rows[0].expires_at) < Date.now()) return null;
    return { personId: rows[0].person_id, authTime: Number(rows[0].auth_time), sessionId: rows[0].session_id ?? null };
  }

  /** [keepSessionIds]: device sessions whose tokens stay (Ministry Coordinates Tracker links kept through a password change). */
  async deleteRefreshTokens(personId, { keepSessionIds = [] } = {}) {
    if (!keepSessionIds.length) return void (await this.pool.query('DELETE FROM refresh_tokens WHERE person_id = ?', [personId]));
    await this.pool.query('DELETE FROM refresh_tokens WHERE person_id = ? AND (session_id IS NULL OR session_id NOT IN (?))', [personId, keepSessionIds]);
  }

  // ---- short-lived sign-in challenges: a pending login request, an e-mail code (see loginApproval.js) ----
  async putChallenge(id, { personId, kind, data, expiresAt }) {
    await this.pool.query('REPLACE INTO auth_challenges (id, person_id, kind, data, expires_at) VALUES (?, ?, ?, ?, ?)', [id, personId, kind, JSON.stringify(data), expiresAt]);
    await this.pool.query('DELETE FROM auth_challenges WHERE expires_at < ?', [Date.now() - 3_600_000]);
  }
  _challenge(r) { return { id: r.id, personId: r.person_id, kind: r.kind, data: JSON.parse(r.data), expiresAt: Number(r.expires_at) }; }
  async getChallenge(id) {
    const [rows] = await this.pool.query('SELECT * FROM auth_challenges WHERE id = ? AND expires_at > ?', [id, Date.now()]);
    return rows.length ? this._challenge(rows[0]) : null;
  }
  async listChallenges(personId, kind) {
    const [rows] = await this.pool.query('SELECT * FROM auth_challenges WHERE person_id = ? AND kind = ? AND expires_at > ?', [personId, kind, Date.now()]);
    return rows.map((r) => this._challenge(r));
  }
  async deleteChallenge(id) { await this.pool.query('DELETE FROM auth_challenges WHERE id = ?', [id]); }
  /** Drops every challenge that expired more than `graceMs` ago; returns how many. */
  async purgeChallenges(graceMs = 3_600_000) { const [r] = await this.pool.query('DELETE FROM auth_challenges WHERE expires_at < ?', [Date.now() - graceMs]); return r.affectedRows ?? 0; }

  // ---- the one active sign-in session of an account (see accounts.js) ----
  async getSession(personId) {
    const [rows] = await this.pool.query('SELECT session_id, device, last_active_at FROM sessions WHERE person_id = ?', [personId]);
    return rows.length ? { sessionId: rows[0].session_id, device: rows[0].device, lastActiveAt: Number(rows[0].last_active_at) } : null;
  }

  /** Atomic: the row of the account is locked while it is decided, so two sign-ins at once cannot both get a session. */
  async claimSession(personId, { sessionId, device, now, idleMs, replace }) {
    const conn = await this.pool.getConnection();
    try {
      await conn.beginTransaction();
      const [made] = await conn.query('INSERT IGNORE INTO sessions (person_id, session_id, device, created_at, last_active_at) VALUES (?, ?, ?, ?, ?)', [personId, sessionId, device ?? null, now, now]);
      if (made.affectedRows === 1) { await conn.commit(); return { ok: true, replaced: false }; }
      const [rows] = await conn.query('SELECT device, last_active_at FROM sessions WHERE person_id = ? FOR UPDATE', [personId]);
      const cur = rows[0];
      if (cur && now - Number(cur.last_active_at) < idleMs && !replace) { await conn.rollback(); return { ok: false, active: { device: cur.device, lastActiveAt: Number(cur.last_active_at) } }; }
      await conn.query('REPLACE INTO sessions (person_id, session_id, device, created_at, last_active_at) VALUES (?, ?, ?, ?, ?)', [personId, sessionId, device ?? null, now, now]);
      await conn.commit();
      return { ok: true, replaced: true };
    } catch (e) {
      await conn.rollback().catch(() => {});
      throw e;
    } finally { conn.release(); }
  }

  async touchSession(personId, sessionId, now) { await this.pool.query('UPDATE sessions SET last_active_at = ? WHERE person_id = ? AND session_id = ?', [now, personId, sessionId]); }

  async endSession(personId, sessionId) {
    if (sessionId === undefined) await this.pool.query('DELETE FROM sessions WHERE person_id = ?', [personId]);
    else await this.pool.query('DELETE FROM sessions WHERE person_id = ? AND session_id = ?', [personId, sessionId]);
  }



  // ---- security documents: device sessions, 2FA settings, trusted devices and the append-only security log (see security.js) ----
  static secRow(r) { return { id: r.doc_id, personId: r.person_id, data: typeof r.data === 'string' ? JSON.parse(r.data) : r.data, createdAt: Number(r.created_at), updatedAt: Number(r.updated_at), n: Number(r.n) }; }
  async secPut(kind, id, personId, data) {
    const now = Date.now();
    await this.pool.query(
      'INSERT INTO security_docs (kind, doc_id, person_id, data, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE person_id = VALUES(person_id), data = VALUES(data), updated_at = VALUES(updated_at)',
      [kind, id, personId, JSON.stringify(data), now, now],
    );
  }
  async secGet(kind, id) { const [rows] = await this.pool.query('SELECT * FROM security_docs WHERE kind = ? AND doc_id = ?', [kind, id]); return rows.length ? MysqlStore.secRow(rows[0]) : null; }
  async secList(kind, personId, { limit = 500 } = {}) {
    const [rows] = await this.pool.query('SELECT * FROM security_docs WHERE kind = ? AND person_id = ? ORDER BY n DESC LIMIT ?', [kind, personId, limit]);
    return rows.map(MysqlStore.secRow);
  }
  async secListKind(kind, { limit = 1000, before = null } = {}) {
    const [rows] = await this.pool.query(`SELECT * FROM security_docs WHERE kind = ? ${before === null ? '' : 'AND n < ?'} ORDER BY n DESC LIMIT ?`, before === null ? [kind, limit] : [kind, before, limit]);
    return rows.map(MysqlStore.secRow);
  }
  async secDelete(kind, id) { await this.pool.query('DELETE FROM security_docs WHERE kind = ? AND doc_id = ?', [kind, id]); }
  /** Housekeeping: removes the documents of [kind] not written since [before] (ms). */
  async secPurgeKind(kind, before) { const [r] = await this.pool.query('DELETE FROM security_docs WHERE kind = ? AND updated_at < ?', [kind, before]); return r.affectedRows ?? 0; }
  async deleteRefreshTokensBySession(personId, sessionId) { await this.pool.query('DELETE FROM refresh_tokens WHERE person_id = ? AND session_id = ?', [personId, sessionId]); }

  async close() { await this.pool.end(); }
}

attachCo(MysqlStore);
