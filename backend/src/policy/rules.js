/**
 * Server-side port of docs/legacy-firebase/firestore.rules for every collection except the three drawing collections (see drawings.js).
 *
 * This is a FAITHFUL port: each `allow` below mirrors one `allow` in docs/legacy-firebase/firestore.rules, including the places where that file
 * is deliberately coarse (plain `isSignedIn()`), so moving to this server does not change who can do what today. The
 * known weak spots the rules file itself documents are NOT tightened here; they are listed in backend/README.md as a
 * separate hardening step, to be done with a data audit rather than as a side effect of the migration.
 *
 * Conventions:
 *   - `actor`    who is calling (people/{personId}); `actor.known` = that document exists (Firestore `exists(people/me)`).
 *   - `old`      the stored document's data, or null when it does not exist (Firestore `resource.data`).
 *   - `next`     the document being written (Firestore `request.resource.data`).
 *   - Firestore `x.get('k', d)` becomes `x.k ?? d`.
 *   - Subcollections arrive as the collection path "parentCollection/parentId/sub" (e.g. interestedPeople/abc/visits).
 */
import { reportWindow, windowMessage, monthKey } from '../reportWindow.js';
import { ok, deny, isSlotHolder } from './index.js';

// Group chats of a whole congregation: Admin, Coordinator Elder, Service Overseer and Secretary (an assigned role counts, not only the active one: see roleIn).
const ROLES_CHAT = ['ADMIN_PER_CONGREGATION', 'COORDINATOR_ELDER', 'SERVICE_OVERSEER', 'SECRETARY'];
const ROLES_REPORTS = ['ADMIN_PER_CONGREGATION', 'COORDINATOR_ELDER', 'REGULAR_ELDER', 'SERVICE_OVERSEER', 'SECRETARY'];
const ROLES_WIDE = ['ADMIN_PER_CONGREGATION', 'COORDINATOR_ELDER', 'SERVICE_OVERSEER', 'SECRETARY']; // same set as CONGREGATION_WIDE_ROLES in index.js
const ROLES_APP_SETTINGS = ROLES_REPORTS;

const nul = (v) => v ?? null;
const ELDER_ROLES = ['COORDINATOR_ELDER', 'SERVICE_OVERSEER', 'SECRETARY', 'REGULAR_ELDER'];
const same = (a, b) => JSON.stringify(a ?? null) === JSON.stringify(b ?? null);
/** Equal whatever the order of the keys (two apps write the same document with their own key order). */
const sortKeys = (v) => (Array.isArray(v) ? v.map(sortKeys) : v && typeof v === 'object' ? Object.fromEntries(Object.keys(v).sort().map((k) => [k, sortKeys(v[k])])) : v);
const deepSame = (a, b) => same(sortKeys(a), sortKeys(b));
const live = (doc) => (doc && !doc.deleted ? doc.data : null);

/** Keys whose value differs between two documents (Firestore `request.resource.data.diff(resource.data).affectedKeys()`). */
function affectedKeys(a, b) {
  const keys = new Set([...Object.keys(a ?? {}), ...Object.keys(b ?? {})]);
  return [...keys].filter((k) => !same(a?.[k], b?.[k]));
}

/** Everything a rule needs to know about the caller beyond the actor fields: their optional access grant. */
export async function loadGrant(personId, get) {
  const g = live(await get('userAccessGrants', personId));
  if (!g) return { has: false, permissions: [], scopeType: null, scopeCongregationIds: [], circuitCode: null };
  return {
    has: true,
    permissions: Array.isArray(g.permissions) ? g.permissions : [],
    scopeType: g.scopeType ?? null,
    scopeCongregationIds: Array.isArray(g.scopeCongregationIds) ? g.scopeCongregationIds : [],
    circuitCode: g.circuitCode ?? null,
  };
}

/** Builds the helper functions docs/legacy-firebase/firestore.rules defines at the top of the file, bound to one caller. */
function helpers(actor, grant, get) {
  const me = actor.personId;
  const sa = actor.isSuperAdmin;
  const inCong = (cong) => nul(actor.congregationId) === nul(cong);

  const grantScopeIncludes = (cong) =>
    grant.scopeType === 'ALL_CONGREGATIONS' || (grant.scopeType === 'SELECTED_CONGREGATIONS' && grant.scopeCongregationIds.includes(cong));
  const restrictedAllows = (permission, cong) => !grant.has || (grant.permissions.includes(permission) && grantScopeIncludes(cong));
  const restrictedAllowsPermission = (permission) => !grant.has || grant.permissions.includes(permission);

  // A role list that holds all four congregation-wide roles also opens to someone who was ASSIGNED one of them while their active role is a publisher
  // category (loadActor reads the assignments): the assigned role counts, not the category they are shown under.
  const hasAdminRole = (r) => actor.adminRole === r || (actor.assignedWideRoles?.includes(r) ?? false);
  const allWide = (roles) => ROLES_WIDE.every((r) => roles.includes(r));
  const roleIn = (roles, cong) => actor.known && (sa || (inCong(cong) && (roles.includes(actor.adminRole) || (allWide(roles) && (actor.wideCongregations?.has(cong) ?? false)))));

  return {
    me, sa, grant, actor, get,
    restrictedAllows,
    restrictedAllowsPermission,
    /** Congregation filter for reads: own congregation, a record with none, or one the caller's grant scope covers. */
    readableCongregation: (cong) => cong == null || inCong(cong) || (grant.has && grantScopeIncludes(cong)),
    canManageGroupChatsFor: (cong) => roleIn(ROLES_CHAT, cong),
    canManagePublisherReportsFor: (cong) => roleIn(ROLES_REPORTS, cong),
    /** Congregation-wide roles only (no Regular Elder): they write any publisher's report of their own congregation. */
    canManageReportsAsCongregationRole: (cong) => roleIn(ROLES_WIDE, cong),
    canManageRoleAssignmentsFor: (cong) => roleIn(ROLES_WIDE, cong),
    canManageTerritoryAssignmentsFor: (cong) => roleIn(ROLES_WIDE, cong),
    /** The Admin of that congregation and the Super Admin: the language of the three Midweek Meeting section headings. */
    canSetMeetingLanguageFor: (cong) => roleIn(['ADMIN_PER_CONGREGATION'], cong),
    canManageTrashFor: (cong) => actor.known && (sa || (cong != null && inCong(cong) && ROLES_WIDE.includes(actor.adminRole))),
    canManageCreditHourCategories: () => actor.known && (sa || actor.adminRole === 'ADMIN_PER_CONGREGATION'),
    inMyActiveCongregation: (cong) => sa || (actor.known && inCong(cong)),
    hasManageUsers: () => grant.permissions.includes('MANAGE_USERS'),
    /** Admin / Coordinator Elder / Service Overseer / Secretary of that congregation (never a grant account): may send its Field Service Report to the Circuit Overseer. */
    canSubmitFieldServiceFor: (cong) => actor.known && !grant.has && inCong(cong) && ROLES_WIDE.includes(actor.adminRole),
    /** A Circuit Overseer: a grant that carries a Circuit Code, for a congregation inside its scope. */
    isCircuitOverseerFor: (cong) => grant.has && grant.circuitCode != null && grantScopeIncludes(cong),
    async isSlotHolderOfGroup(groupId) {
      if (groupId == null) return false;
      const g = live(await get('groups', groupId));
      return !!g && [g.overseerPersonId ?? '', g.servantPersonId ?? '', g.assistantPersonId ?? ''].includes(me);
    },
    async canEditPersonProfile(targetId) {
      if (!actor.known) return false;
      if (sa) return true;
      if (!ROLES_WIDE.some(hasAdminRole) || actor.congregationId == null) return false;
      const t = live(await get('people', targetId));
      return !!t && [null, actor.congregationId].includes(nul(t.activeCongregationId));
    },
    /**
     * An Overseer, Servant or Assistant of an FS Group may edit the personal details of the publishers of THAT group (never their sign-in, their
     * classification, their congregation or their Super Admin flag: see GROUP_PROFILE_FIELDS). The group is read from the publisher's role assignment.
     */
    async canEditGroupMemberProfile(targetId) {
      if (!actor.known || grant.has || typeof actor.list !== 'function') return false;
      const t = live(await get('people', targetId));
      const cong = nul(t?.activeCongregationId);
      if (!t || cong == null || cong !== nul(actor.congregationId)) return false;
      for (const row of await actor.list('roleAssignments', cong)) {
        const a = row.data ?? {};
        if (a.personId !== targetId || !String(a.roleType ?? '').startsWith('PUBLISHER:') || a.groupId == null) continue;
        const g = live(await get('groups', a.groupId));
        if (g && nul(g.congregationId) === cong && [g.overseerPersonId ?? '', g.servantPersonId ?? '', g.assistantPersonId ?? ''].includes(me)) return true;
      }
      return false;
    },
    /**
     * An Overseer, Servant or Assistant of an FS Group manages the sign-in (username, temporary password) of the plain publishers of THEIR OWN group: someone with an active publisher
     * role in that group and nothing above it - no admin-track role, not the Super Admin, not an officer of any FS Group (their own group's included), and never the caller. Everything is
     * read from the database; a grant (restricted) account never qualifies.
     */
    async canManageGroupMemberAccount(targetId) {
      if (!actor.known || grant.has || typeof actor.list !== 'function' || targetId == null || targetId === me) return false;
      const cong = nul(actor.congregationId);
      const t = live(await get('people', targetId));
      if (!t || cong == null || nul(t.activeCongregationId) !== cong || t.isSuperAdmin === true || nul(t.activeAdminRole) != null) return false;
      const mine = new Set();
      for (const row of await actor.list('groups', cong)) {
        const g = row.data ?? {};
        if (row.deleted || nul(g.congregationId) !== cong) continue;
        const slots = [g.overseerPersonId, g.servantPersonId, g.assistantPersonId];
        if (slots.includes(targetId)) return false;
        if (slots.includes(me)) mine.add(row.id);
      }
      if (!mine.size) return false;
      let inMyGroup = false;
      for (const row of await actor.list('roleAssignments', cong)) {
        const a = row.data ?? {};
        if (a.personId !== targetId || (a.status ?? 'ACTIVE') !== 'ACTIVE') continue;
        const type = String(a.roleType ?? '');
        if (type.startsWith('ADMIN:')) return false;
        if (type.startsWith('PUBLISHER:') && type !== 'PUBLISHER:REMOVED_PUBLISHER' && mine.has(a.groupId)) inMyGroup = true;
      }
      return inMyGroup;
    },
    async canManageCredentialsFor(targetId) {
      if (!actor.known) return false;
      if (sa) return true;
      const t = live(await get('people', targetId));
      if (!t || actor.congregationId == null || actor.congregationId !== nul(t.activeCongregationId)) return false;
      const targetRole = nul(t.activeAdminRole);
      return (hasAdminRole('ADMIN_PER_CONGREGATION') && [null, 'REGULAR_ELDER', 'MINISTERIAL_SERVANT'].includes(targetRole)) ||
        (['COORDINATOR_ELDER', 'SERVICE_OVERSEER', 'SECRETARY'].some(hasAdminRole) && targetRole === null);
    },
    /** Same congregation by id, or by the congregation's display name (guards against duplicated congregation documents). */
    async inMyActiveCongregationByNameOrId(cong) {
      if (sa || (actor.known && inCong(cong))) return true;
      if (!actor.known || cong == null) return false;
      const nameOf = async (id) => (id == null ? null : nul(live(await get('congregations', id))?.name));
      const target = await nameOf(cong);
      return target != null && (await nameOf(actor.congregationId)) === target;
    },
  };
}

/** May [actor] reset the sign-in of [targetId]? The same rule that lets them edit that person's username. */
export async function canManageCredentials(actor, grant, targetId, get) {
  const h = helpers(actor, grant, get);
  return (await h.canManageCredentialsFor(targetId)) || (await h.canManageGroupMemberAccount(targetId));
}

/**
 * A temporary password is shown ONLY to the Super Admin and to the congregation Admin (the Admin role in use) of the person's own congregation: never to the person, to the other
 * congregation roles, to FS Group officers or to a Circuit Overseer. Everybody else is sent the person record without it.
 */
export async function mayViewTemporaryPassword(actor, grant, targetId, get) {
  if (!actor?.known || grant?.has) return false;
  if (actor.isSuperAdmin) return true;
  return actor.adminRole === 'ADMIN_PER_CONGREGATION' && (await canManageCredentialsStrict(actor, grant, targetId, get));
}

/** The congregation roles' reach over sign-ins only (whether an account may be used is theirs, not an FS Group officer's). */
export async function canManageCredentialsStrict(actor, grant, targetId, get) {
  return helpers(actor, grant, get).canManageCredentialsFor(targetId);
}

/** The personal details of a publisher record (the fields of its edit forms): the only ones an FS Group's own roles may change. */
export const GROUP_PROFILE_FIELDS = [
  'firstName', 'lastName', 'middleInitial', 'extensionName', 'address', 'contact', 'province', 'cityMunicipality', 'barangay', 'contactPerson', 'contactPersonNumber',
  'remarks', 'email', 'gender', 'birthdate', 'baptismalDate', 'gpsLat', 'gpsLng',
];

const isPrivilegedRoleType = (roleType) => roleType === 'ADMIN:SUPER_ADMIN' || roleType === 'ADMIN:CIRCUIT_OVERSEER';

/** Owner-only collections: the document's own publisherPersonId must be the caller. */
const OWNER_ONLY = new Set([
  'bibleTextCategories', 'bibleTextRecords', 'plannerDays', 'monthlyPlannerGoals', 'weeklyPlannerGoals', 'yearlyPlannerGoals',
  'creditHourRecords', 'manualMinistryCounts', 'ministryTimerSessions', 'favorites',
  // A day's preaching activities recorded in Ministry Coordinates Tracker (several per day); their time and credit hours are also in plannerDays / creditHourRecords.
  'preachingActivities',
]);

/** Collections docs/legacy-firebase/firestore.rules gives plain `allow read, write: if isSignedIn()` (explicitly or via the catch-all). */
const SIGNED_IN_ONLY = new Set([
  'forwardRequests', 'publisherForwardRequests', 'houseHolderAssignments', 'territories', 'schedules', 'elderTitles',
  'auditLog', 'sharedLocations', 'savedLocations', 'cartAssignments', 'locationSharingSettings', 'publisherVisibilitySettings',
  'midweekMeetingSchedules', 'publicTalkSchedules', 'announcements',
]);

const chatParticipant = (h, chat) => (chat?.participantIds ?? []).includes(h.me);
/** The personal details a person edits on their own record, and the five that must not be empty when they do. */
const OWN_DETAIL_FIELDS = ['firstName', 'lastName', 'middleInitial', 'extensionName', 'address', 'contact', 'province', 'cityMunicipality', 'barangay', 'contactPerson', 'contactPersonNumber', 'email', 'gender', 'remarks'];
const OWN_REQUIRED_DETAILS = ['address', 'contact', 'province', 'cityMunicipality', 'barangay'];
const OWN_DETAILS_MESSAGE = 'Please complete your personal details. Full Address, Contact Number, Province, Municipality, and Barangay are required.';

const chatAllowsRead = (h, chat) => h.sa || chatParticipant(h, chat) || h.canManageGroupChatsFor(nul(chat?.congregationId));

/**
 * An FS Group chat (a chat that carries an fsGroupId) belongs to that group's Overseer / Servant / Assistant: they manage ITS participants and nothing else.
 * Never another group's chat, never a chat of another congregation, never from a grant (restricted) account, and only while they still hold a slot of the group.
 */
async function slotManagesChat(h, chat) {
  const gid = nul(chat?.fsGroupId);
  if (!gid || !h.actor.known || h.grant.has || !h.inMyActiveCongregation(nul(chat.congregationId))) return false;
  const g = live(await h.get('groups', gid));
  return !!g && nul(g.congregationId) === nul(chat.congregationId) && (await h.isSlotHolderOfGroup(gid));
}
const chatReadAsync = async (h, chat) => chatAllowsRead(h, chat) || (await slotManagesChat(h, chat));

/** People a slot holder adds to the chat must belong to the chat's congregation (or have none yet): never someone of another congregation. */
async function chatMembersInCongregation(h, cong, ids) {
  for (const pid of ids) {
    const person = live(await h.get('people', pid));
    if (!person || ![null, nul(cong)].includes(nul(person.activeCongregationId))) return false;
  }
  return true;
}
/**
 * The people an FS Group's chat may hold: the publishers whose ACTIVE role assignment names that group (read from the database, never from what the client says),
 * and the group's Overseer, Servant and Assistant. A slot holder can therefore never put someone of another FS Group into the chat.
 */
async function chatMembersInFsGroup(h, groupId, cong, ids) {
  if (!ids.length) return true;
  if (typeof h.actor.list !== 'function') return false;   // cannot verify membership: refuse
  const g = live(await h.get('groups', groupId));
  if (!g || nul(g.congregationId) !== nul(cong)) return false;
  const allowed = new Set([g.overseerPersonId, g.servantPersonId, g.assistantPersonId].filter(Boolean));
  for (const row of await h.actor.list('roleAssignments', cong)) {
    const a = row.data ?? {};
    if (a.groupId === groupId && a.personId && (a.status ?? 'ACTIVE') === 'ACTIVE' && String(a.roleType ?? '').startsWith('PUBLISHER:') && a.roleType !== 'PUBLISHER:REMOVED_PUBLISHER') allowed.add(a.personId);
  }
  return ids.every((pid) => allowed.has(pid));
}
/** A slot holder may create chats of their OWN group: the group's main chat 'fsg_<group>' and further chats 'fsg_<group>_<suffix>' - always tied to that group. */
async function slotMayCreateChat(h, id, next) {
  const gid = nul(next?.fsGroupId);
  if (!gid || !(id === 'fsg_' + gid || id.startsWith('fsg_' + gid + '_')) || !(await slotManagesChat(h, next))) return false;
  const ids = next.participantIds ?? [];
  return (await chatMembersInCongregation(h, next.congregationId, ids)) && (await chatMembersInFsGroup(h, next.fsGroupId, next.congregationId, ids));
}

/**
 * Sensitive collections whose records carry a congregationId. docs/legacy-firebase/firestore.rules lets any signed-in user read many of these
 * (the rules language cannot filter a query, so it could not scope them); this server filters every pull row by row, so it
 * additionally keeps a congregation's records inside that congregation. To loosen one, remove it from this set.
 * Deliberately NOT here: people (an admin must see never-signed-in members, whose congregation is still empty),
 * forwardRequests/publisherForwardRequests/houseHolderAssignments (cross-congregation by design), and global lookups.
 */
const CONGREGATION_SCOPED_READS = new Set([
  'interestedPeople', 'monthlyReports', 'roleAssignments', 'coFieldServiceReportEvents', 'coReceivedReports', 'coAttendanceReportEvents', 'coAttendanceReports', 'publisherCategoryHistory', 'meetingAttendance', 'meetingAttendanceEvents', 'congregationComparativeReports', 'comparativeReportHistory', 'comparativeReportRemarks', 'groups', 'mapPins', 'territoryAssignments',
  'publisherTerritoryAssignments', 'territoryAssignmentBarangays', 'fsGroupReportSnapshots',
]);

/** Splits "interestedPeople/abc/visits" into its parts; null for a top-level collection. */
function subPath(collection) {
  const parts = collection.split('/');
  return parts.length === 3 ? { parent: parts[0], parentId: parts[1], name: parts[2] } : null;
}

// ------------------------------------------------------------------------------------------------------------------
// READ

/** May the caller receive this document in a pull? `data` is the stored document, `id` its id. */
export async function canReadDoc(actor, grant, collection, id, data, get) {
  if (!actor.known) return false;
  const h = helpers(actor, grant, get);
  if (h.sa) return true;
  if (!(await baseRead(h, actor, grant, collection, id, data, get))) return false;
  const sub = subPath(collection);
  if (sub?.parent === 'interestedPeople' && sub.name === 'visits') {
    const parent = live(await get('interestedPeople', sub.parentId));
    return !parent || h.readableCongregation(nul(parent.congregationId));
  }
  // A person always reads their OWN role assignments: a newly enrolled person has no active congregation yet, and could otherwise never find their role.
  if (!sub && collection === 'roleAssignments' && nul(data.personId) === h.me) return true;
  // A record waiting to be transferred here can be read by the receiving congregation, so its Service Overseer can accept it (and only while the request is pending).
  if (!sub && collection === 'interestedPeople' && !h.readableCongregation(nul(data.congregationId)) && nul(data.pendingForwardRequestId)) {
    const f = live(await get('forwardRequests', data.pendingForwardRequestId));
    if (f && f.status === 'PENDING' && nul(f.interestedPersonId) === id && nul(f.toCongregationId) === nul(actor.congregationId)) return true;
  }
  if (!sub && CONGREGATION_SCOPED_READS.has(collection)) return h.readableCongregation(nul(data.congregationId));
  return true;
}

async function baseRead(h, actor, grant, collection, id, data, get) { // match /{document=**} { allow read, write: if isSuperAdmin }
  const sub = subPath(collection);
  if (sub) {
    if (sub.parent === 'groupChats' && sub.name === 'messages') {
      const chat = live(await get('groupChats', sub.parentId));
      return chatReadAsync(h, chat);
    }
    return true; // visits and every other subcollection: signed-in
  }
  switch (collection) {
    case 'people': return true;
    case 'userAccessGrants': return id === h.me || h.hasManageUsers();
    case 'congregations': return h.restrictedAllows('VIEW_CONGREGATIONS', id);
    case 'groups': return h.restrictedAllows('VIEW_GROUPS', nul(data.congregationId));
    // the person who deleted it, the owner of a deleted Ministry record, the congregation-wide roles, and the officers of the owner's FS Group
    case 'deletedRecords': return nul(data.deletedByPersonId) === h.me || nul(data.ownerPersonId) === h.me || h.canManageTrashFor(nul(data.congregationId)) || (await slotOfOwnGroup(h, nul(data.groupId), nul(data.congregationId)));
    case 'roleAssignments':
      // A grant-based account (Circuit Overseer) always reads its OWN role assignment: mirrors docs/legacy-firebase/firestore.rules.
      return !grant.has || h.restrictedAllows('VIEW_ELDERS', nul(data.congregationId)) || h.restrictedAllows('VIEW_PUBLISHERS', nul(data.congregationId)) || nul(data.personId) === h.me;
    case 'monthlyReports':
      // A Circuit Overseer reads the ACTUAL records, but only of a service month the congregation has submitted.
      if (grant.has && grant.circuitCode != null) return h.isCircuitOverseerFor(nul(data.congregationId)) && (await coMonthVisible(get, data.congregationId, data.periodMonth));
      return ['VIEW_PUBLISHER_REPORTS', 'VIEW_GROUP_REPORTS', 'VIEW_CONGREGATION_REPORTS'].some((p) => h.restrictedAllows(p, nul(data.congregationId)));
    case 'coFieldServiceReportEvents':
      return h.isCircuitOverseerFor(nul(data.congregationId)) || h.canSubmitFieldServiceFor(nul(data.congregationId));
    // The frozen copy of a sent month: the Circuit Overseer whose assignment covers that congregation (so a transfer moves it with the assignment),
    // and the congregation's own senders.
    case 'coReceivedReports':
      return h.isCircuitOverseerFor(nul(data.congregationId)) || h.canSubmitFieldServiceFor(nul(data.congregationId));
    // Which received reports a Circuit Overseer has opened: only that overseer sees their own marks.
    case 'coReportReads': case 'coAttendanceReads':
      return nul(data.coPersonId) === h.me;
    // Meeting attendance: its own congregation (any member), or the Circuit Overseer of that congregation.
    case 'meetingAttendance':
      return h.isCircuitOverseerFor(nul(data.congregationId)) || (!grant.has && inCongOf(actor, data.congregationId));
    case 'meetingAttendanceEvents':
      return h.isCircuitOverseerFor(nul(data.congregationId)) || h.canManageReportsAsCongregationRole(nul(data.congregationId));
    case 'meetingAttendanceSettings': case 'congregationMonthlyStatistics': case 'meetingAssignmentSettings': return true;
    // Comparative Reports: the congregation-wide roles of that congregation; the Circuit Overseer only once it was sent (never a draft).
    case 'congregationComparativeReports':
      return h.canManageReportsAsCongregationRole(nul(data.congregationId)) ||
        (h.isCircuitOverseerFor(nul(data.congregationId)) && ['SUBMITTED', 'RETURNED', 'RECEIVED'].includes(data.status));
    case 'comparativeReportHistory': case 'comparativeReportRemarks':
      return h.isCircuitOverseerFor(nul(data.congregationId)) || h.canManageReportsAsCongregationRole(nul(data.congregationId));
    case 'coFieldServiceMonthStatus': case 'coAttendanceMonthStatus': return true;
    // The Meeting Attendance workflow mirrors the Field Service Report one: the frozen copy of a sent month and its audit trail are read by
    // the Circuit Overseer of that congregation and by the congregation's own senders.
    case 'coAttendanceReports': case 'coAttendanceReportEvents':
      return h.isCircuitOverseerFor(nul(data.congregationId)) || h.canSubmitFieldServiceFor(nul(data.congregationId));
    case 'announcements': return announcementVisible(h, data);
    case 'announcementReads': {
      if (nul(data.personId) === h.me) return true;
      const a = live(await get('announcements', data.announcementId));
      return !!a && a.recipientScope != null && (nul(a.createdByPersonId) === h.me || h.isCircuitOverseerFor(nul(a.congregationId)));
    }
    case 'groupChats': return chatReadAsync(h, data);
    case 'presence': return h.inMyActiveCongregation(nul(data.congregationId));
    case 'dashboardModuleLayouts': return id === h.me;
    // Voice notes are private: only the person who recorded them reads them, whatever their role.
    case 'voiceNotes': return nul(data.publisherPersonId) === h.me;
    // A saved monthly snapshot of an FS Group: the group's own officers, and the congregation-wide roles of that congregation (Admin, Coordinator Elder, Service Overseer, Secretary).
    case 'fsGroupReportSnapshots':
      return (await slotOfOwnGroup(h, nul(data.groupId), nul(data.congregationId))) || (h.actor.known && !grant.has && h.canManageReportsAsCongregationRole(nul(data.congregationId)));
    case 'passwordResetRequests': return true;
    // A Circuit Overseer (grant) reads only the congregations on their grant; everyone else is unchanged.
    case 'territoryAssignments': case 'territoryAssignmentBarangays': case 'mapPins':
      return h.restrictedAllows('VIEW_CONGREGATIONS', nul(data.congregationId));
    case 'publisherTerritoryAssignments':
    case 'preachingTimeRecords': case 'interestedPeople': case 'creditHourCategories': case 'appSettings':
      return true;
    default:
      if (OWNER_ONLY.has(collection)) return data.publisherPersonId === h.me;
      return true; // SIGNED_IN_ONLY collections and the catch-all
  }
}

// ------------------------------------------------------------------------------------------------------------------
// WRITE

/**
 * `op` is 'set' or 'delete'; `existing` the stored row (tombstones included); `next` the new document for a set.
 * Returns { ok: true } or { ok: false, reason }.
 */
export async function authorizeRulesWrite(actor, grant, op, collection, id, next, existing, get) {
  const h = helpers(actor, grant, get);
  if (h.sa) return ok();
  const old = live(existing);
  const isCreate = op === 'set' && old == null;
  const isUpdate = op === 'set' && old != null;
  const isDelete = op === 'delete';
  const verdict = (allowed, reason = 'Not allowed') => (allowed ? ok() : deny(reason));

  const sub = subPath(collection);
  if (sub) return writeSubcollection(h, sub, { op, id, next, old, isCreate, isUpdate, isDelete, verdict });

  switch (collection) {
    case 'passwordResetRequests':
      return ok(); // create: anyone; update/delete: signed-in

    case 'people': {
      if (isCreate) return verdict((next.isSuperAdmin ?? false) === false, 'Cannot grant Super Admin');
      if (isDelete) return ok();
      if ((next.isSuperAdmin ?? false) !== (old.isSuperAdmin ?? false)) return deny('Cannot change Super Admin');
      if (id === h.me) {
        // A person who changes their OWN personal details must leave the five contact details filled in (what an Admin may leave blank at enrollment, the person completes). Anything else on their
        // own record (sign-in, role in use, location sharing, availability...) is not held up by an incomplete profile.
        const touched = OWN_DETAIL_FIELDS.some((k) => String(next[k] ?? '').trim() !== String(old[k] ?? '').trim());
        const missing = OWN_REQUIRED_DETAILS.some((k) => String(next[k] ?? '').trim() === '');
        return verdict(!touched || !missing, OWN_DETAILS_MESSAGE);
      }
      if (await h.canEditPersonProfile(id)) return ok();
      if (await h.canEditGroupMemberProfile(id)) {
        const keys = affectedKeys(next, old);
        if (keys.every((k) => GROUP_PROFILE_FIELDS.includes(k))) return ok();
        // the sign-in of a plain publisher of the own group: the username, and the "temporary credential" flag of a password reset (the password itself is never stored on the record)
        if (keys.every((k) => ['username', 'isTemporaryCredential', 'temporaryPassword'].includes(k)) && nul(next.temporaryPassword) == null && (await h.canManageGroupMemberAccount(id))) return ok();
        return deny('A group role edits the personal details and the sign-in of its own publishers only');
      }
      const onlyAccount = affectedKeys(next, old).every((k) => ['username', 'accountStatus'].includes(k));
      return verdict(onlyAccount && (await h.canManageCredentialsFor(id)), 'Not allowed to edit this person');
    }

    case 'userAccessGrants':
      return verdict(h.hasManageUsers(), 'Only the Super Admin or a MANAGE_USERS grant');

    case 'congregations':
      if (isCreate) return verdict(h.restrictedAllowsPermission('ADD_CONGREGATIONS'));
      if (isUpdate) return verdict(h.restrictedAllows('EDIT_CONGREGATIONS', id));
      return verdict(h.restrictedAllows('DELETE_CONGREGATIONS', id));

    case 'groups': return writeGroups(h, { next, old, isCreate, isUpdate, isDelete, verdict });

    // Circuit Overseer module: Circuit Codes and the congregation -> overseer links are Super-Admin writes only
    // (the Super Admin returned above). Everyone signed in may read them.

    case 'circuitCodes': case 'congregationCircuits':
      return deny('Only the Super Admin manages Circuit Codes and Circuit Overseer assignments');

    case 'territoryAssignments': case 'publisherTerritoryAssignments': case 'territoryAssignmentBarangays': {
      if (isCreate) return verdict(h.canManageTerritoryAssignmentsFor(nul(next.congregationId)));
      if (isDelete) return verdict(h.canManageTerritoryAssignmentsFor(nul(old?.congregationId)));
      const fixed = nul(next.congregationId) === nul(old.congregationId) &&
        (collection !== 'territoryAssignmentBarangays' || nul(next.barangayId) === nul(old.barangayId));
      return verdict(h.canManageTerritoryAssignmentsFor(nul(old.congregationId)) && fixed, 'Congregation and barangay cannot change');
    }

    case 'deletedRecords':
      if (isCreate) return verdict(nul(next.deletedByPersonId) === h.me, 'Deleted-by must be you');
      if (isUpdate) return deny('Deleted records are never edited');
      // restoring or removing for good: the same people who may read it (the same people who may delete the record itself)
      return verdict(nul(old?.deletedByPersonId) === h.me || nul(old?.ownerPersonId) === h.me || h.canManageTrashFor(nul(old?.congregationId)) || (await slotOfOwnGroup(h, nul(old?.groupId), nul(old?.congregationId))));

    case 'mapPins':
      if (isCreate) return verdict(nul(next.createdByPersonId) === h.me && h.inMyActiveCongregation(nul(next.congregationId)), 'Pins are created as yourself in your congregation');
      return verdict(nul(old?.createdByPersonId) === h.me || h.canManageTerritoryAssignmentsFor(nul(old?.congregationId)));

    case 'roleAssignments': return writeRoleAssignments(h, { next, old, isCreate, isUpdate, isDelete, verdict });

    case 'monthlyReports': return writeMonthlyReports(h, { id, op, next, old, verdict });

    case 'coFieldServiceMonthStatus': case 'coAttendanceMonthStatus': return writeMonthStatus(h, { id, next, old, isCreate, isUpdate, verdict });

    case 'meetingAttendance': return writeAttendance(h, { id, next, old, isCreate, isUpdate, isDelete, verdict });

    case 'meetingAttendanceSettings':
      return verdict(
        !isDelete && id === next.congregationId && h.canManageReportsAsCongregationRole(nul(next.congregationId)) &&
          ['ROUNDED', 'EXACT'].includes(next.roundingMode) && nul(next.updatedBy) === h.me,
        'Only the congregation-wide roles of that congregation set the attendance rounding',
      );

    // The language the three Midweek Meeting section headings are shown in (English, Tagalog, Iloko): one document per congregation, set by its Admin or the Super Admin only.
    case 'meetingAssignmentSettings':
      return verdict(
        !isDelete && h.canSetMeetingLanguageFor(nul(next.congregationId)) && ['EN', 'TL', 'ILO'].includes(next.sectionLanguage) && nul(next.updatedBy) === h.me &&
          // one document per congregation and module: the Congregation's is named by the congregation, the Sign Language Group's adds _SIGN_LANGUAGE
          [undefined, null, 'CONGREGATION', 'SIGN_LANGUAGE'].includes(next.meetingModule) &&
          id === (next.meetingModule === 'SIGN_LANGUAGE' ? `${next.congregationId}_SIGN_LANGUAGE` : next.congregationId),
        'Only the Admin of the congregation or the Super Admin sets the language of the Midweek Meeting headings',
      );

    case 'meetingAttendanceEvents':
      return verdict(isCreate && nul(next.userId) === h.me && h.canManageReportsAsCongregationRole(nul(next.congregationId)), 'Attendance history is append-only');

    case 'congregationMonthlyStatistics': return writeStatistics(h, { id, next, old, isCreate, isUpdate, verdict });

    case 'congregationComparativeReports': return writeComparativeReport(h, { id, next, old, isCreate, isUpdate, isDelete, verdict });

    case 'comparativeReportHistory':
      return verdict(
        isCreate && nul(next.userId) === h.me && (h.canManageReportsAsCongregationRole(nul(next.congregationId)) || h.isCircuitOverseerFor(nul(next.congregationId))),
        'Comparative Report history is append-only',
      );

    case 'comparativeReportRemarks': {
      if (!isCreate || nul(next.authorUserId) !== h.me || !h.isCircuitOverseerFor(nul(next.congregationId)) || !next.remark) return deny('Only the Circuit Overseer adds remarks, and only once');
      const report = live(await h.get('congregationComparativeReports', next.comparativeReportId ?? '-'));
      return verdict(!!report && ['SUBMITTED', 'RETURNED'].includes(report.status), 'Remarks go on a submitted or returned report');
    }

    case 'coReceivedReports': return await writeReceivedReport(h, { id, next, old, isCreate, isDelete, verdict });
    case 'coAttendanceReports': return await writeAttendanceSnapshot(h, { id, next, old, isCreate, isDelete, verdict });
    case 'publisherCategoryHistory': return writeCategoryHistory(h, { next, isCreate, verdict });

    case 'announcements': return await writeAnnouncement(h, { next, old, isCreate, isDelete, verdict });
    case 'announcementReads': {
      if (isDelete) return deny('Read marks are not deleted');
      if (nul(next.personId) !== h.me || id !== `${h.me}_${next.announcementId}`) return deny('You mark only your own reads');
      const a = live(await get('announcements', next.announcementId));
      return verdict(!!a && a.recipientScope != null && announcementVisible(h, a), 'You can only mark an announcement addressed to you');
    }

    case 'coReportReads': case 'coAttendanceReads':
      return verdict(
        !isDelete && nul(next.coPersonId) === h.me && id === `${h.me}_${next.receivedReportId}` && h.isCircuitOverseerFor(nul(next.congregationId)),
        'A Circuit Overseer marks only their own reads, for a congregation they hold',
      );

    case 'coFieldServiceReportEvents': case 'coAttendanceReportEvents':
      return verdict(isCreate && nul(next.userId) === h.me && (h.canSubmitFieldServiceFor(nul(next.congregationId)) || h.isCircuitOverseerFor(nul(next.congregationId))), 'History is append-only');

    case 'preachingTimeRecords':
      if (isDelete) return deny('Only the Super Admin deletes preaching time records');
      // A month submitted to the Circuit Overseer (Submitted / Received) is locked: no hours or minutes are added, edited or moved.
      for (const rec of [old, next]) {
        if (rec && (await fsDayLocked(get, rec.congregationId, rec.date))) return deny(MONTH_LOCKED);
      }
      return ok();

    case 'groupChats':
      // A congregation-wide manager (Admin / Coordinator Elder / Service Overseer / Secretary) adds people of THAT congregation only; a group's slot holder, people of THAT FS Group only.
      if (isCreate) {
        return verdict(
          (h.canManageGroupChatsFor(next.congregationId) && (await chatMembersInCongregation(h, next.congregationId, next.participantIds ?? []))) || (await slotMayCreateChat(h, id, next)),
          'Not allowed to create this chat, or a member is outside the allowed congregation / FS Group',
        );
      }
      if (isUpdate) {
        const participantEdit = chatParticipant(h, old) && next.congregationId === old.congregationId && same(next.participantIds, old.participantIds);
        // The Overseer / Servant / Assistant of an FS Group manage that group's chat: its members and name, never which group or congregation it belongs to.
        const added = (next.participantIds ?? []).filter((x) => !(old.participantIds ?? []).includes(x));
        const slotEdit = (await slotManagesChat(h, old)) && nul(next.fsGroupId) === nul(old.fsGroupId) && nul(next.congregationId) === nul(old.congregationId) &&
          (await chatMembersInCongregation(h, old.congregationId, added)) && (await chatMembersInFsGroup(h, old.fsGroupId, old.congregationId, added));
        const wideEdit = h.canManageGroupChatsFor(old.congregationId) && nul(next.congregationId) === nul(old.congregationId) && (await chatMembersInCongregation(h, old.congregationId, added));
        return verdict(wideEdit || participantEdit || slotEdit, 'Not allowed to change this chat, or a member is outside the allowed congregation / FS Group');
      }
      // The Overseer / Servant / Assistant of an FS Group may also delete the chats of that group (slotManagesChat checks the live group and their slot).
      return verdict(h.canManageGroupChatsFor(old?.congregationId) || (await slotManagesChat(h, old)));

    case 'interestedPeople':
      // "Allow Capture Image" off: no new or changed supporting image (existing ones stay as they are).
      if (!isDelete && !same(next.supportingImages ?? [], old?.supportingImages ?? []) && !(await captureImageAllowed(get))) {
        return deny('Image capture is turned off by the Super Admin');
      }
      if (isCreate) {
        if (!(await h.inMyActiveCongregationByNameOrId(nul(next.congregationId)))) return deny('Other congregation');
        if (nul(next.pipelineStage) === UNASSIGNED_HH) {
          if (!(await mayEncodeUnassigned(h, nul(next.congregationId)))) return deny('Only the Overseer, Servant or Assistant of an FS Group encodes an Unassigned House Holder');
          if (nul(next.publisherPersonId)) return deny('An Unassigned House Holder is saved without a publisher; assign it afterwards in Publisher Assignment');
        }
        return ok();
      }
      if (isUpdate) {
        if (!((await h.inMyActiveCongregationByNameOrId(nul(old.congregationId))) || h.canManagePublisherReportsFor(nul(next.congregationId)))) return deny('Other congregation');
        const unassigned = await guardUnassignedHouseholder(h, old, next);
        if (unassigned) return unassigned;
        return await guardRecordReassignment(h, old, next);
      }
      return verdict(await h.inMyActiveCongregationByNameOrId(nul(old?.congregationId)), 'Other congregation');

    case 'presence':
      return verdict(id === h.me && (isDelete || nul(next.congregationId) === nul(actor.congregationId)), 'Presence is your own');

    case 'dashboardModuleLayouts':
      return verdict(id === h.me, 'Your own layout only');

    case 'voiceNotes':
      if (isDelete) return verdict(nul(old?.publisherPersonId) === h.me, 'Only your own voice notes');
      return verdict(nul(next.publisherPersonId) === h.me && (isCreate || nul(old?.publisherPersonId) === h.me), 'Only your own voice notes');

    // A saved Field Service Record is deleted only by an officer of its own FS Group (the person who saves and updates it); nobody else, and no other month or group is touched.
    case 'fsGroupReportSnapshots':
      if (isDelete) return verdict(!!old && !!(await slotOfOwnGroup(h, nul(old.groupId), nul(old.congregationId))), 'Only the officers of an FS Group delete its saved Field Service Records');
      return await writeReportSnapshot(h, { id, next, old, isCreate, verdict });

    case 'creditHourCategories':
      if (isCreate) return verdict(h.canManageCreditHourCategories() || /^default_[a-z_]+$/.test(id), 'Only admins manage categories');
      return verdict(h.canManageCreditHourCategories(), 'Only admins manage categories');

    case 'appSettings':
      // Only the Super Admin (who returns early above) may change "Allow Capture Image"; everyone else leaves it as it is.
      if (!isDelete && (next.allowCaptureImage ?? false) !== (old?.allowCaptureImage ?? false)) return deny('Only the Super Admin changes Allow Capture Image');
      // The Session Timeout is one setting for every phone: only the Super Admin changes it (a missing value is the default: on, 5 minutes).
      if (!isDelete && ((next.sessionTimeoutEnabled ?? true) !== (old?.sessionTimeoutEnabled ?? true) || (next.sessionTimeoutMinutes ?? 5) !== (old?.sessionTimeoutMinutes ?? 5))) {
        return deny('Only the Super Admin changes the Session Timeout');
      }
      return verdict(actor.known && ROLES_APP_SETTINGS.includes(actor.adminRole), 'Only Super Admin, Admins and Elders change settings');

    default:
      if (OWNER_ONLY.has(collection)) {
        if (collection === 'creditHourRecords' || collection === 'manualMinistryCounts' || collection === 'plannerDays' || collection === 'preachingActivities') {
          for (const rec of [old, isDelete ? null : next]) {
            if (rec && (await fsDayLocked(get, actor.congregationId, rec.dayStart))) return deny(MONTH_LOCKED);
          }
        }
        // A Favorite is a private bookmark: one per person and record (the id says which), and it carries no access of its own.
        if (collection === 'favorites' && !isDelete && id !== `${h.me}_${next.recordId}`) return deny('A Favorite is one per person and record');
        if (isCreate) return verdict(next.publisherPersonId === h.me, 'Records are created as yourself');
        return verdict(old?.publisherPersonId === h.me, 'Not your record');
      }
      // SIGNED_IN_ONLY collections and the catch-all: any known signed-in user.
      return ok();
  }
}

/**
 * Announcements written by a Circuit Overseer carry `recipientScope` (CONGREGATION or SELECTED_ELDERS); the original admin announcements do not and keep
 * their old behaviour. A targeted-style announcement is visible to its sender, to the Circuit Overseer of its congregation and to the Super-Admin always,
 * and to everyone else only once PUBLISHED: the whole congregation, or just the elders named in recipientIds. Drafts and archived ones are never shown to recipients.
 */
function announcementVisible(h, data) {
  if (data?.recipientScope == null) return true;
  if (nul(data.createdByPersonId) === h.me) return true;
  if (h.isCircuitOverseerFor(nul(data.congregationId))) return true;
  if (data.status !== 'PUBLISHED') return false;
  if (data.recipientScope === 'SELECTED_ELDERS') return Array.isArray(data.recipientIds) && data.recipientIds.includes(h.me);
  return h.actor.known && !h.grant.has && h.actor.congregationId != null && h.actor.congregationId === nul(data.congregationId);
}

const ANNOUNCEMENT_STATUSES = ['DRAFT', 'PUBLISHED', 'ARCHIVED'];

async function writeAnnouncement(h, { next, old, isCreate, isDelete, verdict }) {
  const styled = (d) => d != null && d.recipientScope != null;
  if (isDelete) {
    if (!styled(old)) return ok();
    return verdict(nul(old.createdByPersonId) === h.me || h.isCircuitOverseerFor(nul(old.congregationId)), 'Only the sender or the Circuit Overseer of this congregation can delete it');
  }
  if (!styled(next)) return styled(old) ? deny('A targeted announcement cannot be turned into a general one') : ok();
  const cong = nul(next.congregationId);
  if (cong == null || !h.isCircuitOverseerFor(cong)) return deny('Only the Circuit Overseer of this congregation can publish announcements to it');
  if (isCreate) {
    if (nul(next.createdByPersonId) !== h.me) return deny('An announcement is created as yourself');
  } else {
    if (!styled(old)) return deny('An existing general announcement cannot be converted');
    for (const k of ['congregationId', 'createdByPersonId', 'createdAt']) if (!same(next[k], old[k])) return deny(k + ' cannot be changed');
    if (old.status === 'PUBLISHED' && next.status === 'DRAFT') return deny('A published announcement is archived, not turned back into a draft');
  }
  const title = String(next.title ?? '').trim();
  const details = String(next.details ?? '').trim();
  if (!title || title.length > 200) return deny('A title of up to 200 characters is required');
  // A draft may still be incomplete (no details yet, no elder chosen yet); anything published must be complete.
  const draft = next.status === 'DRAFT';
  if (details.length > 20000 || (!draft && !details)) return deny('Details of up to 20,000 characters are required');
  if (!ANNOUNCEMENT_STATUSES.includes(next.status)) return deny('Unknown status');
  const ids = next.recipientIds ?? [];
  if (!Array.isArray(ids) || ids.some((x) => typeof x !== 'string')) return deny('Bad recipient list');
  if (next.recipientScope === 'CONGREGATION') {
    if (ids.length > 0) return deny('An announcement to the whole congregation has no named recipients');
  } else if (next.recipientScope === 'SELECTED_ELDERS') {
    if ((ids.length === 0 && next.status !== 'DRAFT') || ids.length > 200 || new Set(ids).size !== ids.length) return deny('Choose at least one elder');
    for (const personId of ids) {
      const p = live(await h.get('people', personId));
      // Every recipient must be an elder of THIS congregation (checked here, not only in the app).
      if (!p || nul(p.activeCongregationId) !== cong || !ELDER_ROLES.includes(nul(p.activeAdminRole))) return deny('Every recipient must be an elder of the selected congregation');
    }
  } else return deny('Unknown recipient scope');
  const files = next.attachments ?? [];
  if (!Array.isArray(files) || files.length > 20 || files.some((f) => !f || typeof f.id !== 'string' || f.id.length > 100 || typeof f.name !== 'string' || f.name.length > 200)) return deny('Bad attachment list');
  return ok();
}

/** The Super Admin's "Allow Capture Image" switch (appSettings/global); off when it was never set. */
async function captureImageAllowed(get) {
  return live(await get('appSettings', 'global'))?.allowCaptureImage === true;
}

function writeGroups(h, { next, old, isCreate, isUpdate, isDelete, verdict }) {
  const g = h.grant;
  if (isCreate) {
    return verdict((!g.has && h.canManageRoleAssignmentsFor(nul(next.congregationId))) || (g.has && h.restrictedAllows('MANAGE_GROUPS', nul(next.congregationId))));
  }
  if (isDelete) {
    return verdict((!g.has && h.canManageRoleAssignmentsFor(nul(old?.congregationId))) || (g.has && h.restrictedAllows('MANAGE_GROUPS', nul(old?.congregationId))));
  }
  const noGrantUpdate = !g.has && nul(next.congregationId) === nul(old.congregationId) && (
    h.canManageRoleAssignmentsFor(nul(old.congregationId)) ||
    ([old.overseerPersonId ?? '', old.servantPersonId ?? '', old.assistantPersonId ?? ''].includes(h.me) && (next.status ?? 'ACTIVE') === (old.status ?? 'ACTIVE'))
  );
  return verdict(noGrantUpdate || (g.has && h.restrictedAllows('MANAGE_GROUPS', nul(old.congregationId))));
}

async function writeRoleAssignments(h, { next, old, isCreate, isUpdate, isDelete, verdict }) {
  const g = h.grant;
  const sa = h.sa;
  const restrictedManage = (cong) => g.has && (h.restrictedAllows('MANAGE_ELDERS', cong) || h.restrictedAllows('MANAGE_PUBLISHERS', cong));
  if (isCreate) {
    const cong = nul(next.congregationId);
    return verdict(
      (!g.has && h.canManageRoleAssignmentsFor(cong) && (sa || !isPrivilegedRoleType(next.roleType ?? ''))) || restrictedManage(cong),
      'Not allowed to assign that role',
    );
  }
  if (isDelete) {
    const cong = nul(old?.congregationId);
    return verdict(
      (!g.has && h.canManageRoleAssignmentsFor(cong) && (sa || !isPrivilegedRoleType(old?.roleType ?? ''))) || restrictedManage(cong),
      'Not allowed to remove that role',
    );
  }
  const cong = nul(old.congregationId);
  const manage = (!g.has && h.canManageRoleAssignmentsFor(cong) &&
    (sa || (!isPrivilegedRoleType(old.roleType ?? '') && !isPrivilegedRoleType(next.roleType ?? '')))) || restrictedManage(cong);
  if (manage) return ok();
  // A Group Overseer/Servant/Assistant moving members into or out of a group whose slot they hold: group link fields only.
  const groupFieldsOnly = affectedKeys(next, old).every((k) => ['groupId', 'regularElderRole', 'lastEditedByPersonId', 'lastEditedAt'].includes(k));
  const slot = (await h.isSlotHolderOfGroup(nul(old.groupId))) || (await h.isSlotHolderOfGroup(nul(next.groupId)));
  return verdict(!g.has && groupFieldsOnly && slot, 'Not allowed to edit this role assignment');
}

const MONTH_LOCKED = 'This Field Service Month has been received by the Circuit Overseer and is locked';
const MS_8H = 8 * 3600 * 1000;

/** First instant of the (UTC+8) service month containing [ms] — how periodMonth is stored. */
function monthStartOf(ms) {
  const d = new Date(Number(ms) + MS_8H);
  return Date.UTC(d.getUTCFullYear(), d.getUTCMonth(), 1) - MS_8H;
}

const statusDoc = async (get, congregationId, periodMonth) =>
  congregationId == null || periodMonth == null ? null : live(await get('coFieldServiceMonthStatus', `${congregationId}_${Math.trunc(Number(periodMonth))}`));

/**
 * Received: the month's records are frozen for everyone but the Super Admin (while a snapshot is only Sent / awaiting receipt the live
 * records stay editable). A Cancelled month that was Received keeps its lock - cancelling never silently unlocks it; only the Circuit
 * Overseer returning it for editing does.
 */
async function fsMonthLocked(get, congregationId, periodMonth) {
  const s = await statusDoc(get, congregationId, periodMonth);
  return s?.status === 'RECEIVED' || (s?.status === 'CANCELLED' && s?.cancelledFromStatus === 'RECEIVED');
}
const fsDayLocked = (get, congregationId, dayMillis) => (dayMillis == null ? false : fsMonthLocked(get, congregationId, monthStartOf(dayMillis)));

/** The Circuit Overseer sees a month only once it was submitted. */
async function coMonthVisible(get, congregationId, periodMonth) {
  return ['SUBMITTED', 'RECEIVED', 'RETURNED', 'CANCELLED'].includes((await statusDoc(get, congregationId, periodMonth))?.status);
}

const inCongOf = (actor, cong) => actor.congregationId != null && actor.congregationId === cong;

const attCount = (v) => Number.isInteger(v) && v >= 0 && v <= 999999;

/**
 * Meeting attendance record: whole-number counts for the parts of its meeting type only, the real mean, and the official figure that
 * mean rounded half-up (ROUNDED) or kept (EXACT). Mirrors attValid in docs/legacy-firebase/firestore.rules.
 */
function attendanceValid(d) {
  const mid = d.meetingType === 'MIDWEEK';
  const wk = d.meetingType === 'WEEKEND';
  const midParts = [d.treasuresAttendance, d.applyYourselfAttendance, d.livingAsChristiansAttendance];
  const wkParts = [d.publicMeetingAttendance, d.watchtowerStudyAttendance];
  const shapeOk = (mid && midParts.every(attCount) && wkParts.every((v) => v == null)) || (wk && wkParts.every(attCount) && midParts.every((v) => v == null));
  if (!shapeOk || !['ROUNDED', 'EXACT'].includes(d.roundingMode)) return false;
  const parts = mid ? midParts : wkParts;
  const mean = parts.reduce((a, b) => a + b, 0) / parts.length;
  if (Math.abs(Number(d.calculatedAverage) - mean) >= 0.0001) return false;
  return d.roundingMode === 'ROUNDED' ? Math.abs(Number(d.officialAttendance) - Math.floor(mean + 0.5)) < 0.0001 : Math.abs(Number(d.officialAttendance) - mean) <= 0.0051;
}

/**
 * Received: the month's attendance is frozen for everyone but the Super Admin (while a snapshot is only Sent / awaiting receipt the live records
 * stay editable). A Cancelled month that was Received keeps its lock; only the Circuit Overseer returning it for editing unlocks it.
 */
async function monthFrozen(get, congregationId, serviceMonth) {
  const s = live(await get('coAttendanceMonthStatus', `${congregationId}_${Math.trunc(Number(serviceMonth))}`));
  return s?.status === 'RECEIVED' || (s?.status === 'CANCELLED' && s?.cancelledFromStatus === 'RECEIVED');
}

async function writeAttendance(h, { id, next, old, isCreate, isUpdate, isDelete, verdict }) {
  if (isDelete) return deny('Attendance records are never hard-deleted (set deleted = true)');
  const cong = nul(next.congregationId);
  if (!h.canManageReportsAsCongregationRole(cong)) return deny('Only the congregation-wide roles of that congregation manage attendance');
  if (id !== `${next.congregationId}_${next.meetingType}_${Math.trunc(Number(next.meetingDate))}`) return deny('The id must be congregation + meeting type + date');
  if (Number(next.serviceMonth) !== monthStartOf(next.meetingDate)) return deny('The service month must match the meeting date');
  if (nul(next.updatedBy) !== h.me) return deny('Records are written as yourself');
  if (!attendanceValid(next)) return deny('The attendance counts or their calculation are not valid');
  if (isUpdate && (old.congregationId !== next.congregationId || old.meetingType !== next.meetingType || Number(old.meetingDate) !== Number(next.meetingDate))) return deny('Congregation, meeting type and date cannot change');
  if (await monthFrozen(h.get, next.congregationId, next.serviceMonth)) return deny('This month\'s attendance was received by the Circuit Overseer and is locked');
  return ok();
}

/** Historical monthly statistics: written with the report's submission and tied to its status; frozen once received. */
const CMP_EDIT_KEYS = ['reportSnapshot', 'sourceSnapshotIds', 'attendanceRoundingMode', 'updatedAt'];
const CMP_SEND_KEYS = ['status', 'version', 'reportSnapshot', 'sourceSnapshotIds', 'attendanceRoundingMode', 'submittedBy', 'submittedByName', 'submittedByRole', 'submittedAt', 'updatedAt'];
const CMP_CO_KEYS = ['status', 'receivedBy', 'receivedByName', 'receivedAt', 'returnedBy', 'returnedByName', 'returnedAt', 'returnReason', 'currentCoRemarks', 'updatedAt'];

/** A congregation's formal Comparative Report (see docs/legacy-firebase/firestore.rules congregationComparativeReports): DRAFT -> SUBMITTED -> RECEIVED, or SUBMITTED -> RETURNED -> SUBMITTED. */
function writeComparativeReport(h, { id, next, old, isCreate, isUpdate, isDelete, verdict }) {
  const periodsValid = (d) => Number(d.periodAStart) <= Number(d.periodAEnd) && Number(d.periodBStart) <= Number(d.periodBEnd) &&
    Number(d.periodAEnd) <= Date.now() && Number(d.periodBEnd) <= Date.now() &&
    !(Number(d.periodAStart) <= Number(d.periodBEnd) && Number(d.periodBStart) <= Number(d.periodAEnd));
  if (isDelete) return verdict(h.canManageReportsAsCongregationRole(nul(old.congregationId)) && old.status === 'DRAFT', 'Only a draft Comparative Report can be deleted');
  if (isCreate) {
    const wanted = `${next.congregationId}_${Math.trunc(Number(next.periodAStart))}_${Math.trunc(Number(next.periodAEnd))}_${Math.trunc(Number(next.periodBStart))}_${Math.trunc(Number(next.periodBEnd))}`;
    return verdict(
      h.canManageReportsAsCongregationRole(nul(next.congregationId)) && id === wanted && periodsValid(next) && nul(next.createdBy) === h.me &&
        !!next.reportSnapshot && Number(next.version ?? 0) === 1 &&
        (next.status === 'DRAFT' || (next.status === 'SUBMITTED' && nul(next.submittedBy) === h.me)),
      'Only the congregation-wide roles create a Comparative Report, with valid past periods',
    );
  }
  if (!isUpdate) return deny('That change to a Comparative Report is not allowed');
  if (next.congregationId !== old.congregationId || next.periodAStart !== old.periodAStart || next.periodAEnd !== old.periodAEnd ||
    next.periodBStart !== old.periodBStart || next.periodBEnd !== old.periodBEnd || next.createdBy !== old.createdBy) return deny('The congregation, periods and creator cannot change');
  const changed = affectedKeys(next, old);
  const cong = nul(old.congregationId);
  if (h.canManageReportsAsCongregationRole(cong) && ['DRAFT', 'RETURNED'].includes(old.status)) {
    if (next.status === old.status && Number(next.version) === Number(old.version) && !!next.reportSnapshot && changed.every((k) => CMP_EDIT_KEYS.includes(k))) return ok();
    if (next.status === 'SUBMITTED' && Number(next.version) === Number(old.version) + (old.status === 'RETURNED' ? 1 : 0) && nul(next.submittedBy) === h.me &&
      !!next.reportSnapshot && changed.every((k) => CMP_SEND_KEYS.includes(k))) return ok();
  }
  if (h.isCircuitOverseerFor(cong) && Number(next.version) === Number(old.version)) {
    if (old.status === 'SUBMITTED' && ['RECEIVED', 'RETURNED'].includes(next.status) && (next.status === 'RECEIVED' || !!next.returnReason) && changed.every((k) => CMP_CO_KEYS.includes(k))) return ok();
    if (['SUBMITTED', 'RETURNED'].includes(old.status) && next.status === old.status && changed.every((k) => ['currentCoRemarks', 'updatedAt'].includes(k))) return ok();
  }
  return deny('That change to the Comparative Report is not allowed');
}

const MAX_RECEIVED_ROWS = 800;

const PUBLISHER_CATEGORIES = [
  'REGULAR_PIONEER', 'SPECIAL_PIONEER', 'AUXILIARY_PIONEER', 'REGULAR_PUBLISHER', 'UNBAPTIZED_PUBLISHER',
  'IRREGULAR_PUBLISHER', 'INACTIVE_PUBLISHER', 'REPROOF_PUBLISHER', 'REMOVED_PUBLISHER',
];

/**
 * A publisher's service-category history is append-only: entries are added by whoever manages that congregation's publishers,
 * recorded as themselves, and never edited or deleted. An Admin-confirmed entry covers exactly one month.
 */
function writeCategoryHistory(h, { next, isCreate, verdict }) {
  if (!isCreate) return deny('Category history is never edited or deleted');
  if (typeof next.publisherPersonId !== 'string' || next.publisherPersonId === '') return deny('The publisher is missing');
  if (!PUBLISHER_CATEGORIES.includes(next.category)) return deny('Unknown service category');
  if (!Number.isFinite(Number(next.effectiveFrom))) return deny('The effective month is missing');
  if (next.effectiveThrough != null && Number(next.effectiveThrough) !== Number(next.effectiveFrom)) return deny('A confirmation covers exactly one month');
  return verdict(h.canManagePublisherReportsFor(nul(next.congregationId)) && nul(next.recordedByPersonId) === h.me, 'Only whoever manages the congregation records its category history, as themselves');
}

/** The frozen copy of a month's report, written once with the send: one document per congregation + month + send number. */
/**
 * A congregation may delete the snapshots of a month the Circuit Overseer has NOT received. The month's status must already be back to
 * Draft (NOT_SUBMITTED) - the sender's own moves from SUBMITTED / RETURNED / cancelled-while-unlocked get it there, and a Received month
 * (or one cancelled from Received) can never reach Draft - so a received snapshot is never deletable. Only the sender's roles may do it.
 */
async function deleteSnapshotAllowed(h, statusCollection, old, verdict) {
  const cong = nul(old?.congregationId);
  const month = Math.trunc(Number(old?.periodMonth));
  const status = live(await h.get(statusCollection, `${cong}_${month}`));
  return verdict(
    !!status && status.status === 'NOT_SUBMITTED' && Number(old.version) <= Number(status.version) && h.canSubmitFieldServiceFor(cong),
    'A sent snapshot is deleted only by its congregation, and only while the Circuit Overseer has not received it',
  );
}

async function writeReceivedReport(h, { id, next, old, isCreate, isDelete, verdict }) {
  if (isDelete) return deleteSnapshotAllowed(h, 'coFieldServiceMonthStatus', old, verdict);
  if (!isCreate) return deny('A received report is never edited or deleted');
  const cong = nul(next.congregationId);
  const month = Math.trunc(Number(next.periodMonth));
  const version = Math.trunc(Number(next.version));
  if (id !== `${cong}_${month}_${version}`) return deny('The id must be congregation + month + send number');
  if (!Array.isArray(next.rows) || next.rows.length > MAX_RECEIVED_ROWS) return deny('The report rows are missing or too many');
  const status = live(await h.get('coFieldServiceMonthStatus', `${cong}_${month}`));
  if (!status || status.status !== 'SUBMITTED' || Number(status.version) !== version) return deny('A received report follows the send that created it');
  return verdict(h.canSubmitFieldServiceFor(cong) && nul(next.submittedByPersonId) === h.me, 'Only the congregation sending the report saves its copy');
}

/** The frozen copy of a sent Meeting Attendance month, written once with the send (the twin of writeReceivedReport). */
async function writeAttendanceSnapshot(h, { id, next, old, isCreate, isDelete, verdict }) {
  if (isDelete) return deleteSnapshotAllowed(h, 'coAttendanceMonthStatus', old, verdict);
  if (!isCreate) return deny('A received attendance snapshot is never edited or deleted');
  const cong = nul(next.congregationId);
  const month = Math.trunc(Number(next.periodMonth));
  const version = Math.trunc(Number(next.version));
  if (id !== `${cong}_${month}_${version}`) return deny('The id must be congregation + month + send number');
  if (!Array.isArray(next.rows) || next.rows.length > 400) return deny('The attendance rows are missing or too many');
  const status = live(await h.get('coAttendanceMonthStatus', `${cong}_${month}`));
  if (!status || status.status !== 'SUBMITTED' || Number(status.version) !== version) return deny('A received attendance snapshot follows the send that created it');
  return verdict(h.canSubmitFieldServiceFor(cong) && nul(next.submittedByPersonId) === h.me, 'Only the congregation sending the attendance saves its copy');
}

async function writeStatistics(h, { id, next, old, isCreate, isUpdate, verdict }) {
  if (!isCreate && !isUpdate) return deny('Statistics snapshots are never deleted');
  const cong = nul(next.congregationId);
  if (id !== `${cong}_${Math.trunc(Number(next.serviceMonth))}`) return deny('The id must be congregation + service month');
  const status = live(await h.get('coFieldServiceMonthStatus', id));
  if (!status || status.status !== next.snapshotStatus) return deny('The snapshot must follow the report\'s status');
  if (isCreate) return verdict(h.canSubmitFieldServiceFor(cong) && next.snapshotStatus === 'SUBMITTED', 'Only the congregation sending the report creates its statistics');
  if (old.congregationId !== next.congregationId || Number(old.serviceMonth) !== Number(next.serviceMonth)) return deny('Congregation and month cannot change');
  if (h.canSubmitFieldServiceFor(cong) && old.snapshotStatus !== 'RECEIVED' && ['SUBMITTED', 'NOT_SUBMITTED'].includes(next.snapshotStatus)) return ok();
  if (h.isCircuitOverseerFor(cong) && affectedKeys(next, old).every((k) => ['snapshotStatus', 'receivedDate', 'updatedAt'].includes(k))) return ok();
  return deny('That change to the statistics snapshot is not allowed');
}

const SEND_KEYS = ['status', 'version', 'submittedAt', 'submittedByPersonId', 'submittedByName', 'updatedAt'];
const UNDO_KEYS = ['status', 'coRemarks', 'coRemarksAt', 'coRemarksByName', 'undoneAt', 'undoneByPersonId', 'undoneByName', 'updatedAt'];
const CANCEL_KEYS = ['status', 'cancelledAt', 'cancelledByPersonId', 'cancelledByName', 'cancelReason', 'cancelledFromStatus', 'updatedAt'];
const CO_KEYS = ['status', 'receivedAt', 'receivedByPersonId', 'receivedByName', 'returnedAt', 'returnedByPersonId', 'returnedByName',
  'returnReason', 'coRemarks', 'coRemarksAt', 'coRemarksByName', 'updatedAt'];

/** The status of a congregation's service month (SUBMITTED -> RECEIVED, ... see docs/legacy-firebase/firestore.rules coFieldServiceMonthStatus). */
function writeMonthStatus(h, { id, next, old, isCreate, isUpdate, verdict }) {
  const notFuture = (m) => Number(m) <= Date.now();
  if (isCreate) {
    return verdict(
      id === `${next.congregationId}_${Math.trunc(Number(next.periodMonth))}` && notFuture(next.periodMonth) && next.status === 'SUBMITTED' &&
        nul(next.coRemarks) == null && h.canSubmitFieldServiceFor(nul(next.congregationId)),
      'Only an Admin, Coordinator Elder, Service Overseer or Secretary sends a month that has started',
    );
  }
  if (!isUpdate) return deny('Status documents are never deleted');
  if (next.congregationId !== old.congregationId || next.periodMonth !== old.periodMonth) return deny('Congregation and month cannot change');
  const changed = affectedKeys(next, old);
  const cong = nul(old.congregationId);
  if (h.canSubmitFieldServiceFor(cong)) {
    if (['NOT_SUBMITTED', 'RETURNED', 'CANCELLED', 'SUBMITTED'].includes(old.status) && next.status === 'SUBMITTED' && notFuture(old.periodMonth) &&
      Number(next.version) === Number(old.version) + 1 && changed.every((k) => SEND_KEYS.includes(k))) return ok();
    if (old.status === 'SUBMITTED' && next.status === 'NOT_SUBMITTED' && nul(next.coRemarks) == null && changed.every((k) => UNDO_KEYS.includes(k))) return ok();
    // Delete the submission: a returned month, or one cancelled while unlocked, goes back to Draft (a Received month never can).
    if ((old.status === 'RETURNED' || (old.status === 'CANCELLED' && old.cancelledFromStatus !== 'RECEIVED')) && next.status === 'NOT_SUBMITTED' && nul(next.coRemarks) == null && changed.every((k) => UNDO_KEYS.includes(k))) return ok();
  }
  if (h.isCircuitOverseerFor(cong)) {
    const reason = (v) => typeof v === 'string' && v.trim() !== '';
    const moves = (old.status === 'SUBMITTED' && next.status === 'RECEIVED') ||
      ((old.status === 'SUBMITTED' || old.status === 'RECEIVED') && next.status === 'RETURNED' && reason(next.returnReason)) ||
      (['SUBMITTED', 'RECEIVED', 'RETURNED', 'CANCELLED'].includes(old.status) && next.status === old.status);
    if (moves && changed.every((k) => CO_KEYS.includes(k))) return ok();
    // Cancel a submission: needs a reason and remembers what it was cancelled from (a Received month stays locked); the version never changes.
    if (['SUBMITTED', 'RECEIVED'].includes(old.status) && next.status === 'CANCELLED' && reason(next.cancelReason) &&
      next.cancelledFromStatus === old.status && Number(next.version) === Number(old.version) && changed.every((k) => CANCEL_KEYS.includes(k))) return ok();
    // A cancelled month the overseer wants corrected is returned for editing (which unlocks it).
    if (old.status === 'CANCELLED' && next.status === 'RETURNED' && reason(next.returnReason) && changed.every((k) => CO_KEYS.includes(k))) return ok();
    if (old.status === 'SUBMITTED' && next.status === 'NOT_SUBMITTED' && nul(next.coRemarks) == null && changed.every((k) => UNDO_KEYS.includes(k))) return ok();
  }
  return deny('That change to the report status is not allowed');
}

async function writeMonthlyReports(h, { id, op, next, old, verdict }) {
  if (h.grant.has) return deny('Restricted accounts have view-only access to reports');
  // One ACTIVE report per publisher and month. A report that was deleted (by the person in charge or the publisher's FS Group officer) no longer counts: the month is open again
  // and the publisher sends a new one. Only a second LIVE report for the same publisher and month is refused, whatever id it comes with.
  if (op === 'set' && !old && next && Number.isFinite(Number(next.periodMonth)) && typeof h.actor.list === 'function' && next.congregationId) {
    const key = monthKey(next.periodMonth);
    const rows = await h.actor.list('monthlyReports', next.congregationId);
    if (rows.some((r) => r.id !== id && !r.deleted && r.data?.publisherPersonId === next.publisherPersonId && Number.isFinite(Number(r.data?.periodMonth)) && monthKey(r.data.periodMonth) === key)) {
      return deny('A report for this publisher and month already exists');
    }
  }
  // A month submitted to the Circuit Overseer (Submitted / Received) is locked: nobody but the Super Admin changes its records.
  for (const rec of [old, op === 'delete' ? null : next]) {
    if (rec && await fsMonthLocked(h.get, rec.congregationId, rec.periodMonth)) return deny(MONTH_LOCKED);
  }
  const mine = old?.publisherPersonId === h.me;
  // Level 1 (publisher → congregation): the one thing a publisher may still write to a submitted report is the access request.
  const accessRequestOnly = !!old && op === 'set' && ['SUBMITTED', 'CORRECTED', 'POSTED'].includes(old.status) && next?.status === 'ACCESS_REQUESTED' &&
    affectedKeys(next, old).every((k) => ['status', 'accessRequestReason', 'accessRequestedAt', 'lastEditedAt'].includes(k));
  if (old && old.status === 'POSTED' && mine && !accessRequestOnly) return deny('A posted report can no longer be changed');
  if (old && op === 'set' && ['SUBMITTED', 'CORRECTED', 'ACCESS_REQUESTED'].includes(old.status) && mine &&
      !h.canManagePublisherReportsFor(old.congregationId) && !same(next, old) && !accessRequestOnly && !(await groupRoleMayWriteReport(h, next))) {
    return deny('A submitted report is locked: request edit access from the person in charge');
  }
  // An Overseer, Servant or Assistant of the publisher's FS Group decides an edit request: Access Requested -> Access Granted (approved) or back to Submitted (rejected), with remarks.
  // Only the decision itself is written - never the report's own figures - and never for oneself.
  if (op === 'set' && old && old.status === 'ACCESS_REQUESTED' && ['ACCESS_GRANTED', 'SUBMITTED'].includes(next?.status) && old.publisherPersonId !== h.me && (await officerMayDecideAccess(h, old, next))) return ok();
  const groupOk = async (rec) => groupRoleMayWriteReport(h, rec);
  if (op === 'delete') {
    // An Overseer, Servant or Assistant of an FS Group who is also a publisher of that group may delete their OWN report (even a submitted one) of a month that is still open.
    const ownAsOfficer = mine && (await officerIsPublisherOfOwnGroup(h, nul(old.congregationId)));
    return verdict(h.sa || h.canManageReportsAsCongregationRole(old?.congregationId) || (await groupOk(old)) || ownAsOfficer, 'Not allowed to delete this report');
  }
  const reported = nul(next.hoursRendered);
  const system = nul(next.systemCalculatedHours);
  const hoursOk = reported == null || system == null || reported === system || (next.hoursConfirmed === true && (next.hoursAdjustmentRemarks ?? '') !== '');
  const groupWrite = (await groupOk(next)) && (!old || old.publisherPersonId === next.publisherPersonId);
  // A publisher only ever writes the statuses Open / Submitted / Corrected (or keeps Access Granted / Reversed while correcting) —
  // never Access Granted, Reversed or Posted for themselves; the person in charge makes those moves.
  const publisherStatusOk = ['DRAFT', 'SUBMITTED', 'CORRECTED'].includes(next.status) ||
    (!!old && ['ACCESS_GRANTED', 'RETURNED'].includes(old.status) && next.status === old.status) || accessRequestOnly;
  // Sending the report (a move into Submitted / Corrected) by the Publisher themselves is only possible on the last two days of the reporting month, by the
  // SERVER's clock: the apps check it too, but a changed device date or a modified client can never get a report through early. The person in charge and
  // an FS Group role acting for a publisher are not held to it (they correct records on someone's behalf).
  const actingForSelf = next.publisherPersonId === h.me && !h.sa && !h.canManageReportsAsCongregationRole(next.congregationId) && !groupWrite;
  if (actingForSelf && ['SUBMITTED', 'CORRECTED'].includes(next.status) && old?.status !== next.status) {
    if (!Number.isFinite(Number(next.periodMonth))) return deny('The report does not say which month it is for');
    const w = reportWindow(next.periodMonth, Date.now());
    if (!w.open) return deny(windowMessage(w));
  }
  return verdict((next.publisherPersonId === h.me && hoursOk && publisherStatusOk) || h.canManageReportsAsCongregationRole(next.congregationId) || groupWrite, 'Not allowed to write this report');
}

/** Is the caller an Overseer, Servant or Assistant of an FS Group of [cong] who is also a publisher of that same group? */
async function officerIsPublisherOfOwnGroup(h, cong) {
  if (!h.actor.known || h.grant.has || typeof h.actor.list !== 'function' || !cong || !h.inMyActiveCongregation(cong)) return false;
  const gid = await slotGroupId(h, cong);
  return !!gid && (await publisherInGroup(h, gid, cong, h.me));
}

const ACCESS_DECISION_KEYS = ['status', 'accessGrantedByPersonId', 'accessGrantedAt', 'accessDecisionNote', 'accessDecidedByPersonId', 'accessDecidedAt', 'lastEditedByPersonId', 'lastEditedAt'];

/** May the caller, as an officer of the publisher's own FS Group, write this decision on the edit request of [old]? Read from the database; only the decision keys may change. */
async function officerMayDecideAccess(h, old, next) {
  if (!h.actor.known || h.grant.has || typeof h.actor.list !== 'function' || !old.congregationId || !h.inMyActiveCongregation(nul(old.congregationId))) return false;
  const gid = await slotGroupId(h, nul(old.congregationId));
  if (!gid || !(await publisherInGroup(h, gid, nul(old.congregationId), old.publisherPersonId))) return false;
  if (!affectedKeys(next, old).every((k) => ACCESS_DECISION_KEYS.includes(k))) return false;
  if (next.status === 'ACCESS_GRANTED') return nul(next.accessGrantedByPersonId) === h.me;
  return nul(next.accessDecidedByPersonId) === h.me;
}

/**
 * The caller fills a slot (Overseer, Servant or Assistant) of this FS Group, the group belongs to that congregation and to the caller's own active congregation.
 * Everything is read from the database (groups): never from what the client says, never for a grant (restricted) account.
 */
async function slotOfOwnGroup(h, groupId, cong) {
  if (!groupId || !h.actor.known || h.grant.has) return false;
  const g = live(await h.get('groups', groupId));
  return !!g && nul(g.congregationId) === nul(cong) && h.inMyActiveCongregation(nul(cong)) && (await h.isSlotHolderOfGroup(groupId));
}

/** Is the publisher a member of the FS Group now: an ACTIVE publisher role assignment naming the group, or one of its three officers. */
async function publisherInGroup(h, groupId, cong, personId) {
  if (!personId || typeof h.actor.list !== 'function') return false;
  const g = live(await h.get('groups', groupId));
  if (!g || nul(g.congregationId) !== nul(cong)) return false;
  if ([g.overseerPersonId, g.servantPersonId, g.assistantPersonId].includes(personId)) return true;
  for (const row of await h.actor.list('roleAssignments', cong)) {
    const a = row.data ?? {};
    if (a.personId === personId && a.groupId === groupId && (a.status ?? 'ACTIVE') === 'ACTIVE' && String(a.roleType ?? '').startsWith('PUBLISHER:') && a.roleType !== 'PUBLISHER:REMOVED_PUBLISHER') return true;
  }
  return false;
}

/**
 * Publisher Assignment (giving a Searching / Return Visit / Bible Study record to a publisher). The congregation roles and the elders assign freely; the owner of a record may hand
 * it over, and anyone may take an unassigned one for themselves. Everyone else - an Overseer, Servant or Assistant of an FS Group included - may change who holds a record only inside
 * THEIR OWN FS Group: the record is held by a publisher of the group (or by nobody) and goes to a publisher of the group (or to nobody). Read from the database, never from the request.
 */
async function guardRecordReassignment(h, old, next) {
  if (nul(old.publisherPersonId) === nul(next.publisherPersonId)) return ok();
  const cong = nul(old.congregationId);
  if (h.canManageReportsAsCongregationRole(cong)) return ok();
  if (nul(old.publisherPersonId) === h.me || nul(next.publisherPersonId) === h.me) return ok();
  const gid = h.actor.known && !h.grant.has && typeof h.actor.list === 'function' ? await slotGroupId(h, cong) : null;
  if (!gid) return deny('Only the officers of an FS Group give records to the publishers of their own group');
  const fromOk = !nul(old.publisherPersonId) || (await publisherInGroup(h, gid, cong, old.publisherPersonId));
  const toOk = !nul(next.publisherPersonId) || (await publisherInGroup(h, gid, cong, next.publisherPersonId));
  return fromOk && toOk ? ok() : deny('A record can only be given between publishers of your own FS Group');
}

/** The stage of an Unassigned House Holder: a householder no publisher handles yet. */
const UNASSIGNED_HH = 'UNASSIGNED_HH';

/** Encodes and assigns Unassigned House Holders: an Overseer, Servant or Assistant of an FS Group of this congregation, or a congregation-wide manager. */
async function mayEncodeUnassigned(h, cong) {
  if (h.sa || h.canManageReportsAsCongregationRole(cong)) return true;
  return h.actor.known && !h.grant.has && typeof h.actor.list === 'function' && (await slotGroupId(h, cong)) != null;
}

/**
 * The rules of an Unassigned House Holder, on top of the usual ones: nothing is ever moved back into the list; it leaves the list (to Searching, Return Visit or
 * Bible Study) only once it has a publisher; and while it is in the list only the FS Group officers (and the congregation-wide managers) give it to a publisher -
 * nobody takes one for themselves. Returns a verdict when one of these decides, null when the usual rules apply.
 */
async function guardUnassignedHouseholder(h, old, next) {
  const was = nul(old.pipelineStage) === UNASSIGNED_HH;
  const is = nul(next.pipelineStage) === UNASSIGNED_HH;
  if (!was && !is) return null;
  if (!was && is) return deny('A record cannot be moved back to Unassigned House Holder');
  if (was && !is && !nul(next.publisherPersonId)) return deny('Assign this House Holder to a publisher first, then move it');
  if (nul(old.publisherPersonId) !== nul(next.publisherPersonId) && is) {
    if (!(await mayEncodeUnassigned(h, nul(old.congregationId)))) return deny('Only the Overseer, Servant or Assistant of an FS Group assigns an Unassigned House Holder');
  }
  return null;
}

/** The FS Group the caller is an Overseer, Servant or Assistant of, in this congregation (read from the groups); null when none. */
async function slotGroupId(h, cong) {
  for (const row of await h.actor.list('groups', cong)) {
    const g = row.data ?? {};
    if (row.deleted || (g.status ?? 'ACTIVE') !== 'ACTIVE' || nul(g.congregationId) !== nul(cong)) continue;
    if ([g.overseerPersonId, g.servantPersonId, g.assistantPersonId].includes(h.me)) return g.id ?? row.id;
  }
  return null;
}

/**
 * Monthly Report Snapshot: one permanent copy of an FS Group's Field Service Report for one month, saved by the group's own Overseer, Servant or Assistant. Its id is the group and
 * the month, so a second one for the same period cannot exist as a separate record. It is never removed.
 *
 * It can be REPLACED by an officer of the group, and only with its history kept: the document carries `version` (1 at the start) and `versions`, the older copies, which only
 * grow. A replacement must be exactly the next version, must name a reason, must be saved as the person making it, and must append the copy it replaces - unchanged - to `versions`
 * (all in this one document, so it is atomic: a replacement without its history is refused, and so is any change to an older copy).
 */
async function writeReportSnapshot(h, { id, next, old, isCreate, verdict }) {
  const year = Number(next.year), month = Number(next.month);
  if (!Number.isInteger(year) || year < 2000 || year > 2100 || !Number.isInteger(month) || month < 1 || month > 12) return deny('The snapshot does not say which month it is for');
  if (id !== `${next.groupId}_${year}${String(month).padStart(2, '0')}`) return deny('A snapshot is one per FS Group and month');
  if (nul(next.savedByPersonId) !== h.me) return deny('A snapshot is saved as yourself');
  if (!(await slotOfOwnGroup(h, nul(next.groupId), nul(next.congregationId)))) return deny('Only the officers of an FS Group save its snapshots');
  if (next.report == null || typeof next.report !== 'object') return deny('The snapshot holds no report');
  if (isCreate) {
    return verdict((next.version ?? 1) === 1 && (next.versions ?? []).length === 0, 'A new snapshot starts at version 1 with no history');
  }
  // a replacement
  if (!old) return deny('Not allowed');
  if (!['groupId', 'congregationId', 'year', 'month', 'periodMonth'].every((k) => same(next[k], old[k]))) return deny('The group and the month of a snapshot never change');
  if (!(await slotOfOwnGroup(h, nul(old.groupId), nul(old.congregationId)))) return deny('Only the officers of an FS Group replace its snapshots');
  const oldVersion = old.version ?? 1;
  if (next.version !== oldVersion + 1) return deny('A replacement is the next version of the snapshot');
  if (typeof next.replaceReason !== 'string' || next.replaceReason.trim() === '' || next.replaceReason.length > 500) return deny('A replacement needs a reason');
  if (nul(next.replacedByPersonId) !== h.me) return deny('A snapshot is replaced as yourself');
  const before = Array.isArray(old.versions) ? old.versions : [];
  const after = Array.isArray(next.versions) ? next.versions : [];
  if (after.length !== before.length + 1 || before.some((e, i) => !deepSame(e, after[i]))) return deny('The history of a snapshot only grows');
  const kept = after[after.length - 1];
  const copy = { version: oldVersion, savedAt: old.savedAt, savedByPersonId: old.savedByPersonId, savedByName: old.savedByName, savedByRole: old.savedByRole, report: old.report };
  if (!['version', 'savedAt', 'savedByPersonId', 'savedByName', 'savedByRole', 'report'].every((k) => deepSame(kept[k], copy[k]))) return deny('The history must hold the copy that is replaced, unchanged');
  return ok();
}

/**
 * A Group Coordinator / Servant / Assistant (active role REGULAR_ELDER with a group) may write a report only for a publisher of THAT
 * FS Group: they must really fill a slot of the group, and the report must name the publisher's own active role assignment in that
 * group and congregation (mirrors groupRoleMayWriteReport in docs/legacy-firebase/firestore.rules).
 */
async function groupRoleMayWriteReport(h, rec) {
  const { actor, get } = h;
  if (!rec || !rec.groupRoleAssignmentId || !actor.known || h.grant.has) return false;
  const ra = live(await get('roleAssignments', rec.groupRoleAssignmentId));
  if (!ra || ra.personId !== rec.publisherPersonId || ra.congregationId !== rec.congregationId || ra.status !== 'ACTIVE' || !ra.groupId) return false;
  // An Overseer / Servant who acts in that group (the app's group role) ...
  if (['REGULAR_ELDER', 'MINISTERIAL_SERVANT'].includes(actor.adminRole) && actor.groupId === ra.groupId && (await isSlotHolder(actor, actor.groupId, undefined, get))) return true;
  // ... or anyone who fills a slot (Overseer, Servant or Assistant) of THAT group, whatever their active role: the Assistant is often an ordinary publisher.
  const g = live(await get('groups', ra.groupId));
  return !!g && nul(g.congregationId) === nul(rec.congregationId) && h.inMyActiveCongregation(nul(rec.congregationId)) && (await h.isSlotHolderOfGroup(ra.groupId));
}

async function writeSubcollection(h, sub, { op, id, next, old, isCreate, isUpdate, isDelete, verdict }) {
  const { get } = h;

  if (sub.parent === 'groupChats' && sub.name === 'messages') {
    const chat = live(await get('groupChats', sub.parentId));
    const allowsRead = !!chat && (await chatReadAsync(h, chat));
    if (isDelete) return deny('Messages are never hard-deleted');
    if (isCreate) return verdict(next.senderId === h.me && allowsRead, 'Not your message or not your chat');
    // update
    if (!allowsRead || next.senderId !== old.senderId || !same(next.createdAt, old.createdAt)) return deny('Not allowed');
    const senderEdit = h.me === old.senderId;
    const deleteForMe = same(next.text, old.text) && nul(next.attachmentUrl) === nul(old.attachmentUrl) &&
      (next.isDeletedForEveryone ?? false) === (old.isDeletedForEveryone ?? false);
    return verdict(senderEdit || deleteForMe, 'Only the sender edits a message');
  }

  if (sub.parent === 'interestedPeople' && sub.name === 'visits') {
    const parent = live(await get('interestedPeople', sub.parentId));
    if (!parent) return deny('Unknown record');
    const cong = nul(parent.congregationId);
    const stage = nul(parent.pipelineStage);
    const owner = nul(parent.publisherPersonId);
    if (!(await h.inMyActiveCongregationByNameOrId(cong))) return deny('Other congregation');
    // Householder visits are never locked by the month: a visit stays editable after the Circuit Overseer received its month
    // (the month's report figures - hours, credit hours, planner days, typed counts, monthly reports - stay locked).
    if (isCreate) {
      return verdict(nul(next.createdByPersonId) === h.me && (stage !== 'BIBLE_STUDY' || h.sa || owner === h.me), 'Not allowed to add a visit here');
    }
    if (isUpdate) {
      const allowed = h.sa ||
        (stage === 'BIBLE_STUDY' && owner === h.me) ||
        (stage !== 'BIBLE_STUDY' && nul(old.createdByPersonId) === h.me);
      const fixed = nul(next.createdByPersonId) === nul(old.createdByPersonId) && nul(next.interestedPersonId) === nul(old.interestedPersonId);
      return verdict(allowed && fixed, 'Not allowed to edit this visit');
    }
    return verdict(h.sa || owner === h.me || (stage !== 'BIBLE_STUDY' && nul(old?.createdByPersonId) === h.me), 'Not allowed to delete this visit');
  }

  // Any other subcollection falls under the catch-all: signed-in.
  return ok();
}

/** Does [grant] carry [permission] for [cong]? (Firestore `restrictedAllows` for a caller who HAS a grant.) */
export function grantAllows(grant, permission, cong) {
  return grant.has && grant.permissions.includes(permission) &&
    (grant.scopeType === 'ALL_CONGREGATIONS' || (grant.scopeType === 'SELECTED_CONGREGATIONS' && grant.scopeCongregationIds.includes(cong)));
}
