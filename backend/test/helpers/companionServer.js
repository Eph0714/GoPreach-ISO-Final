// A throwaway GoPreach server for the Ministry Coordinates Tracker end-to-end tests (the Flutter project starts it).
// In-memory store, test people only; with --serve it prints "READY <port>" and serves until killed. Never used in production.
// Without --serve it does nothing: `node --test` runs every file under test/, and a server that never stops would hang the suite.
import { MemoryStore } from '../../src/memoryStore.js';
import { createApp } from '../../src/app.js';
import { hashPassword } from '../../src/passwords.js';

const store = new MemoryStore();
const put = (c, id, data) => store.transaction((tx) => tx.put(c, id, data, 'seed'));
const person = (firstName, lastName, extra = {}) => ({ firstName, lastName, isSuperAdmin: false, activeAdminRole: null, activeCongregationId: 'congA', accountStatus: 'ACTIVE', ...extra });

await put('congregations', 'congA', { name: 'Test Congregation' });
await put('people', 'juan01', person('Juan', 'Dela Cruz', { middleInitial: 'S' }));
await put('people', 'sec001', person('Sec', 'Retary', { activeAdminRole: 'SECRETARY', username: 'sec.retary' }));
await put('people', 'ana001', person('Ana', 'Lopez', { username: 'ana.lopez' }));
// For trying "Set up my account" on a phone: a publisher record with no username.
await put('people', 'pedro01', person('Pedro', 'Santos'));
await put('groups', 'g1', { name: 'Group 1', congregationId: 'congA', overseerPersonId: 'sec001' });
for (const pid of ['juan01', 'ana001', 'pedro01']) await put('roleAssignments', `ra_${pid}`, { personId: pid, congregationId: 'congA', roleType: 'PUBLISHER:REGULAR_PUBLISHER', status: 'ACTIVE', groupId: 'g1' });
await put('roleAssignments', 'ra_sec', { personId: 'sec001', congregationId: 'congA', roleType: 'ADMIN:SECRETARY', status: 'ACTIVE' });
await store.createAccount('sec001', await hashPassword('Secretary1'));
await store.createAccount('ana001', await hashPassword('AnaLopez1'));
// A GoPreach record of Juan that the phone does not have yet, with fields MCT never shows.
await put('interestedPeople', 'gp_rec_1', { name: 'MARIA SANTOS', publisherPersonId: 'juan01', createdByPersonId: 'juan01', congregationId: 'congA', pipelineStage: 'BIBLE_STUDY', gender: 'FEMALE', contact: '0917-000', province: 'Nueva Vizcaya', createdAt: 1700000000000, updatedAt: 1700000000000 });
await put('interestedPeople/gp_rec_1/visits', 'gp_visit_1', { interestedPersonId: 'gp_rec_1', visitDate: 1700000000000, outcome: 'NEXT_TOPIC', topicDiscussed: 'Lesson 3', createdByPersonId: 'juan01', publisherPersonId: 'juan01', createdAt: 1700000000000 });
await put('interestedPeople', 'gp_other', { name: 'NOT JUANS', publisherPersonId: 'ana001', congregationId: 'congA', pipelineStage: 'SEARCHING' });

const secret = 'e2e-secret-e2e-secret-e2e-secret-x';
const app = createApp(store, { authOptions: { secret, limits: { login: { max: 10000 }, companion: { match: { max: 10000 }, request: { max: 10000 } } } } });
if (process.argv.includes('--serve')) {
  const server = app.listen(Number(process.env.E2E_PORT ?? 0), '127.0.0.1', () => console.log(`READY ${server.address().port}`));
}
