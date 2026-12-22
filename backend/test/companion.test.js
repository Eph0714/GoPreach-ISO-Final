import { test, before, after } from 'node:test';
import assert from 'node:assert/strict';
import { MemoryStore } from '../src/memoryStore.js';
import { createApp } from '../src/app.js';
import { hashPassword } from '../src/passwords.js';
import { nameParts, nameMatches } from '../src/companion.js';

let store, server, base;
const SECRET = 'test-secret-test-secret-test-secret';
const put = (c, id, data) => store.transaction((tx) => tx.put(c, id, data, 'seed'));
const person = (firstName, lastName, extra = {}) => ({ firstName, lastName, isSuperAdmin: false, activeAdminRole: null, activeCongregationId: 'congA', accountStatus: 'ACTIVE', ...extra });

before(async () => {
  store = new MemoryStore();
  await put('congregations', 'congA', { name: 'Bayombong Congregation' });
  await put('congregations', 'congB', { name: 'Solano Congregation' });
  // Juan has no username or password (a publisher record without a user account).
  await put('people', 'juan01', person('Juan', 'Dela Cruz', { middleInitial: 'S' }));
  // Two different people with the same name, in two congregations.
  await put('people', 'maria1', person('Maria', 'Santos'));
  await put('people', 'maria2', person('Maria', 'Santos', { activeCongregationId: 'congB' }));
  await put('people', 'pedro1', person('Pedro', 'Reyes', { extensionName: 'Jr.' }));
  await put('people', 'other1', person('Ana', 'Lopez'));
  await put('people', 'go0001', person('Group', 'Overseer', { activeGroupId: 'g1' }));
  await put('people', 'sec001', person('Sec', 'Retary', { activeAdminRole: 'SECRETARY' }));
  await put('people', 'gone01', person('Inactive', 'Person', { accountStatus: 'INACTIVE' }));
  await put('groups', 'g1', { name: 'Group 1', congregationId: 'congA', overseerPersonId: 'go0001' });
  await put('groups', 'g2', { name: 'Group 2', congregationId: 'congA', overseerPersonId: 'sec001' });
  for (const [pid, gid] of [['juan01', 'g1'], ['go0001', 'g1'], ['other1', 'g2'], ['pedro1', 'g2']]) {
    await put('roleAssignments', `ra_${pid}`, { personId: pid, congregationId: 'congA', roleType: 'PUBLISHER:REGULAR_PUBLISHER', status: 'ACTIVE', groupId: gid });
  }
  await put('roleAssignments', 'ra_sec', { personId: 'sec001', congregationId: 'congA', roleType: 'ADMIN:SECRETARY', status: 'ACTIVE' });
  await store.createAccount('go0001', await hashPassword('Overseer1'));
  await store.createAccount('sec001', await hashPassword('Secretary1'));
  await store.createAccount('other1', await hashPassword('AnaLopez1'));
  // records
  await put('interestedPeople', 'hh_juan', { name: 'ROSA LIM', publisherPersonId: 'juan01', createdByPersonId: 'juan01', congregationId: 'congA', pipelineStage: 'RETURN_VISIT', gpsLat: 16.48, gpsLng: 121.15, gender: 'FEMALE', contact: '0917' });
  await put('interestedPeople/hh_juan/visits', 'v1', { interestedPersonId: 'hh_juan', visitDate: 1, outcome: 'BUSY', createdByPersonId: 'juan01', publisherPersonId: 'juan01' });
  await put('interestedPeople', 'hh_other', { name: 'BEN TAN', publisherPersonId: 'other1', createdByPersonId: 'other1', congregationId: 'congA', pipelineStage: 'SEARCHING' });
  await put('interestedPeople', 'hh_unassigned', { name: 'X', publisherPersonId: '', congregationId: 'congA', pipelineStage: 'UNASSIGNED_HH' });
  await put('interestedPeople', 'hh_congB', { name: 'Y', publisherPersonId: 'maria2', congregationId: 'congB', pipelineStage: 'SEARCHING' });
  await put('savedLocations', 'sl_juan', { publisherPersonId: 'juan01', lat: 1, lng: 2, remarks: 'corner store' });
  await put('savedLocations', 'sl_other', { publisherPersonId: 'other1', lat: 3, lng: 4, remarks: 'private' });
  server = createApp(store, { authOptions: { secret: SECRET, limits: { login: { max: 1000 }, companion: { match: { max: 1000 }, request: { max: 1000 }, poll: { max: 1000 }, signup: { max: 1000 } } } } }).listen(0);
  base = `http://127.0.0.1:${server.address().port}`;
});
after(() => server.close());

const call = (method, path, body, token) => fetch(`${base}${path}`, {
  method, headers: { 'content-type': 'application/json', ...(token ? { authorization: `Bearer ${token}` } : {}) }, ...(body ? { body: JSON.stringify(body) } : {}),
});
const post = (path, body, token) => call('POST', path, body, token);
const getJ = async (path, token) => { const r = await call('GET', path, null, token); return { status: r.status, body: await r.json() }; };
const login = async (id, password) => (await post('/v1/auth/login', { email: `${id}@gopreach.app`, password })).json();
const device = { id: 'mct-device-1', name: 'Test Phone', type: 'phone', os: 'Android', appVersion: '1.1.0' };

/** The whole link flow for [personId] (match → request → approval by [approver] → status). Returns the linked tokens. */
async function link(names, approverToken, pick = () => true) {
  const m = await (await post('/v1/public/companion/match', names)).json();
  const cand = m.candidates.find(pick);
  const r = await (await post('/v1/public/companion/link-request', { ref: cand.ref, device })).json();
  const pending = await getJ('/v1/companion/link-requests', approverToken);
  const mine = pending.body.requests.find((x) => x.id === r.requestId);
  assert.ok(mine, 'the approver sees the request');
  assert.equal((await post(`/v1/companion/link-requests/${r.requestId}/approve`, {}, approverToken)).status, 200);
  const s = await (await post('/v1/public/companion/link-status', { requestId: r.requestId, pollToken: r.pollToken })).json();
  assert.equal(s.status, 'approved');
  return { ...s, request: r };
}

test('names are normalized: case, spacing, accents, middle initial and suffix', () => {
  const typed = nameParts({ firstName: '  JUAN ', middleName: 'Santos', lastName: 'dela  cruz' });
  assert.ok(nameMatches(typed, { firstName: 'Juan', middleInitial: 'S', lastName: 'Dela Cruz' }));
  assert.ok(nameMatches(typed, { firstName: 'Juan', lastName: 'DelaCruz' }), 'no middle initial on the record: still a match');
  assert.ok(!nameMatches(typed, { firstName: 'Juan', middleInitial: 'P', lastName: 'Dela Cruz' }), 'a different middle initial is not');
  assert.ok(nameMatches(nameParts({ firstName: 'Pedro', lastName: 'Reyes Jr.' }), { firstName: 'Pedro', lastName: 'Reyes', extensionName: 'Jr.' }));
  assert.ok(!nameMatches(nameParts({ firstName: 'Pedro', lastName: 'Reyes Sr' }), { firstName: 'Pedro', lastName: 'Reyes', extensionName: 'Jr.' }));
  assert.ok(nameMatches(nameParts({ firstName: 'José', lastName: 'Ñiño' }), { firstName: 'Jose', lastName: 'Nino' }));
  assert.ok(!nameMatches(nameParts({ firstName: 'Juan', lastName: '' }), { firstName: 'Juan', lastName: 'Dela Cruz' }));
});

test('match never reveals a person id; identical names give one candidate per person; unknown and inactive give none', async () => {
  const two = await (await post('/v1/public/companion/match', { firstName: 'maria', lastName: 'SANTOS' })).json();
  assert.equal(two.candidates.length, 2);
  assert.deepEqual(two.candidates.map((c) => c.congregation).sort(), ['Bayombong Congregation', 'Solano Congregation']);
  assert.ok(two.candidates.every((c) => !JSON.stringify(c).includes('maria1') && !JSON.stringify(c).includes('maria2')));
  assert.equal((await (await post('/v1/public/companion/match', { firstName: 'Nobody', lastName: 'Here' })).json()).candidates.length, 0);
  assert.equal((await (await post('/v1/public/companion/match', { firstName: 'Inactive', lastName: 'Person' })).json()).candidates.length, 0);
  assert.equal((await post('/v1/public/companion/link-request', { ref: 'forged', device })).status, 400);
});

test('a link request needs an authorized approver; the tokens come once; no password account is needed', async () => {
  const sec = await login('sec001', 'Secretary1');
  const other = await login('other1', 'AnaLopez1');
  const m = await (await post('/v1/public/companion/match', { firstName: 'Juan', lastName: 'Dela Cruz' })).json();
  const r = await (await post('/v1/public/companion/link-request', { ref: m.candidates[0].ref, device })).json();
  // a plain publisher of another group may not approve it, and never sees it
  assert.ok(!(await getJ('/v1/companion/link-requests', other.accessToken)).body.requests.some((x) => x.id === r.requestId));
  assert.equal((await post(`/v1/companion/link-requests/${r.requestId}/approve`, {}, other.accessToken)).status, 403);
  // still pending: no tokens
  const pending = await (await post('/v1/public/companion/link-status', { requestId: r.requestId, pollToken: r.pollToken })).json();
  assert.deepEqual(pending, { status: 'pending' });
  assert.equal((await post('/v1/public/companion/link-status', { requestId: r.requestId, pollToken: 'wrong' })).status, 404);
  // the Secretary approves
  assert.equal((await post(`/v1/companion/link-requests/${r.requestId}/approve`, {}, sec.accessToken)).status, 200);
  const ok = await (await post('/v1/public/companion/link-status', { requestId: r.requestId, pollToken: r.pollToken })).json();
  assert.equal(ok.status, 'approved');
  assert.equal(ok.personId, 'juan01');
  assert.ok(ok.accessToken && ok.refreshToken);
  const again = await (await post('/v1/public/companion/link-status', { requestId: r.requestId, pollToken: r.pollToken })).json();
  assert.ok(!again.accessToken, 'the tokens are issued only once');
  // Juan has no account, yet the device renews its session through the companion refresh (and not through the password refresh)
  assert.equal((await post('/v1/auth/refresh', { refreshToken: ok.refreshToken })).status, 401);
});

test('a denied request gives no tokens; the group overseer may approve for their own group', async () => {
  const go = await login('go0001', 'Overseer1');
  const m = await (await post('/v1/public/companion/match', { firstName: 'Juan', lastName: 'Dela Cruz' })).json();
  const r = await (await post('/v1/public/companion/link-request', { ref: m.candidates[0].ref, device })).json();
  assert.equal((await post(`/v1/companion/link-requests/${r.requestId}/deny`, {}, go.accessToken)).status, 200);
  assert.deepEqual(await (await post('/v1/public/companion/link-status', { requestId: r.requestId, pollToken: r.pollToken })).json(), { status: 'denied' });
  const linked = await link({ firstName: 'Juan', lastName: 'Dela Cruz' }, go.accessToken);
  assert.equal(linked.personId, 'juan01');
});

test('refresh works without an account, and stops when the device is revoked or the publisher is made inactive', async () => {
  const sec = await login('sec001', 'Secretary1');
  const linked = await link({ firstName: 'Juan', lastName: 'Dela Cruz' }, sec.accessToken);
  const r1 = await post('/v1/companion/refresh', { refreshToken: linked.refreshToken });
  assert.equal(r1.status, 200);
  const t1 = await r1.json();
  assert.equal((await getJ('/v1/companion/me', t1.accessToken)).status, 200);
  // revoke the device session (as GoPreach's device management does)
  const s = await store.secGet('dsession', linked.sessionId);
  await store.secPut('dsession', s.id, s.personId, { ...s.data, status: 'revoked' });
  assert.equal((await getJ('/v1/companion/me', t1.accessToken)).status, 401, 'the access token is refused at once');
  assert.equal((await post('/v1/companion/refresh', { refreshToken: t1.refreshToken })).status, 401);
  // inactive publisher
  const linked2 = await link({ firstName: 'Juan', lastName: 'Dela Cruz' }, sec.accessToken);
  const p = await store.get('people', 'juan01');
  await put('people', 'juan01', { ...p.data, accountStatus: 'SUSPENDED' });
  const refused = await post('/v1/companion/refresh', { refreshToken: linked2.refreshToken });
  await put('people', 'juan01', { ...p.data, accountStatus: 'ACTIVE' });
  assert.equal(refused.status, 401);
  assert.equal((await getJ('/v1/companion/me', linked2.accessToken)).status, 401, 'the refused refresh also ended the device session');
});

test('me: congregation, FS Group, roles, scope and no credentials', async () => {
  const sec = await login('sec001', 'Secretary1');
  const linked = await link({ firstName: 'Juan', lastName: 'Dela Cruz' }, sec.accessToken);
  const me = (await getJ('/v1/companion/me', linked.accessToken)).body;
  assert.equal(me.personId, 'juan01');
  assert.equal(me.congregation, 'Bayombong Congregation');
  assert.equal(me.group, 'Group 1');
  assert.deepEqual(me.roles, ['PUBLISHER:REGULAR_PUBLISHER']);
  assert.equal(me.scope.kind, 'own');
  assert.equal(me.hasCredentials, false);
  assert.ok(me.validUntil > Date.now());
  assert.equal(me.groupMembers, null, 'a publisher gets no member list');
  assert.equal(me.groupRole, null);
});

test('me: an FS Group Overseer gets the role and the group\'s publishers (Group House Holder Record); a congregation-wide role does not', async () => {
  const go = await login('go0001', 'Overseer1');
  const me = (await getJ('/v1/companion/me', go.accessToken)).body;
  assert.equal(me.scope.kind, 'group');
  assert.equal(me.groupRole, 'OVERSEER');
  assert.deepEqual(me.groupMembers.map((m) => m.personId).sort(), ['go0001', 'juan01']);
  const juan = me.groupMembers.find((m) => m.personId === 'juan01');
  assert.deepEqual([juan.firstName, juan.middleInitial, juan.lastName], ['Juan', 'S', 'Dela Cruz']);
  assert.ok(!me.groupMembers.some((m) => m.personId === 'other1'), 'never a publisher of another group');
  const sec = await login('sec001', 'Secretary1');
  const wide = (await getJ('/v1/companion/me', sec.accessToken)).body;
  assert.equal(wide.scope.kind, 'congregation');
  assert.equal(wide.groupMembers, null);
});

test('a Group Assistant who never switched to a group role in GoPreach (no activeGroupId) still gets the FS Group scope', async () => {
  // As on the live data: the slot is on the group record, the person's role assignment is a publisher one.
  await put('people', 'ga0001', person('Group', 'Assistant'));
  await put('people', 'mem301', person('Member', 'Three'));
  await put('groups', 'g3', { name: 'FS GROUP 3', congregationId: 'congA', status: 'ACTIVE', assistantPersonId: 'ga0001' });
  for (const pid of ['ga0001', 'mem301']) {
    await put('roleAssignments', `ra_${pid}`, { personId: pid, congregationId: 'congA', roleType: 'PUBLISHER:AUXILIARY_PIONEER', status: 'ACTIVE', groupId: 'g3' });
  }
  await put('interestedPeople', 'hh_mem301', { name: 'LINA CRUZ', publisherPersonId: 'mem301', createdByPersonId: 'mem301', congregationId: 'congA', pipelineStage: 'BIBLE_STUDY' });
  await store.createAccount('ga0001', await hashPassword('Assistant1'));
  const ga = await login('ga0001', 'Assistant1');
  const me = (await getJ('/v1/companion/me', ga.accessToken)).body;
  assert.equal(me.scope.kind, 'group');
  assert.equal(me.groupRole, 'ASSISTANT');
  assert.equal(me.group, 'FS GROUP 3');
  assert.deepEqual(me.groupMembers.map((m) => m.personId).sort(), ['ga0001', 'mem301']);
  const pulled = (await getJ('/v1/companion/pull?since=0', ga.accessToken)).body.changes.map((c) => `${c.collection}:${c.id}`);
  assert.ok(pulled.includes('interestedPeople:hh_mem301'), 'a member\'s record');
  assert.ok(!pulled.includes('interestedPeople:hh_juan'), 'never another group\'s');
  // An inactive group gives no scope.
  await put('groups', 'g3', { name: 'FS GROUP 3', congregationId: 'congA', status: 'INACTIVE', assistantPersonId: 'ga0001' });
  assert.equal((await getJ('/v1/companion/me', ga.accessToken)).body.scope.kind, 'own');
  await put('groups', 'g3', { name: 'FS GROUP 3', congregationId: 'congA', status: 'ACTIVE', assistantPersonId: 'ga0001' });
});

test('me: the person\'s own FS Group territory (place names only), never another group\'s', async () => {
  await put('territoryAssignments', 'ta1', { congregationId: 'congA', groupId: 'g1', provinceId: 50, provinceName: 'Nueva Vizcaya', muncityId: 5012, muncityName: 'Solano' });
  await put('territoryAssignmentBarangays', 'tb1', { congregationId: 'congA', assignmentId: 'ta1', groupId: 'g1', provinceId: 50, muncityId: 5012, muncityName: 'Solano', barangayId: 501201, barangayName: 'Roxas' });
  await put('territoryAssignments', 'ta2', { congregationId: 'congA', groupId: 'g2', provinceId: 50, provinceName: 'Nueva Vizcaya', muncityId: 5003, muncityName: 'Bayombong' });
  await put('territoryAssignmentBarangays', 'tb2', { congregationId: 'congA', assignmentId: 'ta2', groupId: 'g2', provinceId: 50, muncityId: 5003, muncityName: 'Bayombong', barangayId: 500301, barangayName: 'Don Mariano Marcos' });
  const go = await login('go0001', 'Overseer1');
  const me = (await getJ('/v1/companion/me', go.accessToken)).body;
  assert.deepEqual(me.territories, [{ provinceId: 50, province: 'Nueva Vizcaya', municipalityId: 5012, municipality: 'Solano', barangayId: 501201, barangay: 'Roxas' }]);
  const sec = await login('sec001', 'Secretary1');
  const wide = (await getJ('/v1/companion/me', sec.accessToken)).body;
  assert.ok(!wide.territories.some((t) => t.municipality === 'Solano'), 'not a member of g1: no g1 territory');
  assert.equal(me.groupColor, null, 'a group with no colour set');
  await put('groups', 'g1', { name: 'Group 1', congregationId: 'congA', overseerPersonId: 'go0001', color: '#1e88e5' });
  assert.equal((await getJ('/v1/companion/me', go.accessToken)).body.groupColor, '#1E88E5', 'the FS Group\'s own colour');
});

test('report-log: a group officer\'s consolidated report is audited (counts only); nobody else may write one', async () => {
  const go = await login('go0001', 'Overseer1');
  const body = { action: 'export', scope: 'Entire Field Service Group', content: 'Include Complete Visit History', format: 'pdf', publishers: 2, householders: 1, visits: 1, offline: true };
  assert.equal((await post('/v1/companion/report-log', body, go.accessToken)).status, 200);
  const rows = (await store.list('auditLog')).map((r) => r.data).filter((d) => d.action === 'GROUP_REPORT_EXPORTED');
  assert.equal(rows.length, 1);
  assert.equal(rows[0].actorPersonId, 'go0001');
  assert.equal(rows[0].targetId, 'g1');
  assert.match(rows[0].details, /Entire Field Service Group.*2 publishers, 1 householders, 1 visits, from records on the phone/);
  const sec = await login('sec001', 'Secretary1');
  assert.equal((await post('/v1/companion/report-log', body, sec.accessToken)).status, 403, 'a congregation-wide role has no group report');
  assert.equal((await post('/v1/companion/report-log', body)).status, 401);
  // Anyone linked may note an export of their own records, about themselves only.
  assert.equal((await post('/v1/companion/report-log', { ...body, kind: 'personal', scope: 'all', publishers: 1 }, sec.accessToken)).status, 200);
  const own = (await store.list('auditLog')).map((r) => r.data).filter((d) => d.action === 'REPORT_EXPORTED');
  assert.equal(own.length, 1);
  assert.equal(own[0].actorPersonId, 'sec001');
  assert.equal(own[0].targetId, 'sec001');
});

test('pull is strictly scoped: own records for a publisher, the group for its overseer, the congregation for the Secretary', async () => {
  const sec = await login('sec001', 'Secretary1');
  const go = await login('go0001', 'Overseer1');
  const linked = await link({ firstName: 'Juan', lastName: 'Dela Cruz' }, sec.accessToken);
  const ids = (b) => b.changes.map((c) => `${c.collection}:${c.id}`).sort();

  const own = (await getJ('/v1/companion/pull?since=0', linked.accessToken)).body;
  assert.deepEqual(ids(own), ['interestedPeople/hh_juan/visits:v1', 'interestedPeople:hh_juan', 'savedLocations:sl_juan']);

  const group = (await getJ('/v1/companion/pull?since=0', go.accessToken)).body;
  assert.ok(ids(group).includes('interestedPeople:hh_juan'), 'a member of the overseer\'s group');
  assert.ok(!ids(group).includes('interestedPeople:hh_other'), 'another group');
  assert.ok(!ids(group).includes('savedLocations:sl_juan'), 'saved locations are private');

  const wide = (await getJ('/v1/companion/pull?since=0', sec.accessToken)).body;
  assert.ok(ids(wide).includes('interestedPeople:hh_juan') && ids(wide).includes('interestedPeople:hh_other'));
  assert.ok(!ids(wide).includes('interestedPeople:hh_congB'), 'never another congregation');
  assert.ok(!ids(wide).includes('interestedPeople:hh_unassigned'), 'never an Unassigned House Holder');
  assert.notEqual(own.scopeHash, wide.scopeHash);
  assert.match(own.rules, /^[0-9a-f]{12}$/, 'the version of the write rules, for sending refused changes again after they change');
  assert.equal(own.rules, wide.rules, 'the same for everyone');
});

test('visible: a transferred or deleted record is reported gone', async () => {
  const sec = await login('sec001', 'Secretary1');
  const linked = await link({ firstName: 'Juan', lastName: 'Dela Cruz' }, sec.accessToken);
  await put('interestedPeople', 'hh_move', { name: 'MOVER', publisherPersonId: 'juan01', congregationId: 'congA', pipelineStage: 'SEARCHING' });
  let v = await (await post('/v1/companion/visible', { ids: ['hh_juan', 'hh_move', 'hh_other'] }, linked.accessToken)).json();
  assert.deepEqual(v.gone, ['hh_other']);
  const m = await store.get('interestedPeople', 'hh_move');
  await put('interestedPeople', 'hh_move', { ...m.data, publisherPersonId: 'other1' });
  v = await (await post('/v1/companion/visible', { ids: ['hh_juan', 'hh_move'] }, linked.accessToken)).json();
  assert.deepEqual(v.gone, ['hh_move']);
});

test('writes go through the existing push rules; opId replays never apply twice; companion fields survive a GoPreach save', async () => {
  const sec = await login('sec001', 'Secretary1');
  const linked = await link({ firstName: 'Juan', lastName: 'Dela Cruz' }, sec.accessToken);
  const visit = { interestedPersonId: 'hh_juan', visitDate: Date.UTC(2026, 10, 3), outcome: 'CALL_AGAIN', topicDiscussed: 'from MCT', createdByPersonId: 'juan01', publisherPersonId: 'juan01', visitedByNames: 'JUAN DELA CRUZ, ANA LOPEZ', companionOrigin: 'mct' };
  const op = { collection: 'interestedPeople/hh_juan/visits', id: 'v_mct_1', op: 'set', data: visit, opId: 'op-0000000001' };
  const first = await (await post('/v1/sync/push', { ops: [op] }, linked.accessToken)).json();
  assert.equal(first.results[0].status, 'ok');
  const v1 = (await store.get(op.collection, op.id)).version;
  const replay = await (await post('/v1/sync/push', { ops: [op] }, linked.accessToken)).json();
  assert.equal(replay.results[0].status, 'ok');
  assert.equal(replay.results[0].replayed, true);
  assert.equal((await store.get(op.collection, op.id)).version, v1, 'not written a second time');
  // the GoPreach app saves the visit without the fields it does not know
  const { visitedByNames, companionOrigin, ...gopreachCopy } = visit;
  const g = await (await post('/v1/sync/push', { ops: [{ collection: op.collection, id: op.id, op: 'set', data: { ...gopreachCopy, topicDiscussed: 'edited in GoPreach' } }] }, linked.accessToken)).json();
  assert.equal(g.results[0].status, 'ok');
  const stored = (await store.get(op.collection, op.id)).data;
  assert.equal(stored.topicDiscussed, 'edited in GoPreach');
  assert.equal(stored.visitedByNames, 'JUAN DELA CRUZ, ANA LOPEZ');
  // a stale write is a conflict, as before
  const stale = await (await post('/v1/sync/push', { ops: [{ ...op, opId: 'op-0000000002', baseVersion: v1 - 1 }] }, linked.accessToken)).json();
  assert.equal(stale.results[0].status, 'conflict');
  // a record outside the caller's congregation is still denied
  const denied = await (await post('/v1/sync/push', { ops: [{ collection: 'interestedPeople', id: 'hh_new_b', op: 'set', data: { name: 'Z', publisherPersonId: 'juan01', congregationId: 'congB', pipelineStage: 'SEARCHING' } }] }, linked.accessToken)).json();
  assert.equal(denied.results[0].status, 'denied');
});

test('credentials created from the companion app work for the GoPreach sign-in, once, with a free username', async () => {
  const sec = await login('sec001', 'Secretary1');
  const linked = await link({ firstName: 'Pedro', lastName: 'Reyes Jr' }, sec.accessToken);
  assert.equal(linked.personId, 'pedro1');
  assert.equal((await post('/v1/companion/credentials', { username: 'x', password: 'abc' }, linked.accessToken)).status, 422);
  await put('people', 'other1', { ...(await store.get('people', 'other1')).data, username: 'pedro.reyes' });
  assert.equal((await post('/v1/companion/credentials', { username: 'Pedro.Reyes', password: 'GoodPass1' }, linked.accessToken)).status, 409, 'taken, ignoring case');
  const made = await post('/v1/companion/credentials', { username: 'preyes', password: 'GoodPass1' }, linked.accessToken);
  assert.equal(made.status, 201);
  const lookup = await (await post('/v1/public/lookup-username', { username: 'preyes' })).json();
  assert.equal(lookup.person.id, 'pedro1');
  const signIn = await post('/v1/auth/login', { email: 'pedro1@gopreach.app', password: 'GoodPass1' });
  assert.equal(signIn.status, 200, 'the new password signs in to GoPreach');
  assert.equal((await post('/v1/companion/credentials', { username: 'another', password: 'GoodPass1' }, linked.accessToken)).status, 409, 'only once');
  const me = (await getJ('/v1/companion/me', linked.accessToken)).body;
  assert.equal(me.hasCredentials, true);
  assert.equal(me.username, 'preyes');
});

test('CORS: only the Ministry Coordinates Tracker web origin, only on the companion endpoints and push', async () => {
  const pre = (path, origin) => fetch(`${base}${path}`, { method: 'OPTIONS', headers: { origin, 'access-control-request-method': 'POST', 'access-control-request-headers': 'authorization, content-type' } });
  const ok = await pre('/v1/companion/pull', 'https://eph0714.github.io');
  assert.equal(ok.status, 204);
  assert.equal(ok.headers.get('access-control-allow-origin'), 'https://eph0714.github.io');
  assert.equal((await pre('/v1/sync/push', 'https://eph0714.github.io')).headers.get('access-control-allow-origin'), 'https://eph0714.github.io');
  assert.equal((await pre('/v1/companion/pull', 'https://evil.example')).headers.get('access-control-allow-origin'), null);
  assert.equal((await pre('/v1/auth/login', 'https://eph0714.github.io')).headers.get('access-control-allow-origin'), null, 'the password sign-in stays same-origin');
  assert.equal((await pre('/v1/sync/pull', 'https://eph0714.github.io')).headers.get('access-control-allow-origin'), null, 'the congregation-wide pull is not offered');
  for (const path of ['/v1/public/recovery/request', '/v1/public/recovery/verify', '/v1/public/recovery/status', '/v1/public/recovery/cancel', '/v1/public/recovery/complete',
    '/v1/public/password-reset-request', '/v1/security/status', '/v1/security/recovery-email', '/v1/security/recovery-email/verify']) {
    assert.equal((await pre(path, 'https://eph0714.github.io')).headers.get('access-control-allow-origin'), 'https://eph0714.github.io', `Account Management: ${path}`);
    assert.equal((await pre(path, 'https://evil.example')).headers.get('access-control-allow-origin'), null);
  }
  for (const path of ['/v1/security/2fa/disable', '/v1/security/device-approval', '/v1/public/recovery/requestx', '/v1/auth/password']) {
    assert.equal((await pre(path, 'https://eph0714.github.io')).headers.get('access-control-allow-origin'), null, `not offered: ${path}`);
  }
  const mct = 'https://eph0714.github.io';
  const allowed = async (q, origin = mct) => (await pre(`/v1/sync/pull?since=0&limit=500&collections=${q}`, origin)).headers.get('access-control-allow-origin');
  assert.equal(await allowed('monthlyReports,plannerDays,schedules,publisherCategoryHistory'), mct, 'My Planner and Field Service Report records are offered');
  assert.equal(await allowed('plannerDays,preachingActivities'), mct, 'and the preaching activities');
  assert.equal(await allowed('midweekMeetingSchedules,publicTalkSchedules,cartAssignments,meetingAssignmentSettings'), mct, 'and the Meeting and Cart Assignment');
  assert.equal(await allowed('territoryDrawings'), mct, 'and the territory drawings');
  assert.equal((await pre('/v1/map/landmarks', mct)).headers.get('access-control-allow-origin'), mct, 'and the map landmarks, as GoPreach shows them');
  assert.equal((await pre('/v1/map/landmarks', 'https://evil.example')).headers.get('access-control-allow-origin'), null);
  assert.equal((await pre('/v1/map/search', mct)).headers.get('access-control-allow-origin'), null, 'not the place search');
  assert.equal(await allowed('territoryDrawingAudits'), null, 'never their audit trail');
  assert.equal(await allowed('monthlyReports,interestedPeople'), null, 'householder records are not');
  assert.equal(await allowed('interestedPeople/abc/visits'), null);
  assert.equal(await allowed(''), null, 'a pull of everything is not');
  assert.equal(await allowed('monthlyReports', 'https://evil.example'), null);
  const real = await fetch(`${base}/v1/sync/pull?since=0&collections=monthlyReports`, { headers: { origin: mct } });
  assert.equal(real.headers.get('access-control-allow-origin'), mct, 'the response itself carries the header too (401 here: no token)');
});

test('a linked phone ends another Ministry Coordinates Tracker session of the same publisher, never a GoPreach session or its own', async () => {
  const sec = await login('sec001', 'Secretary1');
  const a = await link({ firstName: 'Juan', lastName: 'Dela Cruz' }, sec.accessToken);
  const b = await link({ firstName: 'Juan', lastName: 'Dela Cruz' }, sec.accessToken);
  assert.equal((await post(`/v1/companion/devices/${a.sessionId}/revoke`, {}, a.accessToken)).status, 404, 'not its own');
  assert.equal((await post(`/v1/companion/devices/${b.sessionId}/revoke`, {}, a.accessToken)).status, 200);
  assert.equal((await getJ('/v1/companion/me', b.accessToken)).status, 401, 'the other phone is signed out');
  const goSession = (await login('go0001', 'Overseer1')).sessionId;
  assert.equal((await post(`/v1/companion/devices/${goSession}/revoke`, {}, a.accessToken)).status, 404, 'someone else\'s session');
  const list = await getJ('/v1/security/devices', a.accessToken);
  assert.equal(list.status, 200, 'the device list works without a password account');
});

test('GoPreach sign-up: an officer approves, no tokens before the account exists, then the new username signs in normally, once', async () => {
  const sec = (await login('sec001', 'Secretary1')).accessToken;
  const m = await (await post('/v1/public/companion/match', { firstName: 'Maria', lastName: 'Santos' })).json();
  const cand = m.candidates.find((c) => c.congregation === 'Bayombong Congregation');
  const r = await (await post('/v1/public/companion/link-request', { ref: cand.ref, device: { ...device, id: 'gp-phone' }, purpose: 'signup' })).json();
  assert.ok(r.requestId);

  // Not approved yet: no account can be made.
  assert.equal((await post('/v1/public/companion/signup', { requestId: r.requestId, pollToken: r.pollToken, username: 'maria.s', password: 'Maria2026' })).status, 409);

  const listed = (await getJ('/v1/companion/link-requests', sec)).body.requests.find((x) => x.id === r.requestId);
  assert.equal(listed.purpose, 'signup');
  assert.equal(listed.congregation, 'Bayombong Congregation');
  assert.equal((await post(`/v1/companion/link-requests/${r.requestId}/approve`, {}, sec)).status, 200);
  const types = (await store.secList('secevent', 'maria1', { limit: 50 })).map((e) => e.data.type);
  assert.ok(types.includes('SIGNUP_APPROVED'), 'the approval is recorded as a sign-up');
  assert.ok(!types.includes('COMPANION_LINK_APPROVED'), 'not as a Ministry Coordinates Tracker link');

  const s = await (await post('/v1/public/companion/link-status', { requestId: r.requestId, pollToken: r.pollToken })).json();
  assert.deepEqual(s, { status: 'approved', purpose: 'signup' }, 'no tokens for a sign-up');

  // Wrong poll token, weak password and a taken username are refused without spending the approval.
  assert.equal((await post('/v1/public/companion/signup', { requestId: r.requestId, pollToken: 'x'.repeat(43), username: 'maria.s', password: 'Maria2026' })).status, 404);
  assert.equal((await post('/v1/public/companion/signup', { requestId: r.requestId, pollToken: r.pollToken, username: 'maria.s', password: 'short' })).status, 422);
  await put('people', 'other1', { ...(await store.get('people', 'other1')).data, username: 'ana.lopez' });
  assert.equal((await post('/v1/public/companion/signup', { requestId: r.requestId, pollToken: r.pollToken, username: 'Ana.Lopez', password: 'Maria2026' })).status, 409);

  const ok = await post('/v1/public/companion/signup', { requestId: r.requestId, pollToken: r.pollToken, username: 'maria.s', password: 'Maria2026' });
  assert.equal(ok.status, 201);
  const body = await ok.json();
  assert.equal(body.username, 'maria.s');
  assert.equal(body.accessToken, undefined, 'sign-up never issues tokens itself');
  assert.equal((await store.get('people', 'maria1')).data.username, 'maria.s');
  assert.ok((await login('maria1', 'Maria2026')).accessToken, 'the new password signs in through the ordinary login');

  // Spent: a second sign-up with the same request, or a new sign-up request for the same person, is refused.
  assert.equal((await post('/v1/public/companion/signup', { requestId: r.requestId, pollToken: r.pollToken, username: 'maria.t', password: 'Maria2026' })).status, 404);
  const again = await (await post('/v1/public/companion/match', { firstName: 'Maria', lastName: 'Santos' })).json();
  const ref2 = again.candidates.find((c) => c.congregation === 'Bayombong Congregation').ref;
  const r2 = await post('/v1/public/companion/link-request', { ref: ref2, device, purpose: 'signup' });
  assert.equal(r2.status, 409);
  assert.equal((await r2.json()).error, 'account-exists');
});

test('a Ministry Coordinates Tracker request cannot set up a username, and a denied sign-up stays denied', async () => {
  const sec = (await login('sec001', 'Secretary1')).accessToken;
  await put('people', 'dino01', person('Dino', 'Diaz'));
  const m = await (await post('/v1/public/companion/match', { firstName: 'Dino', lastName: 'Diaz' })).json();
  const companion = await (await post('/v1/public/companion/link-request', { ref: m.candidates[0].ref, device })).json();
  await post(`/v1/companion/link-requests/${companion.requestId}/approve`, {}, sec);
  const refused = await post('/v1/public/companion/signup', { requestId: companion.requestId, pollToken: companion.pollToken, username: 'dino.d', password: 'Dino2026' });
  assert.equal(refused.status, 409);
  assert.equal((await refused.json()).error, 'not-approved');

  const m2 = await (await post('/v1/public/companion/match', { firstName: 'Dino', lastName: 'Diaz' })).json();
  const signup = await (await post('/v1/public/companion/link-request', { ref: m2.candidates[0].ref, device, purpose: 'signup' })).json();
  await post(`/v1/companion/link-requests/${signup.requestId}/deny`, {}, sec);
  assert.equal((await (await post('/v1/public/companion/link-status', { requestId: signup.requestId, pollToken: signup.pollToken })).json()).status, 'denied');
  assert.equal((await post('/v1/public/companion/signup', { requestId: signup.requestId, pollToken: signup.pollToken, username: 'dino.d', password: 'Dino2026' })).status, 409);
  assert.equal(await store.getAccount('dino01'), null);
});

test('two polls arriving together after approval: exactly one device session', async () => {
  const sec = (await login('sec001', 'Secretary1')).accessToken;
  await put('people', 'race01', person('Rita', 'Ramos'));
  const m = await (await post('/v1/public/companion/match', { firstName: 'Rita', lastName: 'Ramos' })).json();
  const r = await (await post('/v1/public/companion/link-request', { ref: m.candidates[0].ref, device })).json();
  await post(`/v1/companion/link-requests/${r.requestId}/approve`, {}, sec);
  const answers = await Promise.all(Array.from({ length: 5 }, () => post('/v1/public/companion/link-status', { requestId: r.requestId, pollToken: r.pollToken }).then((x) => x.json())));
  assert.equal(answers.filter((a) => a.refreshToken).length, 1);
  const sessions = (await store.secList('dsession', 'race01')).filter((s) => s.data.authMethod === 'companion-link');
  assert.equal(sessions.length, 1);
});

test('an approval left unused for 7 days expires; old link requests and op results are cleaned up', async () => {
  const { purgeCompanionDocs, LINK_REQUEST_MS, LINK_KEEP_MS, OP_RESULT_KEEP_MS } = await import('../src/companion.js');
  const sec = (await login('sec001', 'Secretary1')).accessToken;
  await put('people', 'late01', person('Lito', 'Lazaro'));
  const m = await (await post('/v1/public/companion/match', { firstName: 'Lito', lastName: 'Lazaro' })).json();
  const r = await (await post('/v1/public/companion/link-request', { ref: m.candidates[0].ref, device })).json();
  await post(`/v1/companion/link-requests/${r.requestId}/approve`, {}, sec);
  const doc = await store.secGet('clink', r.requestId);
  await store.secPut('clink', r.requestId, doc.personId, { ...doc.data, decidedAt: Date.now() - LINK_REQUEST_MS - 1000 });
  const s = await (await post('/v1/public/companion/link-status', { requestId: r.requestId, pollToken: r.pollToken })).json();
  assert.equal(s.status, 'expired');
  assert.equal(s.refreshToken, undefined);

  await store.secPut('cop', 'old-op', 'late01', { status: 'ok' });
  await store.secPut('cop', 'new-op', 'late01', { status: 'ok' });
  const now = Date.now();
  // "now" far enough ahead that only the documents older than each limit go.
  const removed = await purgeCompanionDocs(store, now + Math.max(LINK_KEEP_MS, OP_RESULT_KEEP_MS) + 1000);
  assert.ok(removed >= 3);
  assert.equal(await store.secGet('clink', r.requestId), null);
  assert.equal(await store.secGet('cop', 'old-op'), null);
  assert.equal(await purgeCompanionDocs(store, now - 1000), 0, 'nothing recent is removed');
});

test('Security Login: the linked app checks the GoPreach username and password, then updates them for both apps; wrong tries pause', async () => {
  await put('people', 'cred01', person('Carla', 'Credo', { username: 'carla.credo' }));
  await put('roleAssignments', 'ra_cred01', { personId: 'cred01', congregationId: 'congA', roleType: 'PUBLISHER:REGULAR_PUBLISHER', status: 'ACTIVE', groupId: 'g2' });
  await store.createAccount('cred01', await hashPassword('CarlaPass1'));
  await put('people', 'taken1', person('Tom', 'Taken', { username: 'taken.name' }));
  const sec = await login('sec001', 'Secretary1');
  const linked = await link({ firstName: 'Carla', lastName: 'Credo' }, sec.accessToken);
  assert.equal(linked.personId, 'cred01');
  const me0 = (await getJ('/v1/companion/me', linked.accessToken)).body;
  assert.equal(me0.hasCredentials, true);
  assert.equal(me0.username, 'carla.credo');
  assert.equal(typeof me0.credentialStamp, 'string', 'a fingerprint of the current password, so MCT notices a change made elsewhere');
  assert.equal(me0.credentialStamp.length, 22);

  // Use Existing Credentials: both parts must be right, and a refusal never says which part was wrong.
  const wrongPw = await post('/v1/companion/credentials/verify', { username: 'carla.credo', password: 'nope' }, linked.accessToken);
  assert.equal(wrongPw.status, 401);
  assert.equal((await wrongPw.json()).error, 'invalid-credentials');
  assert.equal((await post('/v1/companion/credentials/verify', { username: 'someone', password: 'CarlaPass1' }, linked.accessToken)).status, 401);
  const ok = await post('/v1/companion/credentials/verify', { username: ' Carla.Credo ', password: 'CarlaPass1 ' }, linked.accessToken);
  assert.equal(ok.status, 200);
  const okBody = await ok.json();
  assert.equal(okBody.username, 'carla.credo');
  assert.ok(okBody.accessToken && okBody.refreshToken);
  assert.equal(JSON.stringify(okBody).includes('CarlaPass1'), false, 'the password is never sent back');
  assert.equal(okBody.credentialStamp, me0.credentialStamp, 'verifying changes nothing');

  // Update Credentials: something to change, good values, the current ones first.
  let token = okBody.accessToken;
  assert.equal((await post('/v1/companion/credentials/update', { username: 'carla.credo', password: 'CarlaPass1' }, token)).status, 400);
  assert.equal((await post('/v1/companion/credentials/update', { username: 'carla.credo', password: 'CarlaPass1', newPassword: 'short' }, token)).status, 422);
  assert.equal((await post('/v1/companion/credentials/update', { username: 'carla.credo', password: 'CarlaPass1', newUsername: 'x' }, token)).status, 422);
  assert.equal((await post('/v1/companion/credentials/update', { username: 'carla.credo', password: 'CarlaPass1', newUsername: 'Taken.Name' }, token)).status, 409, 'taken, ignoring case');
  assert.equal((await post('/v1/companion/credentials/update', { username: 'carla.credo', password: 'wrong', newPassword: 'CarlaNew22' }, token)).status, 401);
  const upd = await post('/v1/companion/credentials/update', { username: 'carla.credo', password: 'CarlaPass1', newUsername: 'carla.new', newPassword: 'CarlaNew22' }, token);
  assert.equal(upd.status, 200);
  const u = await upd.json();
  assert.deepEqual([u.username, u.usernameChanged, u.passwordChanged], ['carla.new', true, true]);
  token = u.accessToken;
  // Valid in GoPreach at once; the old password no longer is; this device stays signed in with its new tokens.
  assert.equal((await (await post('/v1/public/lookup-username', { username: 'carla.new' })).json()).person.id, 'cred01');
  assert.equal((await (await post('/v1/public/lookup-username', { username: 'carla.credo' })).json()).person, null);
  assert.equal((await post('/v1/auth/login', { email: 'cred01@gopreach.app', password: 'CarlaPass1' })).status, 401);
  assert.equal((await post('/v1/auth/login', { email: 'cred01@gopreach.app', password: 'CarlaNew22' })).status, 200);
  const me1 = (await getJ('/v1/companion/me', token)).body;
  assert.equal(me1.username, 'carla.new');
  assert.notEqual(u.credentialStamp, me0.credentialStamp, 'a new password, a new fingerprint');
  assert.equal(me1.credentialStamp, u.credentialStamp);
  const refreshed = await post('/v1/auth/refresh', { refreshToken: u.refreshToken });
  assert.equal(refreshed.status, 200, "this device's new refresh token works");
  token = (await refreshed.json()).accessToken;

  // Five wrong tries in a row pause the checks, even for the right ones.
  for (let i = 0; i < 5; i++) assert.equal((await post('/v1/companion/credentials/verify', { username: 'carla.new', password: `bad${i}` }, token)).status, 401);
  assert.equal((await post('/v1/companion/credentials/verify', { username: 'carla.new', password: 'CarlaNew22' }, token)).status, 429);

  // A publisher without a GoPreach username is told so (they create one instead).
  const juan = await link({ firstName: 'Juan', lastName: 'Dela Cruz' }, (await login('go0001', 'Overseer1')).accessToken);
  assert.equal((await post('/v1/companion/credentials/verify', { username: 'juan', password: 'Whatever1' }, juan.accessToken)).status, 404);
});

test('replacing the shared sign-in is all or nothing: a failure keeps the current username and password', async () => {
  await put('people', 'atom01', person('Ana', 'Atomic', { username: 'ana.atomic' }));
  await put('roleAssignments', 'ra_atom01', { personId: 'atom01', congregationId: 'congA', roleType: 'PUBLISHER:REGULAR_PUBLISHER', status: 'ACTIVE', groupId: 'g2' });
  await store.createAccount('atom01', await hashPassword('AnaPass11'));
  const linked = await link({ firstName: 'Ana', lastName: 'Atomic' }, (await login('sec001', 'Secretary1')).accessToken);
  const stamp0 = (await getJ('/v1/companion/me', linked.accessToken)).body.credentialStamp;
  const realTx = store.transaction;
  // The password write fails after the new username was written in the same transaction.
  store.transaction = (fn) => realTx.call(store, (tx) => fn({ ...tx, setPassword: async () => { throw new Error('disk full'); } }));
  try {
    const r = await post('/v1/companion/credentials/update', { username: 'ana.atomic', password: 'AnaPass11', newUsername: 'ana.next', newPassword: 'AnaNext22' }, linked.accessToken);
    assert.ok(r.status >= 500, `failed (${r.status})`);
  } finally {
    store.transaction = realTx;
  }
  assert.equal((await (await post('/v1/public/lookup-username', { username: 'ana.atomic' })).json()).person.id, 'atom01', 'the old username is kept');
  assert.equal((await (await post('/v1/public/lookup-username', { username: 'ana.next' })).json()).person, null, 'the new username was rolled back');
  assert.equal((await post('/v1/auth/login', { email: 'atom01@gopreach.app', password: 'AnaPass11' })).status, 200, 'the old password still works');
  assert.equal((await getJ('/v1/companion/me', linked.accessToken)).body.credentialStamp, stamp0);
});

test('a password changed in GoPreach keeps the MCT link (no new approval); other GoPreach sign-ins end; the fingerprint changes', async () => {
  await put('people', 'pwch01', person('Pia', 'Change', { username: 'pia.change' }));
  await put('roleAssignments', 'ra_pwch01', { personId: 'pwch01', congregationId: 'congA', roleType: 'PUBLISHER:REGULAR_PUBLISHER', status: 'ACTIVE', groupId: 'g2' });
  await store.createAccount('pwch01', await hashPassword('PiaPass11'));
  const linked = await link({ firstName: 'Pia', lastName: 'Change' }, (await login('sec001', 'Secretary1')).accessToken);
  const stamp0 = (await getJ('/v1/companion/me', linked.accessToken)).body.credentialStamp;
  const phone = await (await post('/v1/auth/login', { email: 'pwch01@gopreach.app', password: 'PiaPass11' })).json();
  const other = await (await post('/v1/auth/login', { email: 'pwch01@gopreach.app', password: 'PiaPass11' })).json();
  assert.ok(phone.accessToken && other.refreshToken);

  // The GoPreach app changes the password.
  assert.equal((await post('/v1/auth/password', { newPassword: 'PiaNew2026' }, phone.accessToken)).status, 200);
  assert.equal((await post('/v1/auth/refresh', { refreshToken: other.refreshToken })).status, 401, 'another GoPreach sign-in ends');
  const renewed = await post('/v1/companion/refresh', { refreshToken: linked.refreshToken });
  assert.equal(renewed.status, 200, 'the MCT link stays');
  const me = (await getJ('/v1/companion/me', (await renewed.json()).accessToken)).body;
  assert.notEqual(me.credentialStamp, stamp0, 'MCT sees that the password changed and asks for the new one');
  assert.equal((await post('/v1/auth/login', { email: 'pwch01@gopreach.app', password: 'PiaPass11' })).status, 401, 'the old password no longer works');
});

test('a device asking again replaces its own waiting request; there is no cap of 3 per publisher (nobody can block a link by filling it)', async () => {
  const m = await (await post('/v1/public/companion/match', { firstName: 'Maria', lastName: 'Santos' })).json();
  const ref = m.candidates.find((c) => c.congregation === 'Bayombong Congregation').ref;
  const ask = async (id) => post('/v1/public/companion/link-request', { ref, device: { ...device, id, name: 'Ministry Coordinates Tracker (web)', type: 'web' } });
  const status = async (r) => (await (await post('/v1/public/companion/link-status', { requestId: r.requestId, pollToken: r.pollToken })).json()).status;

  // The same browser four times (a retry, a reloaded page): never refused, and only the newest stays waiting.
  const tries = [];
  for (let i = 0; i < 4; i++) {
    const res = await ask('web-browser-1');
    assert.equal(res.status, 201);
    tries.push(await res.json());
  }
  assert.deepEqual(await Promise.all(tries.map(status)), ['cancelled', 'cancelled', 'cancelled', 'pending']);
  const sec = await login('sec001', 'Secretary1');
  assert.equal((await getJ('/v1/companion/link-requests', sec.accessToken)).body.requests.filter((x) => x.personId === 'maria1').length, 1, 'officers see one request, not four');

  // Other devices are never refused for the number already waiting (the old cap was 3), and each one waits on its own.
  for (let i = 2; i <= 6; i++) assert.equal((await ask(`phone-${i}`)).status, 201);
  assert.equal((await getJ('/v1/companion/link-requests', sec.accessToken)).body.requests.filter((x) => x.personId === 'maria1').length, 6);
  assert.equal((await ask('web-browser-1')).status, 201);
  assert.equal((await getJ('/v1/companion/link-requests', sec.accessToken)).body.requests.filter((x) => x.personId === 'maria1').length, 6, 'the browser replaced its own');
});

test('a server error on one change is answered "retry" (kept queued by the apps); sending it again applies it once', async () => {
  const sec = await login('sec001', 'Secretary1');
  const linked = await link({ firstName: 'Juan', lastName: 'Dela Cruz' }, sec.accessToken);
  const op = { collection: 'interestedPeople/hh_juan/visits', id: 'v_mct_retry', op: 'set', opId: 'op-retry-000001',
    data: { interestedPersonId: 'hh_juan', visitDate: Date.UTC(2026, 11, 7), outcome: 'CALL_AGAIN', createdByPersonId: 'juan01', publisherPersonId: 'juan01' } };
  const real = store.transaction.bind(store);
  store.transaction = async () => { throw new Error('database busy'); };
  let r;
  try {
    r = await (await post('/v1/sync/push', { ops: [op] }, linked.accessToken)).json();
  } finally {
    store.transaction = real;
  }
  assert.equal(r.results[0].retry, true);
  assert.equal(await store.get(op.collection, op.id), null, 'nothing written');
  const again = await (await post('/v1/sync/push', { ops: [op] }, linked.accessToken)).json();
  assert.equal(again.results[0].status, 'ok');
  const v = (await store.get(op.collection, op.id)).version;
  const third = await (await post('/v1/sync/push', { ops: [op] }, linked.accessToken)).json();
  assert.equal(third.results[0].replayed, true);
  assert.equal((await store.get(op.collection, op.id)).version, v, 'never applied twice');
});

test('a visit keeps the householder\'s stage of that moment (stageAtVisit): stamped once, never changed by later saves', async () => {
  const sec = await login('sec001', 'Secretary1');
  const linked = await link({ firstName: 'Juan', lastName: 'Dela Cruz' }, sec.accessToken);
  await put('interestedPeople', 'hh_stage', { name: 'LIZA CRUZ', publisherPersonId: 'juan01', createdByPersonId: 'juan01', congregationId: 'congA', pipelineStage: 'BIBLE_STUDY' });
  const col = 'interestedPeople/hh_stage/visits';
  const visit = { interestedPersonId: 'hh_stage', visitDate: Date.UTC(2026, 10, 4), outcome: 'CALL_AGAIN', createdByPersonId: 'juan01', publisherPersonId: 'juan01' };
  const push = async (id, data) => (await (await post('/v1/sync/push', { ops: [{ collection: col, id, op: 'set', data }] }, linked.accessToken)).json()).results[0].status;
  // A new visit without the field: the householder's current stage.
  assert.equal(await push('vs1', visit), 'ok');
  assert.equal((await store.get(col, 'vs1')).data.stageAtVisit, 'BIBLE_STUDY');
  // A new visit made offline carries the stage of that moment: kept as sent.
  assert.equal(await push('vs2', { ...visit, stageAtVisit: 'RETURN_VISIT' }), 'ok');
  assert.equal((await store.get(col, 'vs2')).data.stageAtVisit, 'RETURN_VISIT');
  // The householder becomes a Return Visit; a later save (an app that drops the field, or one that sends another
  // value) keeps the first stage.
  const hh = await store.get('interestedPeople', 'hh_stage');
  await put('interestedPeople', 'hh_stage', { ...hh.data, pipelineStage: 'RETURN_VISIT' });
  assert.equal(await push('vs1', { ...visit, topicDiscussed: 'edited' }), 'ok');
  assert.equal(await push('vs2', { ...visit, stageAtVisit: 'BIBLE_STUDY' }), 'ok');
  assert.deepEqual([(await store.get(col, 'vs1')).data.stageAtVisit, (await store.get(col, 'vs1')).data.topicDiscussed], ['BIBLE_STUDY', 'edited']);
  assert.equal((await store.get(col, 'vs2')).data.stageAtVisit, 'RETURN_VISIT');
  // An older visit without it stays without it (its stage then is unknown), even if a client sends one.
  await put(col, 'vs_old', visit);
  assert.equal(await push('vs_old', { ...visit, stageAtVisit: 'BIBLE_STUDY' }), 'ok');
  assert.equal((await store.get(col, 'vs_old')).data.stageAtVisit, undefined);
  // A made-up value is not stored: the current stage is used instead.
  assert.equal(await push('vs3', { ...visit, stageAtVisit: 'NOT_A_STAGE' }), 'ok');
  assert.equal((await store.get(col, 'vs3')).data.stageAtVisit, 'RETURN_VISIT');
});

test('automatic Return Visit: the second completed visit (another day) turns Searching into Return Visit; nothing else does', async () => {
  const sec = await login('sec001', 'Secretary1');
  const linked = await link({ firstName: 'Juan', lastName: 'Dela Cruz' }, sec.accessToken);
  const day = (d, h = 9) => Date.UTC(2026, 11, d, h - 8); // 9:00 in Manila
  const base = { publisherPersonId: 'juan01', createdByPersonId: 'juan01', congregationId: 'congA', dateFound: day(1, 0) };
  await put('interestedPeople', 'hh_auto', { ...base, name: 'AUTO ONE', pipelineStage: 'SEARCHING' });
  await put('interestedPeople', 'hh_auto_bs', { ...base, name: 'AUTO BS', pipelineStage: 'BIBLE_STUDY' });
  const push = async (parent, id, data, extra = {}) =>
    (await (await post('/v1/sync/push', { ops: [{ collection: `interestedPeople/${parent}/visits`, id, op: 'set', data: { interestedPersonId: parent, createdByPersonId: 'juan01', publisherPersonId: 'juan01', ...data }, ...extra }] }, linked.accessToken)).json()).results[0];
  const stage = async (id) => (await store.get('interestedPeople', id)).data.pipelineStage;

  assert.equal((await push('hh_auto', 'a1', { visitDate: day(1), outcome: 'CALL_AGAIN' })).status, 'ok');
  assert.equal(await stage('hh_auto'), 'SEARCHING', 'the first completed visit keeps Searching');
  await push('hh_auto', 'a2', { visitDate: day(1, 15), outcome: 'NEXT_TOPIC' });
  assert.equal(await stage('hh_auto'), 'SEARCHING', 'the same day counts once');
  await push('hh_auto', 'a3', { visitDate: day(3), outcome: 'NOT_AT_HOME' });
  await push('hh_auto', 'a4', { visitDate: day(4), outcome: 'MOVED_OUT' });
  assert.equal(await stage('hh_auto'), 'SEARCHING', 'Not at Home / Moved Out do not count');
  // An edit of an earlier visit is not a new visit.
  await push('hh_auto', 'a3', { visitDate: day(3), outcome: 'CALL_AGAIN' });
  assert.equal(await stage('hh_auto'), 'SEARCHING', 'editing never promotes');
  await push('hh_auto', 'a5', { visitDate: day(8), outcome: 'BUSY' });
  const after = (await store.get('interestedPeople', 'hh_auto')).data;
  assert.equal(after.pipelineStage, 'RETURN_VISIT');
  assert.equal(after.dateFound, day(1, 0), 'Date Found kept');
  assert.equal(after.name, 'AUTO ONE');
  assert.equal((await store.get('interestedPeople/hh_auto/visits', 'a5')).data.stageAtVisit, 'SEARCHING', 'the visit was made while Searching');

  await push('hh_auto_bs', 'b1', { visitDate: day(1), outcome: 'CALL_AGAIN' });
  await push('hh_auto_bs', 'b2', { visitDate: day(2), outcome: 'CALL_AGAIN' });
  assert.equal(await stage('hh_auto_bs'), 'BIBLE_STUDY', 'a Bible Study is never changed');

  // dateFound survives a GoPreach save that does not know the field.
  const { dateFound, ...gopreachCopy } = after;
  const g = await (await post('/v1/sync/push', { ops: [{ collection: 'interestedPeople', id: 'hh_auto', op: 'set', data: { ...gopreachCopy, remarks: 'edited in GoPreach' } }] }, linked.accessToken)).json();
  assert.equal(g.results[0].status, 'ok');
  assert.equal((await store.get('interestedPeople', 'hh_auto')).data.dateFound, day(1, 0));
});

test('favorites: one per person and record, read only by their owner, and offered to the MCT web app', async () => {
  const sec = await login('sec001', 'Secretary1');
  const linked = await link({ firstName: 'Juan', lastName: 'Dela Cruz' }, sec.accessToken);
  const fav = { publisherPersonId: 'juan01', recordId: 'hh_juan', stage: 'RETURN_VISIT', createdAt: 1 };
  const ok = await (await post('/v1/sync/push', { ops: [{ collection: 'favorites', id: 'juan01_hh_juan', op: 'set', data: fav }] }, linked.accessToken)).json();
  assert.equal(ok.results[0].status, 'ok');
  const wrongId = await (await post('/v1/sync/push', { ops: [{ collection: 'favorites', id: 'other_hh_juan', op: 'set', data: fav }] }, linked.accessToken)).json();
  assert.equal(wrongId.results[0].status, 'denied');
  const pulled = await getJ('/v1/sync/pull?since=0&collections=favorites', linked.accessToken);
  assert.equal(pulled.status, 200);
  assert.deepEqual(pulled.body.changes.map((c) => c.id), ['juan01_hh_juan']);
  const r = await fetch(`${base}/v1/sync/pull?since=0&collections=favorites`, { headers: { Origin: 'https://eph0714.github.io', Authorization: `Bearer ${linked.accessToken}` } });
  assert.equal(r.headers.get('access-control-allow-origin'), 'https://eph0714.github.io');
});
