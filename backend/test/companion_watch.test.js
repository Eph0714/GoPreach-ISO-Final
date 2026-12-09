import { test, before, after } from 'node:test';
import assert from 'node:assert/strict';
import { MemoryStore } from '../src/memoryStore.js';
import { createApp } from '../src/app.js';

// /v1/companion/watch: Ministry Coordinates Tracker's change feed. It reports WHAT changed in the records MCT holds for this
// person (never the contents), held open until something changes, and says when the person's scope changed.
let store, server, base;
const MCT_ORIGIN = 'https://eph0714.github.io';
const put = (c, id, data) => store.transaction((tx) => tx.put(c, id, data, 'seed'));
const remove = (c, id) => store.transaction((tx) => tx.remove(c, id, 'seed'));
const person = (firstName, extra = {}) => ({ firstName, lastName: 'Test', isSuperAdmin: false, activeAdminRole: null, activeCongregationId: 'congA', accountStatus: 'ACTIVE', ...extra });
const call = async (who, path, { method, body, headers = {} } = {}) => {
  const r = await fetch(base + path, {
    method: method ?? (body ? 'POST' : 'GET'),
    headers: { 'content-type': 'application/json', 'x-dev-person': who, ...headers },
    body: body ? JSON.stringify(body) : undefined,
  });
  const text = await r.text();
  return { status: r.status, headers: r.headers, body: text ? JSON.parse(text) : null };
};
const watch = (who, query) => call(who, `/v1/companion/watch?${query}`);
const head = async (who) => (await watch(who, 'since=head')).body;
const ids = (body) => Object.fromEntries(body.changed.map((c) => [c.collection, c.ids]));

before(async () => {
  store = new MemoryStore();
  await put('congregations', 'congA', { name: 'Bayombong' });
  await put('people', 'juan01', person('Juan'));
  await put('people', 'other1', person('Ana'));
  await put('people', 'pedro1', person('Pedro'));
  await put('people', 'go0001', person('Overseer', { activeGroupId: 'g1' }));
  await put('people', 'gone01', person('Inactive', { accountStatus: 'INACTIVE' }));
  await put('groups', 'g1', { name: 'Group 1', congregationId: 'congA', overseerPersonId: 'go0001' });
  await put('groups', 'g2', { name: 'Group 2', congregationId: 'congA' });
  for (const [pid, gid] of [['juan01', 'g1'], ['go0001', 'g1'], ['other1', 'g2'], ['pedro1', 'g2']]) {
    await put('roleAssignments', `ra_${pid}`, { personId: pid, congregationId: 'congA', roleType: 'PUBLISHER:REGULAR_PUBLISHER', status: 'ACTIVE', groupId: gid });
  }
  await put('interestedPeople', 'hh_juan', { name: 'ROSA LIM', publisherPersonId: 'juan01', congregationId: 'congA', pipelineStage: 'RETURN_VISIT' });
  await put('interestedPeople', 'hh_other', { name: 'BEN TAN', publisherPersonId: 'other1', congregationId: 'congA', pipelineStage: 'SEARCHING' });
  const app = createApp(store, { devAuth: true });
  await new Promise((res) => { server = app.listen(0, res); });
  base = `http://127.0.0.1:${server.address().port}`;
});
after(() => server.close());

test('since=head answers at once with the feed position and the scope', async () => {
  const r = await watch('juan01', 'since=head');
  assert.equal(r.status, 200);
  assert.deepEqual(r.body.changed, []);
  assert.equal(r.body.cursor, await store.headSeq());
  assert.equal(typeof r.body.scope, 'string');
  assert.ok(r.body.scope.length > 0);
});

test('own householders, their visits and saved locations are reported; another publisher\'s are not; never the contents', async () => {
  const { cursor, scope } = await head('juan01');
  await put('interestedPeople', 'hh_juan', { name: 'ROSA LIM SECRET', publisherPersonId: 'juan01', congregationId: 'congA', pipelineStage: 'BIBLE_STUDY' });
  await put('interestedPeople/hh_juan/visits', 'v2', { interestedPersonId: 'hh_juan', visitDate: 2, outcome: 'BUSY', publisherPersonId: 'juan01' });
  await put('interestedPeople', 'hh_other', { name: 'BEN TAN PRIVATE', publisherPersonId: 'other1', congregationId: 'congA', pipelineStage: 'SEARCHING' });
  await put('interestedPeople/hh_other/visits', 'vo', { interestedPersonId: 'hh_other', visitDate: 2, publisherPersonId: 'other1' });
  await put('savedLocations', 'sl_juan', { publisherPersonId: 'juan01', lat: 1, lng: 2, remarks: 'corner store' });
  await put('savedLocations', 'sl_other', { publisherPersonId: 'other1', lat: 3, lng: 4, remarks: 'private' });
  const r = await watch('juan01', `since=${cursor}&scope=${scope}`);
  assert.equal(r.status, 200);
  assert.deepEqual(ids(r.body), { interestedPeople: ['hh_juan'], 'interestedPeople/*/visits': ['v2'], savedLocations: ['sl_juan'] });
  const text = JSON.stringify(r.body);
  for (const secret of ['SECRET', 'PRIVATE', 'corner store', 'private']) assert.ok(!text.includes(secret), `no contents (${secret})`);
  assert.equal(r.body.cursor, await store.headSeq());

  const o = await watch('other1', `since=${cursor}`);
  assert.deepEqual(ids(o.body), { interestedPeople: ['hh_other'], 'interestedPeople/*/visits': ['vo'], savedLocations: ['sl_other'] });
});

test('ministry records (My Planner, Field Service Reports) are reported only to their owner', async () => {
  const { cursor } = await head('juan01');
  await put('plannerDays', 'juan01_2026-12-08', { publisherPersonId: 'juan01', congregationId: 'congA', dateKey: '2026-12-08', minutes: 60 });
  await put('plannerDays', 'other1_2026-12-08', { publisherPersonId: 'other1', congregationId: 'congA', dateKey: '2026-12-08', minutes: 30 });
  const r = await watch('juan01', `since=${cursor}`);
  assert.deepEqual(ids(r.body), { plannerDays: ['juan01_2026-12-08'] });
});

test('the Meeting and Cart Assignment of the person\'s own congregation is reported, deletions too; another congregation\'s is not', async () => {
  const { cursor } = await head('juan01');
  await put('cartAssignments', 'cart_a', { congregationId: 'congA', meetingModule: 'CONGREGATION', date: 1, location: 'Plaza', publishers: 'Ana' });
  await put('midweekMeetingSchedules', 'mw_a', { congregationId: 'congA', weekStartDate: 1, treasuresItems: [] });
  await put('meetingAssignmentSettings', 'congA', { congregationId: 'congA', sectionLanguage: 'TL' });
  await put('cartAssignments', 'cart_b', { congregationId: 'congB', date: 1, location: 'Elsewhere', publishers: 'X' });
  await put('publicTalkSchedules', 'pt_b', { congregationId: 'congB', date: 1, theme: 'Other' });
  let r = await watch('juan01', `since=${cursor}`);
  assert.deepEqual(ids(r.body), { cartAssignments: ['cart_a'], midweekMeetingSchedules: ['mw_a'], meetingAssignmentSettings: ['congA'] });
  assert.ok(!JSON.stringify(r.body).includes('Plaza'), 'never the contents');
  await remove('cartAssignments', 'cart_a');
  await remove('cartAssignments', 'cart_b');
  r = await watch('juan01', `since=${r.body.cursor}`);
  assert.deepEqual(r.body.changed, [{ collection: 'cartAssignments', count: 1, deletes: 1, ids: ['cart_a'] }]);
});

test('the congregation\'s territory (assignments, drawings) is reported, so MCT reads it again; another congregation\'s is not', async () => {
  const { cursor } = await head('juan01');
  await put('territoryAssignmentBarangays', 'congA_501201', { congregationId: 'congA', groupId: 'g1', muncityName: 'Solano', barangayName: 'Roxas' });
  await put('territoryDrawings', 'dr_a', { congregationId: 'congA', groupId: 'g1', geometryJson: '{}', status: 'TO_DO' });
  await put('territoryAssignmentBarangays', 'congB_1', { congregationId: 'congB', groupId: 'gx', muncityName: 'Elsewhere', barangayName: 'X' });
  await put('territoryDrawings', 'dr_b', { congregationId: 'congB', groupId: 'gx', geometryJson: '{}', status: 'TO_DO' });
  const r = await watch('juan01', `since=${cursor}`);
  assert.deepEqual(ids(r.body), { territoryAssignmentBarangays: ['congA_501201'], territoryDrawings: ['dr_a'] });
});

test('a change to the person\'s own record is reported; other people, FS Groups and role assignments are not', async () => {
  const { cursor } = await head('juan01');
  await put('people', 'other1', person('Ana', { phone: '0999' }));
  await put('groups', 'g2', { name: 'Group 2 renamed', congregationId: 'congA' });
  let r = await watch('juan01', `since=${cursor}`);
  assert.deepEqual(r.body.changed, [], 'someone else\'s record is not this person\'s business');
  assert.equal(r.body.cursor, await store.headSeq(), 'the position still moves forward');
  await put('people', 'juan01', person('Juan', { phone: '0917' }));
  r = await watch('juan01', `since=${r.body.cursor}`);
  assert.deepEqual(ids(r.body), { people: ['juan01'] });
  assert.ok(!JSON.stringify(r.body).includes('0917'));
});

test('a deletion is counted, so the phone moves the record out (and it never comes back)', async () => {
  await put('interestedPeople', 'hh_gone', { name: 'GONE', publisherPersonId: 'juan01', congregationId: 'congA', pipelineStage: 'SEARCHING' });
  const { cursor } = await head('juan01');
  await remove('interestedPeople', 'hh_gone');
  const r = await watch('juan01', `since=${cursor}`);
  assert.equal(r.body.changed.length, 1);
  assert.deepEqual(r.body.changed[0], { collection: 'interestedPeople', count: 1, deletes: 1, ids: ['hh_gone'] });
});

test('an FS Group Overseer hears about the group\'s records; moving a publisher into the group changes the scope', async () => {
  const before = await head('go0001');
  await put('interestedPeople', 'hh_pedro', { name: 'P', publisherPersonId: 'pedro1', congregationId: 'congA', pipelineStage: 'SEARCHING' });
  let r = await watch('go0001', `since=${before.cursor}&scope=${before.scope}`);
  assert.deepEqual(r.body.changed, [], 'Pedro is in another group');

  // A held request: the assignment arrives while the Overseer's app is waiting.
  const started = Date.now();
  const waiting = watch('go0001', `since=${r.body.cursor}&scope=${before.scope}&timeout=20`);
  await new Promise((res) => setTimeout(res, 300));
  await put('roleAssignments', 'ra_pedro1', { personId: 'pedro1', congregationId: 'congA', roleType: 'PUBLISHER:REGULAR_PUBLISHER', status: 'ACTIVE', groupId: 'g1' });
  r = await waiting;
  assert.ok(Date.now() - started < 4000, 'answered within seconds');
  assert.equal(r.body.scopeChanged, true, 'the app must fetch everything it may now hold, and drop what it may not');
  assert.notEqual(r.body.scope, before.scope);
  assert.deepEqual(r.body.changed, []);

  // With the new scope, Pedro's records are reported.
  const now = await head('go0001');
  assert.equal(now.scope, r.body.scope);
  await put('interestedPeople', 'hh_pedro', { name: 'P2', publisherPersonId: 'pedro1', congregationId: 'congA', pipelineStage: 'RETURN_VISIT' });
  r = await watch('go0001', `since=${now.cursor}&scope=${now.scope}`);
  assert.deepEqual(ids(r.body), { interestedPeople: ['hh_pedro'] });

  // An app still holding the old scope is told at once, before anything else.
  r = await watch('go0001', `since=${now.cursor}&scope=${before.scope}`);
  assert.equal(r.body.scopeChanged, true);
});

test('a held request is answered as soon as another app pushes a change', async () => {
  const { cursor, scope } = await head('juan01');
  const started = Date.now();
  const waiting = watch('juan01', `since=${cursor}&scope=${scope}&timeout=20`);
  await new Promise((res) => setTimeout(res, 300));
  const pushed = await call('juan01', '/v1/sync/push', { body: { ops: [{ collection: 'interestedPeople', id: 'hh_live', op: 'set', data: { name: 'LIVE', publisherPersonId: 'juan01', congregationId: 'congA', pipelineStage: 'SEARCHING' } }] } });
  assert.equal(pushed.body.results[0].status, 'ok');
  const r = await waiting;
  assert.ok(Date.now() - started < 4000, 'answered within seconds, not after the 20 s limit');
  assert.deepEqual(ids(r.body), { interestedPeople: ['hh_live'] });
});

test('a change the person may not see does not end the wait early', async () => {
  const { cursor } = await head('juan01');
  const started = Date.now();
  const waiting = watch('juan01', `since=${cursor}&timeout=2`);
  await new Promise((res) => setTimeout(res, 200));
  await put('interestedPeople', 'hh_other', { name: 'BEN TAN 3', publisherPersonId: 'other1', congregationId: 'congA', pipelineStage: 'SEARCHING' });
  const r = await waiting;
  assert.ok(Date.now() - started >= 1800, 'still held until the limit');
  assert.deepEqual(r.body.changed, []);
  assert.equal(r.body.cursor, await store.headSeq(), 'but the position moves past it');
});

test('an inactive account is refused; a bad position is refused', async () => {
  assert.equal((await watch('gone01', 'since=head')).status, 403);
  assert.equal((await watch('gone01', 'since=0')).status, 403);
  assert.equal((await watch('juan01', 'since=-4')).status, 400);
  assert.equal((await call('nobody', '/v1/companion/watch?since=head')).status, 403);
});

test('a person made inactive while waiting is refused', async () => {
  await put('people', 'temp01', person('Temp'));
  const { cursor } = await head('temp01');
  const waiting = watch('temp01', `since=${cursor}&timeout=10`);
  await new Promise((res) => setTimeout(res, 200));
  await put('people', 'temp01', person('Temp', { accountStatus: 'INACTIVE' }));
  const r = await waiting;
  assert.equal(r.status, 403);
  assert.equal(r.body.error, 'account-inactive');
});

test('the Ministry Coordinates Tracker web app may call it (CORS); another site may not', async () => {
  const pre = await fetch(`${base}/v1/companion/watch?since=head`, { method: 'OPTIONS', headers: { origin: MCT_ORIGIN, 'access-control-request-method': 'GET', 'access-control-request-headers': 'authorization' } });
  assert.equal(pre.status, 204);
  assert.equal(pre.headers.get('access-control-allow-origin'), MCT_ORIGIN);
  const r = await call('juan01', '/v1/companion/watch?since=head', { headers: { origin: MCT_ORIGIN } });
  assert.equal(r.headers.get('access-control-allow-origin'), MCT_ORIGIN);
  const evil = await call('juan01', '/v1/companion/watch?since=head', { headers: { origin: 'https://evil.example' } });
  assert.equal(evil.headers.get('access-control-allow-origin'), null);
});

test('a long run of changes the person may not see is skipped quickly, page after page', async () => {
  const { cursor } = await head('juan01');
  await store.transaction(async (tx) => {
    for (let i = 0; i < 1200; i++) tx.put('interestedPeople', `bulk_${i}`, { name: 'B', publisherPersonId: 'other1', congregationId: 'congA', pipelineStage: 'SEARCHING' }, 'seed');
  });
  const started = Date.now();
  const waiting = watch('juan01', `since=${cursor}&timeout=10`);
  await new Promise((res) => setTimeout(res, 300));
  await put('interestedPeople', 'hh_juan', { name: 'ROSA LIM', publisherPersonId: 'juan01', congregationId: 'congA', pipelineStage: 'RETURN_VISIT' });
  const r = await waiting;
  assert.ok(Date.now() - started < 3000, 'not 3 s per page');
  assert.deepEqual(ids(r.body), { interestedPeople: ['hh_juan'] });
});
