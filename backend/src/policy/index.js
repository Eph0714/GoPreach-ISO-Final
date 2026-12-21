import { congregationOf } from '../store.js';
import { authorizeRulesWrite, canReadDoc, loadGrant, grantAllows } from './rules.js';
import { authorizeDrawingWrite, authorizeAuditWrite, authorizeBoundsWrite } from './drawings.js';

/** Roles that may manage a congregation's territory (same set as docs/legacy-firebase/firestore.rules `canManageTerritoryAssignmentsFor`). */
export const CONGREGATION_WIDE_ROLES = ['ADMIN_PER_CONGREGATION', 'COORDINATOR_ELDER', 'SERVICE_OVERSEER', 'SECRETARY'];

/**
 * Who is calling, resolved from the people/{personId} document (the same denormalized fields the Firestore rules use:
 * isSuperAdmin, activeCongregationId, activeAdminRole) and, when [list] is given, from the person's own role assignments.
 *
 * Three things are kept apart: the publisher category (Ministerial Servant, Regular Elder, Publisher ...), the assigned system role
 * (Coordinator Elder, Secretary, Service Overseer, Admin ...) and the scope (the congregation / FS Group of the territory). A person whose
 * active role is a publisher category still holds a congregation-wide role they were assigned, so `wideCongregations` lists the
 * congregations where they have an ACTIVE assignment of one of the congregation-wide roles. The category never grants it and never removes it.
 */
export async function loadActor(personId, get, list) {
  const doc = await get('people', personId);
  const p = doc && !doc.deleted ? doc.data : null;
  const wideCongregations = new Set();
  const assignedWideRoles = [];
  const home = p?.activeCongregationId ?? null;
  if (p && list && home != null) {
    for (const row of await list('roleAssignments', home)) {
      const a = row.data ?? {};
      if (a.personId !== personId || a.status !== 'ACTIVE' || a.congregationId !== home) continue;
      const type = String(a.roleType ?? '');
      if (type.startsWith('ADMIN:') && CONGREGATION_WIDE_ROLES.includes(type.slice(6))) { wideCongregations.add(home); assignedWideRoles.push(type.slice(6)); }
    }
  }
  return {
    wideCongregations,
    /** The congregation-wide roles assigned (and active) in the person's own congregation, whatever role they are working in right now. */
    assignedWideRoles,
    /** Reads rows by congregation inside the same transaction (set when the caller passed one); the rules use it to find a person's group. */
    list: list ?? null,
    personId,
    known: !!p,
    isSuperAdmin: p?.isSuperAdmin === true,
    congregationId: p?.activeCongregationId ?? null,
    adminRole: p?.activeAdminRole ?? null,
    /** The FS Group of an active Group Coordinator / Servant / Assistant role (never trusted alone: see rules.js groupRoleMayWriteReport). */
    groupId: p?.activeGroupId ?? null,
  };
}

export const isWide = (actor, congregationId) =>
  actor.isSuperAdmin ||
  (actor.congregationId != null && actor.congregationId === congregationId &&
    (CONGREGATION_WIDE_ROLES.includes(actor.adminRole) || (actor.wideCongregations?.has(congregationId) ?? false)));

/** True when [actor] holds the Overseer / Servant / Assistant slot of [groupId] (group record is the source of truth). */
export async function isSlotHolder(actor, groupId, congregationId, get) {
  if (!groupId) return false;
  const g = await get('groups', groupId);
  if (!g || g.deleted) return false;
  const d = g.data;
  return [d.overseerPersonId, d.servantPersonId, d.assistantPersonId].includes(actor.personId) &&
    (congregationId === undefined || d.congregationId === congregationId);
}

const DRAWING_COLLECTIONS = new Set(['territoryDrawings', 'territoryDrawingAudits', 'territoryBounds']);

/**
 * READ: may [actor] receive this stored row in a pull? The three drawing collections keep their own (stricter, tested)
 * read rules; every other collection follows docs/legacy-firebase/firestore.rules via rules.js. `grant` comes from loadGrant().
 */
export async function canReadRow(actor, grant, row, get) {
  if (!actor.known) return false;
  // the Ministry History is written by the server and read only through GET /v1/ministry/history
  if (row.collection === 'ministryHistory' || row.collection === 'ministryHistoryBackfill' || row.collection === 'gactivity') return false;
  if (DRAWING_COLLECTIONS.has(row.collection)) return canReadDrawing(actor, grant, row.collection, row.data);
  return canReadDoc(actor, grant, row.collection, row.id, row.data ?? {}, get);
}

function canReadDrawing(actor, grant, collection, data) {
  if (actor.isSuperAdmin) return true;
  // A Circuit Overseer reads the territory drawings and bounds of the congregations on their grant (never the audit trail).
  if (grant?.has) return collection !== 'territoryDrawingAudits' && grantAllows(grant, 'VIEW_CONGREGATIONS', data?.congregationId ?? null);
  if (collection === 'territoryDrawingAudits') return isWide(actor, data?.congregationId);
  const owner = congregationOf(collection, data);
  return owner != null && owner === actor.congregationId;
}

/**
 * WRITE: returns { ok: true } or { ok: false, reason }. `existing` is the stored row (tombstones included) or null.
 * Drawings use drawings.js; every other collection is the port of docs/legacy-firebase/firestore.rules in rules.js.
 */
export async function authorizeWrite(actor, op, collection, id, data, existing, get) {
  if (!actor.known) return deny('Unknown user');
  if (collection === 'ministryHistory' || collection === 'ministryHistoryBackfill') return deny('The Ministry History is written by the server');
  // The FS Group Activity Log lives outside the sync (groupActivity.js); its name is reserved so nothing can look like it.
  if (collection === 'gactivity') return deny('The FS Group Activity Log is written by the server');
  if (collection === 'territoryDrawings') return authorizeDrawingWrite(actor, op, id, data, existing, get);
  if (collection === 'territoryDrawingAudits') return authorizeAuditWrite(actor, op, data, existing, get);
  if (collection === 'territoryBounds') return authorizeBoundsWrite(actor, op, id, data, existing, get);
  if (op === 'delete' && (!existing || existing.deleted)) return ok(); // deleting something already gone is harmless
  const grant = await loadGrant(actor.personId, get);
  return authorizeRulesWrite(actor, grant, op, collection, id, data, existing, get);
}

export const ok = () => ({ ok: true });
export const deny = (reason) => ({ ok: false, reason });

export { loadGrant };
