import { test, before, after } from 'node:test';
import assert from 'node:assert/strict';
import { MemoryStore } from '../src/memoryStore.js';
import { createApp } from '../src/app.js';
import { hashPassword } from '../src/passwords.js';
import { activitiesFor, activityTime, ACTIVITY_KIND, purgeGroupActivity } from '../src/groupActivity.js';

let store, server, base;
const SECRET = 'test-secret-test-secret-test-secret';
const put = (c, id, data) => store.transaction((tx) => tx.put(c, id, data, 'seed'));
const person = (firstName, lastName, extra = {}) => ({ firstName, lastName, isSuperAdmin: false, activeAdminRole: null, activeCongregationId: 'congA', accountStatus: 'ACTIVE', ...extra });

before(async () => {
  store = new MemoryStore();
  await put('congregations', 'congA', { name: 'Bayombong Congregation' });
  await put('people', 'juan01', person('Juan', 'Dela Cruz'));
  await put('people', 'rosa01', person('Rosa', 'Lim'));
  await put('people', 'go0001', person('Group', 'Overseer', { activeGroupId: 'g1' }));
  await put('people', 'as0001', person('Group', 'Assistant'));
  await put('people', 'other1', person('Ana', 'Lopez'));
  await put('people', 'sec001', person('Sec', 'Retary', { activeAdminRole: 'SECRETARY' }));
  await put('groups', 'g1', { name: 'FS Group 5', congregationId: 'congA', overseerPersonId: 'go0001', assistantPersonId: 'as0001' });
  await put('groups', 'g2', { name: 'FS Group 6', congregationId: 'congA', overseerPersonId: 'sec001' });
  for (const [pid, gid] of [['juan01', 'g1'], ['rosa01', 'g1'], ['go0001', 'g1'], ['as0001', 'g1'], ['other1', 'g2']]) {
    await put('roleAssignments', `ra_${pid}`, { personId: pid, congregationId: 'congA', roleType: 'PUBLISHER:REGULAR_PUBLISHER', status: 'ACTIVE', groupId: gid });
  }
  await put('roleAssignments', 'ra_sec', { personId: 'sec001', congregationId: 'congA', roleType: 'ADMIN:SECRETARY', status: 'ACTIVE' });
  for (const [id, pw] of [['juan01', 'JuanDela1'], ['rosa01', 'RosaLim01'], ['go0001', 'Overseer1'], ['as0001', 'Assistant1'], ['other1', 'AnaLopez1'], ['sec001', 'Secretary1']]) {
    await store.createAccount(id, await hashPassword(pw));
  }
  server = createApp(store, { authOptions: { secret: SECRET, limits: { login: { max: 1000 } } } }).listen(0);
  base = `http://127.0.0.1:${server.address().port}`;
});
after(() => server.close());

const call = (method, path, body, token) => fetch(`${base}${path}`, {
  method, headers: { 'content-type': 'application/json', ...(token ? { authorization: `Bearer ${token}` } : {}) }, ...(body ? { body: JSON.stringify(body) } : {}),
});
const getJ = async (path, token) => { const r = await call('GET', path, null, token); return { status: r.status, body: await r.json() }; };
const login = async (id, password) => (await (await call('POST', '/v1/auth/login', { email: `${id}@gopreach.app`, password })).json()).accessToken;
const push = async (token, ...ops) => (await (await call('POST', '/v1/sync/push', { ops }, token)).json()).results;
const log = (token, query = '') => getJ(`/v1/companion/group-activity${query}`, token);
const hh = (extra = {}) => ({ name: 'MARIA SANTOS', contact: '0917-123-4567', remarks: 'likes the garden', publisherPersonId: 'juan01', createdByPersonId: 'juan01', congregationId: 'congA', pipelineStage: 'SEARCHING', ...extra });

test('a publisher\'s work is logged for their FS Group: records, status, visits, recycle bin, preaching, report and sign-in', async () => {
  const juan = await login('juan01', 'JuanDela1');
  const overseer = await login('go0001', 'Overseer1');
  const day = 86_400_000;
  const offlineAt = Date.now() - 2 * day; // made offline two days ago, sent now

  assert.deepEqual((await push(juan, { collection: 'interestedPeople', id: 'hh1', op: 'set', data: hh(), at: offlineAt })).map((r) => r.status), ['ok']);
  await push(juan, { collection: 'interestedPeople', id: 'hh1', op: 'set', data: hh({ contact: '0918-000-0000', barangay: 'Bonfal' }) });
  await push(juan, { collection: 'interestedPeople', id: 'hh1', op: 'set', data: hh({ contact: '0918-000-0000', barangay: 'Bonfal', pipelineStage: 'RETURN_VISIT' }) });
  await push(juan, { collection: 'interestedPeople/hh1/visits', id: 'v1', op: 'set', data: { interestedPersonId: 'hh1', visitDate: Date.now(), outcome: 'CALL_AGAIN', createdByPersonId: 'juan01', publisherPersonId: 'juan01' } });
  await push(juan, { collection: 'interestedPeople/hh1/visits', id: 'v1', op: 'delete' });
  await push(juan, { collection: 'interestedPeople', id: 'hh1', op: 'set', data: hh({ contact: '0918-000-0000', barangay: 'Bonfal', pipelineStage: 'RETURN_VISIT', status: 'INACTIVE' }) });
  await push(juan, { collection: 'interestedPeople', id: 'hh1', op: 'set', data: hh({ contact: '0918-000-0000', barangay: 'Bonfal', pipelineStage: 'RETURN_VISIT', status: 'ACTIVE' }) });
  const preaching = await push(juan, { collection: 'preachingTimeRecords', id: 'pt1', op: 'set', data: { publisherPersonId: 'juan01', userId: 'juan01', congregationId: 'congA', date: Date.now(), minutes: 90 } });
  assert.equal(preaching[0].status, 'ok', preaching[0].reason);

  const { status, body } = await log(overseer);
  assert.equal(status, 200);
  assert.equal(body.group.name, 'FS Group 5');
  assert.deepEqual(body.members.map((m) => m.personId).sort(), ['as0001', 'go0001', 'juan01', 'rosa01']);
  const types = body.entries.map((e) => e.type);
  for (const t of ['LOGIN', 'HOUSEHOLDER_ADDED', 'HOUSEHOLDER_UPDATED', 'STATUS_CHANGED', 'VISIT_ADDED', 'VISIT_DELETED', 'HOUSEHOLDER_DELETED', 'HOUSEHOLDER_RESTORED', 'PREACHING_RECORDED']) {
    assert.ok(types.includes(t), `${t} is logged`);
  }
  // newest first, each with the publisher's name, the record id and the time
  assert.deepEqual(body.entries.map((e) => e.at), [...body.entries.map((e) => e.at)].sort((a, b) => b - a));
  const added = body.entries.find((e) => e.type === 'HOUSEHOLDER_ADDED');
  assert.equal(added.name, 'Juan Dela Cruz');
  assert.equal(added.summary, 'Added a householder record');
  assert.equal(added.recordId, 'hh1');
  assert.equal(added.at, offlineAt, 'an offline change keeps the time it was made');
  assert.equal(body.entries.find((e) => e.type === 'VISIT_ADDED').summary, 'Recorded a return visit');
  assert.equal(body.entries.find((e) => e.type === 'VISIT_DELETED').summary, 'Deleted a visit record');
  // which fields changed, never their values; no householder name, contact or remarks anywhere
  assert.deepEqual(body.entries.find((e) => e.type === 'HOUSEHOLDER_UPDATED').details, [{ label: 'Changed', value: 'Barangay, Contact' }]);
  const text = JSON.stringify(body);
  for (const secret of ['MARIA', '0917', '0918', 'garden', 'Bonfal', 'JuanDela1', 'accessToken']) assert.ok(!text.includes(secret), `${secret} is not exposed`);
});

test('only the FS Group\'s Overseer, Servant or Assistant may read it, and only their own group', async () => {
  const juan = await login('juan01', 'JuanDela1');
  const assistant = await login('as0001', 'Assistant1');
  const otherOverseer = await login('sec001', 'Secretary1'); // Secretary and overseer of FS Group 6
  const ana = await login('other1', 'AnaLopez1');

  assert.equal((await log(juan)).status, 403, 'a publisher is refused');
  assert.equal((await log(juan)).body.error, 'not-group-officer');
  assert.equal((await log(ana)).status, 403);
  const asst = await log(assistant);
  assert.equal(asst.status, 200, 'the Group Assistant is allowed');
  assert.ok(asst.body.entries.some((e) => e.personId === 'juan01'));

  await push(ana, { collection: 'interestedPeople', id: 'hh_ana', op: 'set', data: hh({ publisherPersonId: 'other1', createdByPersonId: 'other1' }) });
  const six = await log(otherOverseer);
  assert.equal(six.status, 200);
  assert.equal(six.body.group.name, 'FS Group 6');
  assert.ok(six.body.entries.length > 0 && six.body.entries.every((e) => e.personId === 'other1' || e.personId === 'sec001'), 'only FS Group 6');
  assert.ok(!(await log(assistant)).body.entries.some((e) => e.personId === 'other1'), 'FS Group 5 never sees FS Group 6');
  assert.equal((await log(otherOverseer, '?member=juan01')).status, 403, 'a publisher of another group cannot be asked for');
});

test('filters: publisher, activity type, date range and paging', async () => {
  const overseer = await login('go0001', 'Overseer1');
  const rosa = await login('rosa01', 'RosaLim01');
  await push(rosa, { collection: 'interestedPeople', id: 'hh_rosa', op: 'set', data: hh({ publisherPersonId: 'rosa01', createdByPersonId: 'rosa01' }) });

  const onlyRosa = await log(overseer, '?member=rosa01');
  assert.ok(onlyRosa.body.entries.length >= 2 && onlyRosa.body.entries.every((e) => e.personId === 'rosa01'));
  const logins = await log(overseer, '?types=LOGIN');
  assert.ok(logins.body.entries.length > 0 && logins.body.entries.every((e) => e.type === 'LOGIN'));
  const some = await log(overseer, '?types=HOUSEHOLDER_ADDED,VISIT_DELETED');
  assert.deepEqual([...new Set(some.body.entries.map((e) => e.type))].sort(), ['HOUSEHOLDER_ADDED', 'VISIT_DELETED']);
  const lastDay = await log(overseer, `?from=${Date.now() - 86_400_000}&to=${Date.now() + 1000}`);
  assert.ok(!lastDay.body.entries.some((e) => e.recordId === 'hh1' && e.type === 'HOUSEHOLDER_ADDED'), 'the two-day-old offline entry is outside today');

  const all = (await log(overseer, '?limit=100')).body.entries;
  const seen = [];
  let next = '';
  for (let i = 0; i < 50; i++) {
    const page = await log(overseer, `?limit=3${next ? `&before=${encodeURIComponent(next)}` : ''}`);
    seen.push(...page.body.entries.map((e) => e.id));
    if (!page.body.next) break;
    next = page.body.next;
  }
  assert.deepEqual(seen, all.map((e) => e.id), 'pages add up to the whole log, in order, without repeats');
});

test('MCT sign-ins made offline are sent later, once; nothing else can be written, edited or read through the sync', async () => {
  const juan = await login('juan01', 'JuanDela1');
  const overseer = await login('go0001', 'Overseer1');
  const at = Date.now() - 3 * 3_600_000;
  const ev = { id: 'mct-login-0001', type: 'LOGIN', at, method: 'pattern' };
  const sent = await (await call('POST', '/v1/companion/activity', { events: [ev, { id: 'mct-fake-00001', type: 'HOUSEHOLDER_DELETED', at }] }, juan)).json();
  assert.deepEqual(sent.accepted, ['mct-login-0001'], 'only sign-ins may be reported by an app');
  await call('POST', '/v1/companion/activity', { events: [ev] }, juan); // sent again after a lost answer
  const mct = (await log(overseer, '?types=LOGIN&member=juan01')).body.entries.filter((e) => e.app === 'MCT' && e.summary.includes('Ministry Coordinates Tracker'));
  assert.equal(mct.length, 1, 'idempotent');
  assert.equal(mct[0].at, at, 'the time it happened');
  assert.deepEqual(mct[0].details, [{ label: 'Method', value: 'Pattern' }]);

  // The log is not a sync collection: a push cannot change it and a pull does not return it.
  const before = await store.secList(ACTIVITY_KIND, 'juan01');
  await push(juan, { collection: ACTIVITY_KIND, id: before[0].id, op: 'delete' }, { collection: ACTIVITY_KIND, id: 'forged', op: 'set', data: { personId: 'rosa01', type: 'LOGIN' } });
  assert.equal((await store.secList(ACTIVITY_KIND, 'juan01')).length, before.length);
  assert.equal((await store.secList(ACTIVITY_KIND, 'rosa01')).filter((r) => r.id === 'forged').length, 0);
  const pulled = await getJ(`/v1/sync/pull?since=0&collections=${ACTIVITY_KIND}`, overseer);
  assert.ok(!(pulled.body.changes ?? []).some((c) => c.data?.type === 'LOGIN'));
});

test('/v1/companion/me says who may open the FS Group Activity Log', async () => {
  const me = async (id, pw) => (await getJ('/v1/companion/me', await login(id, pw))).body;
  assert.deepEqual((await me('go0001', 'Overseer1')).groupActivity, { groupId: 'g1', group: 'FS Group 5' });
  assert.deepEqual((await me('sec001', 'Secretary1')).groupActivity, { groupId: 'g2', group: 'FS Group 6' }, 'a Secretary who oversees a group: that group');
  assert.equal((await me('juan01', 'JuanDela1')).groupActivity, null);
});

test('activitiesFor: report submission, preaching, automatic wording; activityTime trusts only a believable device time', () => {
  const report = activitiesFor({ collection: 'monthlyReports', id: 'r1', before: { status: 'DRAFT' }, after: { status: 'SUBMITTED', periodMonth: Date.UTC(2026, 10, 15) } });
  assert.equal(report[0].type, 'REPORT_SUBMITTED');
  assert.equal(report[0].summary, 'Submitted the November 2026 field service report');
  assert.deepEqual(activitiesFor({ collection: 'monthlyReports', id: 'r1', before: { status: 'SUBMITTED' }, after: { status: 'SUBMITTED', remarks: 'x' } }), [], 'a resave is not a new submission');
  assert.equal(activitiesFor({ collection: 'preachingTimeRecords', id: 'p', before: null, after: { date: 1 } })[0].type, 'PREACHING_RECORDED');
  assert.deepEqual(activitiesFor({ collection: 'interestedPeople', id: 'h', before: hh(), after: { ...hh(), updatedAt: 5 } }), [], 'a save that changes nothing is not logged');
  assert.deepEqual(activitiesFor({ collection: 'people', id: 'x', before: null, after: {} }), []);
  const now = 1_800_000_000_000;
  assert.equal(activityTime([now - 3_600_000], now), now - 3_600_000);
  assert.equal(activityTime([now + 3_600_000], now), now, 'a clock in the future is not believed');
  assert.equal(activityTime([now - 90 * 86_400_000], now), now, 'nor a very old one');
  assert.equal(activityTime(['x', undefined, now - 1000], now), now - 1000);
});

test('housekeeping removes entries after about 13 months', async () => {
  await store.secPut(ACTIVITY_KIND, 'old_entry', 'juan01', { id: 'old_entry', at: 1, personId: 'juan01', type: 'LOGIN', groupId: 'g1', congregationId: 'congA' });
  assert.ok(await purgeGroupActivity(store, Date.now() + 401 * 86_400_000) >= 1);
  assert.equal(await store.secGet(ACTIVITY_KIND, 'old_entry'), null);
});

test('deleting a householder with its visits in one upload is one entry, not one per visit', async () => {
  const juan = await login('juan01', 'JuanDela1');
  const overseer = await login('go0001', 'Overseer1');
  await push(juan, { collection: 'interestedPeople', id: 'hh_gone', op: 'set', data: hh() });
  await push(juan, { collection: 'interestedPeople/hh_gone/visits', id: 'vg1', op: 'set', data: { interestedPersonId: 'hh_gone', visitDate: Date.now(), outcome: 'BUSY', createdByPersonId: 'juan01', publisherPersonId: 'juan01' } });
  await push(juan, { collection: 'interestedPeople/hh_gone/visits', id: 'vg1', op: 'delete' }, { collection: 'interestedPeople', id: 'hh_gone', op: 'delete' });
  const entries = (await log(overseer, '?member=juan01&limit=100')).body.entries.filter((e) => e.recordId === 'hh_gone' || e.parentId === 'hh_gone');
  assert.deepEqual(entries.map((e) => e.type), ['HOUSEHOLDER_DELETED', 'VISIT_ADDED', 'HOUSEHOLDER_ADDED']);
});

test('one answer per change, whatever the Activity Log meets (an impossible date)', async () => {
  const juan = await login('juan01', 'JuanDela1');
  await push(juan, { collection: 'interestedPeople', id: 'hh_odd', op: 'set', data: hh() });
  const results = await push(juan,
    { collection: 'interestedPeople/hh_odd/visits', id: 'v_odd', op: 'set', data: { interestedPersonId: 'hh_odd', visitDate: 1e20, outcome: 'BUSY', createdByPersonId: 'juan01', publisherPersonId: 'juan01' } },
    { collection: 'interestedPeople', id: 'hh_odd2', op: 'set', data: hh() });
  assert.equal(results.length, 2, 'the apps match answers to changes by position');
  assert.deepEqual(results.map((r) => [r.id, r.status]), [['v_odd', 'ok'], ['hh_odd2', 'ok']]);
  assert.deepEqual(activitiesFor({ collection: 'interestedPeople/hh_odd/visits', id: 'v', before: null, after: { visitDate: 1e20 } })[0].details, [{ label: 'Visit date', value: '—' }]);
});
