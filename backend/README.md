# GoPreach backend (Hostinger Business Web Hosting)

A small Node.js + MySQL sync API that can replace Firestore as GoPreach's primary database.

**Status: step 1 of the migration — server, schema, sync endpoints, permissions for the drawing collections, and the
Firestore import script. The Android app still talks to Firebase; nothing is switched over yet.**

## How it works

The app already keeps every record as "collection + id + JSON" in its offline cache and uploads queued writes in an
outbox. The server mirrors that: a versioned document store with a global change sequence.

| Call | Purpose |
|---|---|
| `GET /v1/health` | liveness |
| `POST /v1/sync/push` | `{ ops: [{ collection, id, op: "set" \| "delete", data }] }` → a result per op (`ok` / `denied` / `invalid`). Each op is authorized on its own; one bad op never blocks the rest. |
| `GET /v1/sync/pull?since=<seq>&collections=a,b&limit=500` | everything changed after `seq` that the caller may read, deletes as tombstones, plus the next `cursor` and `hasMore`. The app polls this every 15–30 s while open (Business hosting has no reliable WebSockets). |

### Live updates (the change feed)

| Call | Purpose |
|---|---|
| `GET /v1/sync/watch?since=<seq or head>&collections=a,b&timeout=0..25` | Long-poll change feed. Holds the request up to `timeout` seconds until something the caller may read has changed after `since`, then answers `{ changed: [{ collection, count, deletes, ids }], cursor }` - **what** changed, never the contents (fetch those with `/pull`). Every row is authorized exactly like `/pull`, so nobody is told about a record they cannot read. `since=head` answers at once with the current position. Plain HTTP, so it works on Business hosting without WebSockets. |
| `POST /v1/sync/push` ops may carry `baseVersion` | Opt-in conflict check. A save built on an older version than the stored one is refused with `status: "conflict"`; a save of a document deleted since is refused with `status: "gone"` (a stale device cannot bring a deleted record back). Ops without `baseVersion` behave as before (a deliberate restore from Deleted Records has none). |

The website polls the feed through `/live/changes` and refreshes only the lists and the map that changed; the Android app waits on it (8 s holds) and pulls the moment something changes. Tests: `test/live.test.js`.

**Sign-in is GoPreach's own.** `POST /v1/auth/login` checks the password (scrypt) and returns a one-hour access token plus a rotating 90-day refresh
token (`src/accounts.js`); every other request carries the access token, signed with `AUTH_SECRET`. The person id is the sign-in address's part
before `@`. Accounts live in the `accounts` table; the 145 accounts that came from Firebase kept their password hashes and are converted to the
server's own format at their first sign-in (`scripts/import-auth.js`, `FIREBASE_HASH_*` settings). Nothing here depends on Firebase any more.

## Authorization

`src/policy/` is the server-side port of `docs/legacy-firebase/firestore.rules`.

* **Drawings** (`territoryDrawings`, `territoryDrawingAudits`, `territoryBounds`): `drawings.js`, role → congregation → FS Group → territory, bounding box for group-level users, append-only audits.
* **Every other collection**: `rules.js`, a faithful port of each `allow` in `docs/legacy-firebase/firestore.rules` (people, userAccessGrants, congregations, groups,
  roleAssignments, monthlyReports, owner-only planner / Bible text / credit hours / timer records, groupChats and messages,
  interestedPeople and visits, presence, dashboardModuleLayouts, deletedRecords, mapPins, territory assignments,
  creditHourCategories, appSettings, preachingTimeRecords, and the plain signed-in collections). `test/rules.test.js` has a test per rule.
* **Reads** follow the rules, then ONE addition: sensitive collections that carry a congregation (`CONGREGATION_SCOPED_READS` in
  `rules.js`) are filtered to the caller's own congregation (or a grant's scope). Firestore could not do this (it rejects a whole
  query instead of filtering rows); this server can. Remove a name from that set to loosen it.

### Endpoints beyond sync

| Call | Login | Purpose |
|---|---|---|
| `POST /v1/public/lookup-username` `{ username }` | none (30 per 10 min per IP) | `{ person }` for the sign-in screen, replacing Firestore's public read of `people` |
| `POST /v1/public/password-reset-request` `{ username }` | none (5 per hour per IP) | server builds the `passwordResetRequests` row; always 202 |
| `POST /v1/territory/save` | token | claim barangays for a group in one province; 409 `{ barangayName, takenByGroupName }` if taken |
| `POST /v1/territory/remove-group` `{ congregationId, groupId, provinceId }` | token | release everything a group holds in a province |
| `POST /v1/territory/remove` `{ assignmentId }` | token | delete one assignment and its claims |

Territory calls are the server version of the app's three Firestore transactions; every write transaction locks the sequence counter, so concurrent claims are serialized (tested).

### FS Group Activity Log (Ministry Coordinates Tracker)

What the publishers of an FS Group did, for that group's Overseer, Servant and Assistant only (`src/groupActivity.js`, tests: `test/groupActivity.test.js`).
Entries are written by the server, never by an app: when `/v1/sync/push` saves a householder record (added, updated, status changed, moved to / restored from
the Recycle Bin, deleted), a visit, a preaching time record or a submitted monthly report, and at every real sign-in (`createSession`). They live in
`security_docs` (kind `gactivity`), which the sync can neither read nor write (the `gactivity` collection name is refused). An entry holds the person, the
type, the time (an op's `at` or the document's `updatedAt` when believable, so offline changes keep their time), the record id, and the FS Group and
congregation of that moment; a change names the fields that changed, never their values. Kept about 13 months (hourly housekeeping).

| Call | Purpose |
|---|---|
| `GET /v1/companion/group-activity?member=&types=A,B&from=&to=&before=&limit=` | the caller's FS Group log, newest first (`next` pages); 403 `not-group-officer` for anyone who is not its Overseer, Servant or Assistant |
| `POST /v1/companion/activity` `{ events: [{ id, type: 'LOGIN', at, method }] }` | MCT's sign-ins made offline or online (only the caller's, only `LOGIN`, once per id) |

`/v1/companion/me` answers `groupActivity: { groupId, group }` to an officer (also one with a congregation-wide role), `null` to everyone else.

### Circuit Overseer: File Manager and Previous Manual Record

Private to the signed-in Circuit Overseer (or the Super-Admin); not part of the sync API, so phones never mirror it. Code: `coFiles.js`, `coManual.js`,
`coStore.js` (tables `co_folders`, `co_files`, `co_manual_imports`, `co_manual_sheets`; created by `npm run migrate` and on first start), `sheetSnapshot.js`, `excel.js`.
Tests: `test/co.test.js`.

| Call | Purpose |
|---|---|
| `GET /v1/co/files/list?folderId=&sort=&dir=`, `GET /tree`, `GET /search?q=` | browse, folder tree + storage used, search all folders by name |
| `POST /v1/co/files/folders`, `PATCH /folders/:id`, `DELETE /folders/:id[?confirm=1]` | folders (a non-empty one answers 409 `needsConfirm` first) |
| `PUT /v1/co/files/upload?name=&folderId=` (raw bytes) | upload one file: extension, declared type and first bytes must agree; no executables |
| `GET /v1/co/files/:id`, `GET /:id/download[?inline=1]`, `PATCH /:id`, `DELETE /:id` | details, download / preview (PDF, images, text only), rename / move, to the recycle bin |
| `POST /v1/co/files/bulk`, `GET /trash`, `POST /trash/restore`, `DELETE /trash[/:kind/:id]` | bulk move / delete, recycle bin |
| `GET /v1/co/manual/congregations` | the congregations on the caller's grant |
| `POST /v1/co/manual/preview`, `POST /v1/co/manual/import` | raw workbook body (or `?fileId=` of a File Manager file); `congregationId` and `visitDate=YYYY-MM-DD` are required; all-or-nothing |
| `GET /v1/co/manual/records?q=&page=&pageSize=` | congregation A-Z, then visit date newest first; searched on the server |
| `GET /v1/co/manual/imports`, `DELETE /v1/co/manual/imports/:id` | earlier imports |

Settings: `CO_FILE_MAX_MB` (default 25) and `CO_STORAGE_MB` (default 500). Excel is read with SheetJS 0.20.3 (installed from `cdn.sheetjs.com`, see
`package.json`; the npm registry only has an old vulnerable release). Formulas are never evaluated, macros never loaded.

### Not ported / still open

- [ ] Image / file upload and download endpoints (`files` table exists).
- [ ] Group chat unread counters were atomic increments in Firestore; here they are plain document updates.
- [ ] Hardening the rules file itself documents as deliberately coarse (e.g. any signed-in user can edit `schedules`, `territories`, `forwardRequests`).
- [ ] Testing the MySQL store against a real MySQL under load (tests use the in-memory store with the same contract).

## Run locally (no database needed)

```
cd backend
npm install
npm test                              # in-memory store
set STORE=memory&& set AUTH_MODE=dev&& npm start
```

## Deploy to Hostinger Business Web Hosting

1. **hPanel → Databases → Management:** create a MySQL database and user. Note the host (usually `localhost`), name, user.
2. **hPanel → Websites → your site → Node.js:** create a Node.js Web App, **Node 22**, entry file `src/server.js`,
   and upload this folder (ZIP of `backend/` without `node_modules` and without `.env`). Run *NPM install* there.
3. In the app's environment settings (or a `.env` file on the server — never in git) set the values from `.env.example`.
   `STORE` must be `mysql`; leave `AUTH_MODE` unset.
4. Create the tables once: *Run NPM script* → `migrate` (or run `npm run migrate` over SSH).
5. Point a subdomain at the app (e.g. `api.yourdomain.com`; Hostinger provides the HTTPS certificate) and check
   `https://api.yourdomain.com/v1/health`.
6. Import the data (from your PC, not the server): see `scripts/import-firestore.js`. Start with `--dry-run`.
7. Add a daily MySQL backup (hPanel → Backups, or a cron job running `mysqldump` to a folder outside `public_html`).

## Not done yet

- The **Android data layer** (a switch between Firebase and this API, repositories/outbox/mirror calling `/v1/sync/*`).
- **Image upload** endpoints (`files` table exists; profile/record images still use Firebase Storage).
- **Policy porting** (checklist above) and testing the MySQL store against a real MySQL (tests use the in-memory store
  with the same contract).
- Replacing Firebase Auth.
