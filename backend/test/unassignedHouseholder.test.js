import { test, before, after } from 'node:test';
import assert from 'node:assert/strict';
import { MemoryStore } from '../src/memoryStore.js';
import { createApp } from '../src/app.js';

/**
 * Unassigned House Holder (pipelineStage UNASSIGNED_HH): encoded by an FS Group's Overseer, Servant or Assistant (or a congregation-wide manager) with no publisher,
 * given to a publisher only by them, and moved to Searching / Return Visit / Bible Study only once it has a publisher. Nothing moves back into it.
 */
let store, server, base;
const put = (c, id, data) => store.transaction((tx) => tx.put(c, id, data, 'seed'));
const person = (activeAdminRole, extra = {}) => ({ isSuperAdmin: false, activeAdminRole, activeCongregationId: 'c1', ...extra });
const call = async (who, path, body) => {
  const r = await fetch(base + path, { method: body ? 'POST' : 'GET', headers: { 'content-type': 'application/json', 'x-dev-person': who }, body: body ? JSON.stringify(body) : undefined });
  return { status: r.status, body: await r.json() };
};
const setDoc = async (who, id, data) => (await call(who, '/v1/sync/push', { ops: [{ collection: 'interestedPeople', id, op: 'set', data }] })).body.results[0];
const hh = (owner, extra = {}) => ({ congregationId: 'c1', pipelineStage: 'UNASSIGNED_HH', name: 'JUAN', status: 'ACTIVE', publisherPersonId: owner, ...extra });

before(async () => {
  store = new MemoryStore();
  await put('congregations', 'c1', { name: 'Alpha' });
  await put('people', 'ovr', person('REGULAR_ELDER', { activeGroupId: 'g1' }));
  await put('people', 'ast', person(null));
  await put('people', 'p1', person(null));
  await put('people', 'p2', person(null));
  await put('people', 'svc', person('SERVICE_OVERSEER'));
  await put('groups', 'g1', { id: 'g1', congregationId: 'c1', overseerPersonId: 'ovr', assistantPersonId: 'ast', status: 'ACTIVE', name: 'Group One' });
  await put('roleAssignments', 'raP1', { personId: 'p1', congregationId: 'c1', groupId: 'g1', status: 'ACTIVE', roleType: 'PUBLISHER:REGULAR_PUBLISHER' });
  await put('roleAssignments', 'raP2', { personId: 'p2', congregationId: 'c1', groupId: 'g1', status: 'ACTIVE', roleType: 'PUBLISHER:REGULAR_PUBLISHER' });
  server = createApp(store, { devAuth: true }).listen(0);
  base = `http://127.0.0.1:${server.address().port}`;
});
after(() => server.close());

test('the FS Group officers and the congregation-wide managers encode one, with no publisher; a publisher cannot', async () => {
  assert.equal((await setDoc('ovr', 'h1', hh(''))).status, 'ok', 'Group Overseer');
  assert.equal((await setDoc('ast', 'h2', hh(''))).status, 'ok', 'Group Assistant');
  assert.equal((await setDoc('svc', 'h3', hh(''))).status, 'ok', 'Service Overseer');
  assert.equal((await setDoc('p1', 'h4', hh(''))).status, 'denied', 'a publisher');
  assert.equal((await setDoc('ovr', 'h5', hh('p1'))).status, 'denied', 'created already assigned');
  assert.equal((await setDoc('ovr', 'h6', { congregationId: 'c1', pipelineStage: 'UNASSIGNED_HH', name: 'ONLY A NAME', publisherPersonId: '' })).status, 'ok', 'only the name is needed');
});

test('only the officers assign it; nobody takes one for themselves', async () => {
  await put('interestedPeople', 'a1', hh(''));
  assert.equal((await setDoc('p1', 'a1', hh('p1'))).status, 'denied', 'a publisher taking it');
  assert.equal((await setDoc('ast', 'a1', hh('p1'))).status, 'ok', 'the Group Assistant assigns it');
  assert.equal((await setDoc('p1', 'a1', hh('p2'))).status, 'denied', 'the assigned publisher handing it on');
  assert.equal((await setDoc('ovr', 'a1', hh('p2'))).status, 'ok', 'the Group Overseer reassigns it');
});

test('it leaves the list only once assigned, and nothing moves back into it', async () => {
  await put('interestedPeople', 'm1', hh(''));
  for (const stage of ['SEARCHING', 'RETURN_VISIT', 'BIBLE_STUDY']) {
    assert.equal((await setDoc('ovr', 'm1', hh('', { pipelineStage: stage }))).status, 'denied', `unassigned, to ${stage}`);
  }
  await put('interestedPeople', 'm2', hh('p1'));
  assert.equal((await setDoc('p1', 'm2', hh('p1', { pipelineStage: 'RETURN_VISIT' }))).status, 'ok', 'the assigned publisher moves it');
  assert.equal((await setDoc('p1', 'm2', hh('p1', { pipelineStage: 'UNASSIGNED_HH' }))).status, 'denied', 'back into the list');
  await put('interestedPeople', 'm3', hh('p2'));
  assert.equal((await setDoc('ovr', 'm3', hh('p2', { pipelineStage: 'BIBLE_STUDY' }))).status, 'ok', 'the officer moves an assigned one');
});
