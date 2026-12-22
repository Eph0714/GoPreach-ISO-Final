import { loadActor } from './policy/index.js';
import { groupMembersOf } from './ministryScope.js';
import { officerGroupOf, displayName } from './companion.js';
import { rateLimit } from './rateLimit.js';

/**
 * FS Group Activity Log: what the publishers of an FS Group did, for that group's Overseer, Servant and Assistant only.
 *
 * WRITTEN BY THE SERVER, never by an app: when a push saves a householder record, a visit, a preaching activity or a field service report
 * (app.js), when someone signs in (security.js), and when MCT reports a sign-in it made offline (POST /v1/companion/activity, the caller's own
 * sign-ins only). Entries live in security_docs (kind 'gactivity'): the sync can neither read nor write them, and there is no call that edits
 * or deletes one (housekeeping removes them after ACTIVITY_KEEP_MS).
 *
 * An entry holds who (person id), what (type), when (the time it happened on the device, when that is believable, else the time it arrived),
 * the affected record's id, and the FS Group and congregation of that moment. Never a password, a token, a householder's name, contact,
 * address or remarks: a change says WHICH fields changed, not their values.
 *
 *   GET  /v1/companion/group-activity?member=&types=A,B&from=<ms>&to=<ms>&before=<at:id>&limit=
 *        -> { group: { id, name }, members: [{ personId, name }], entries: [...], next }   403 not-group-officer for everyone else
 *   POST /v1/companion/activity { events: [{ id, type: 'LOGIN', at, app, method }] }   MCT's queued sign-ins (idempotent by id)
 */
export const ACTIVITY_KIND = 'gactivity';
export const ACTIVITY_KEEP_MS = 400 * 86_400_000;
/** How far back a device's own time is believed (a phone that was offline for a while); older or future times use the server's. */
const DEVICE_TIME_WINDOW_MS = 45 * 86_400_000;
const FUTURE_SLACK_MS = 5 * 60_000;

export const ACTIVITY_TYPES = [
  'HOUSEHOLDER_ADDED', 'HOUSEHOLDER_UPDATED', 'HOUSEHOLDER_DELETED', 'HOUSEHOLDER_RESTORED', 'STATUS_CHANGED',
  'VISIT_ADDED', 'VISIT_UPDATED', 'VISIT_DELETED', 'PREACHING_RECORDED', 'PREACHING_UPDATED', 'REPORT_SUBMITTED', 'LOGIN',
];
const TYPE_SET = new Set(ACTIVITY_TYPES);

const VISITS_RE = /^interestedPeople\/([A-Za-z0-9_-]{1,100})\/visits$/;
const STAGES = { SEARCHING: 'Searching', RETURN_VISIT: 'Return Visit', BIBLE_STUDY: 'Bible Study', UNASSIGNED_HH: 'Unassigned House Holder' };
const stageLabel = (s) => STAGES[s] ?? 'Searching';
/** Householder fields whose change is "Updated householder information" (labels only are recorded). */
const HOUSEHOLDER_FIELDS = {
  name: 'Name', gender: 'Gender', address: 'Place of origin', province: 'Province', cityMunicipality: 'Municipality / City', barangay: 'Barangay',
  spouse: 'Spouse', children: 'Children', ageYears: 'Age', language: 'Language', literaturePlace: 'Literature place', religion: 'Religion',
  contact: 'Contact', notes: 'Notes', remarks: 'Remarks', gpsLat: 'Location', gpsLng: 'Location', dateFound: 'Date Found', publisherPersonId: 'Assigned publisher',
};
const VISIT_FIELDS = { visitDate: 'Visit date', visitTime: 'Visit time', outcome: 'Visit status', topicDiscussed: 'Topic discussed', timeConsumedMinutes: 'Time spent', followUpDate: 'Follow-up', visitedByNames: 'Visited By' };
const SUBMITTED = new Set(['SUBMITTED']);
const TZ = 'Asia/Manila';

const same = (a, b) => (a ?? null) === (b ?? null) || (a ?? '') === (b ?? '') || JSON.stringify(a ?? null) === JSON.stringify(b ?? null);
const changedLabels = (fields, before, after) => [...new Set(Object.entries(fields).filter(([k]) => !same(before?.[k], after?.[k])).map(([, l]) => l))];
/** A date a person can read, or null for anything that is not a real date (never "Invalid Date", never a throw). */
const dateText = (ms, options) => {
  const d = new Date(Number(ms));
  if (!(Number(ms) > 0) || Number.isNaN(d.getTime())) return null;
  try { return d.toLocaleDateString('en-US', { timeZone: TZ, ...options }); } catch { return null; }
};
const monthName = (ms) => dateText(ms, { month: 'long', year: 'numeric' });
const dayName = (ms) => dateText(ms, { month: 'long', day: 'numeric', year: 'numeric' });

/** The time an activity happened: the device's (an op's `at`, else the document's updatedAt) when believable, else [now]. */
export function activityTime(candidates, now = Date.now()) {
  for (const c of candidates) {
    const t = Number(c);
    if (Number.isFinite(t) && t > now - DEVICE_TIME_WINDOW_MS && t < now + FUTURE_SLACK_MS) return Math.min(Math.round(t), now);
  }
  return now;
}

/**
 * What one saved document means for the log: [{ type, summary, recordId, parentId, details: [{ label, value }] }] (empty when nothing worth logging
 * changed). [before] / [after] are the stored data before and after the write (null for a create / a delete).
 */
export function activitiesFor({ collection, id, before, after }) {
  const visits = VISITS_RE.exec(collection);
  if (visits) {
    const parentId = visits[1];
    const stage = (after ?? before)?.stageAtVisit;
    if (!before && after) {
      const summary = stage === 'RETURN_VISIT' ? 'Recorded a return visit' : stage === 'BIBLE_STUDY' ? 'Recorded a Bible study visit' : 'Recorded a visit';
      return [{ type: 'VISIT_ADDED', summary, recordId: id, parentId, details: [{ label: 'Visit date', value: dayName(after.visitDate) ?? '—' }] }];
    }
    if (before && !after) return [{ type: 'VISIT_DELETED', summary: 'Deleted a visit record', recordId: id, parentId, details: [] }];
    const changed = changedLabels(VISIT_FIELDS, before, after);
    return changed.length ? [{ type: 'VISIT_UPDATED', summary: 'Updated a visit record', recordId: id, parentId, details: [{ label: 'Changed', value: changed.join(', ') }] }] : [];
  }
  if (collection === 'interestedPeople') {
    if (!before && after) {
      return [{ type: 'HOUSEHOLDER_ADDED', summary: 'Added a householder record', recordId: id, parentId: null, details: [{ label: 'Status', value: stageLabel(after.pipelineStage) }] }];
    }
    if (before && !after) return [{ type: 'HOUSEHOLDER_DELETED', summary: 'Deleted a householder record', recordId: id, parentId: null, details: [] }];
    const out = [];
    const wasActive = (before.status ?? 'ACTIVE') === 'ACTIVE', isActive = (after.status ?? 'ACTIVE') === 'ACTIVE';
    if (wasActive && !isActive) out.push({ type: 'HOUSEHOLDER_DELETED', summary: 'Moved a householder record to the Recycle Bin', recordId: id, parentId: null, details: [] });
    if (!wasActive && isActive) out.push({ type: 'HOUSEHOLDER_RESTORED', summary: 'Restored a householder record from the Recycle Bin', recordId: id, parentId: null, details: [] });
    if (!same(before.pipelineStage, after.pipelineStage)) {
      out.push({ type: 'STATUS_CHANGED', summary: `Changed a householder's status to ${stageLabel(after.pipelineStage)}`, recordId: id, parentId: null,
        details: [{ label: 'From', value: stageLabel(before.pipelineStage) }, { label: 'To', value: stageLabel(after.pipelineStage) }] });
    }
    const changed = changedLabels(HOUSEHOLDER_FIELDS, before, after);
    if (changed.length) out.push({ type: 'HOUSEHOLDER_UPDATED', summary: 'Updated householder information', recordId: id, parentId: null, details: [{ label: 'Changed', value: changed.join(', ') }] });
    return out;
  }
  if (collection === 'preachingTimeRecords') {
    const d = after ?? before;
    const details = dayName(d?.date) ? [{ label: 'Date', value: dayName(d.date) }] : [];
    if (!before && after) return [{ type: 'PREACHING_RECORDED', summary: 'Recorded a preaching activity', recordId: id, parentId: null, details }];
    if (before && after && !same(before, { ...after, updatedAt: before.updatedAt })) return [{ type: 'PREACHING_UPDATED', summary: 'Updated a preaching activity', recordId: id, parentId: null, details }];
    return [];
  }
  if (collection === 'monthlyReports') {
    if (after && SUBMITTED.has(after.status) && !SUBMITTED.has(before?.status)) {
      const month = monthName(after.periodMonth);
      return [{ type: 'REPORT_SUBMITTED', summary: month ? `Submitted the ${month} field service report` : 'Submitted a field service report', recordId: id, parentId: null,
        details: month ? [{ label: 'Month', value: month }] : [] }];
    }
    return [];
  }
  return [];
}

/** The congregation and FS Group a person publishes in (their active PUBLISHER role assignment), as groupMembersOf counts them. */
export async function memberGroupOf(store, personId) {
  const p = await store.get('people', personId);
  const congregationId = p && !p.deleted ? p.data?.activeCongregationId ?? null : null;
  if (!congregationId) return { congregationId: null, groupId: null };
  const rows = (await store.list('roleAssignments', congregationId)).map((r) => r.data ?? {});
  const groupId = rows.find((a) => a.personId === personId && a.status === 'ACTIVE' && a.groupId && String(a.roleType ?? '').startsWith('PUBLISHER'))?.groupId
    ?? p.data?.activeGroupId ?? null;
  return { congregationId, groupId };
}

/**
 * Writes the entries of one activity. [where] is the actor's { congregationId, groupId } (memberGroupOf); nothing is written for someone in no FS Group
 * (no officer could read it). Entry ids are derived from [key], so a retried push never writes an entry twice. Never throws.
 */
export async function logActivities(store, { actorId, where, key, at, entries, app = null }) {
  try {
    if (!actorId || !where?.groupId || !entries.length) return 0;
    const receivedAt = Date.now();
    for (const [i, e] of entries.entries()) {
      if (!TYPE_SET.has(e.type)) continue;
      const id = `${String(key).replace(/[^A-Za-z0-9_-]/g, '_').slice(0, 150)}_${i}`;
      await store.secPut(ACTIVITY_KIND, id, actorId, {
        id, at: at ?? receivedAt, receivedAt, personId: actorId, type: e.type, summary: e.summary, recordId: e.recordId ?? null, parentId: e.parentId ?? null,
        details: (e.details ?? []).slice(0, 6), app, congregationId: where.congregationId, groupId: where.groupId,
      });
    }
    return entries.length;
  } catch (e) {
    console.error('group activity failed', e?.message ?? e);
    return 0;
  }
}

/** A sign-in (security.js createSession): "Signed in to GoPreach" / "Linked Ministry Coordinates Tracker". Never throws. */
export async function logSignIn(store, personId, { sessionId, method }) {
  try {
    const where = await memberGroupOf(store, personId);
    const mct = method === 'companion-link';
    await logActivities(store, {
      actorId: personId, where, key: `login_${sessionId}`, app: mct ? 'MCT' : 'GoPreach',
      entries: [{ type: 'LOGIN', summary: mct ? 'Linked Ministry Coordinates Tracker' : 'Signed in to GoPreach', details: [] }],
    });
  } catch (e) {
    console.error('group activity sign-in failed', e?.message ?? e);
  }
}

const CURSOR_RE = /^(\d{1,16}):([A-Za-z0-9_-]{1,200})$/;
const CLIENT_ID_RE = /^[A-Za-z0-9_-]{8,64}$/;
const newerFirst = (a, b) => b.at - a.at || String(b.id).localeCompare(String(a.id));

export function mountGroupActivity(app, store, auth) {
  const reportLimit = rateLimit({ windowMs: 10 * 60_000, max: 120, key: (req) => req.personId ?? req.ip });
  const get = (c, i) => store.get(c, i);
  const list = (c, cong) => store.list(c, cong);

  app.get('/v1/companion/group-activity', auth, async (req, res) => {
    try {
      const actor = await loadActor(req.personId, get, list);
      const cong = actor.congregationId;
      // Only an Overseer, Servant or Assistant of an FS Group, and only that group: decided here, whatever the app shows.
      const groupId = actor.known && cong ? await officerGroupOf(store, get, actor, cong) : null;
      if (!groupId) return res.status(403).json({ error: 'not-group-officer' });
      const group = await get('groups', groupId);
      const memberIds = [...(await groupMembersOf(store, { ...actor, groupId }, cong))];
      const members = [];
      for (const id of memberIds) {
        const p = await get('people', id);
        if (p && !p.deleted) members.push({ personId: id, name: displayName(p.data) });
      }
      members.sort((a, b) => a.name.localeCompare(b.name));
      const names = new Map(members.map((m) => [m.personId, m.name]));

      const member = req.query.member ? String(req.query.member) : null;
      if (member && !names.has(member)) return res.status(403).json({ error: 'not-in-group' });
      const types = String(req.query.types ?? '').split(',').map((t) => t.trim()).filter((t) => TYPE_SET.has(t));
      const from = Number(req.query.from) || 0;
      const to = Number(req.query.to) || Infinity;
      const cursor = CURSOR_RE.exec(String(req.query.before ?? ''));
      const limit = Math.min(Math.max(Number(req.query.limit) || 50, 1), 100);

      const rows = [];
      for (const id of member ? [member] : members.map((m) => m.personId)) {
        for (const r of await store.secList(ACTIVITY_KIND, id, { limit: 5000 })) {
          const e = r.data;
          if (!e || e.groupId !== groupId || e.congregationId !== cong) continue; // only what was done while in THIS group
          if (types.length && !types.includes(e.type)) continue;
          if (!(e.at >= from && e.at < to)) continue;
          if (cursor && newerFirst(e, { at: Number(cursor[1]), id: cursor[2] }) <= 0) continue;
          rows.push(e);
        }
      }
      rows.sort(newerFirst);
      const page = rows.slice(0, limit).map((e) => ({
        id: e.id, at: e.at, personId: e.personId, name: names.get(e.personId) ?? 'Publisher', type: e.type, summary: e.summary,
        recordId: e.recordId, parentId: e.parentId, details: e.details ?? [], app: e.app ?? null,
      }));
      const last = page[page.length - 1];
      res.json({
        group: { id: groupId, name: group && !group.deleted ? String(group.data?.name ?? '') : '' }, members, entries: page,
        next: rows.length > limit && last ? `${last.at}:${last.id}` : null,
      });
    } catch (e) {
      console.error('group activity read failed', e);
      res.status(500).json({ error: 'Server error' });
    }
  });

  // MCT's own sign-ins, made offline or online, sent when it can: only the caller's, only LOGIN.
  app.post('/v1/companion/activity', auth, reportLimit, async (req, res) => {
    const events = req.body?.events;
    if (!Array.isArray(events) || events.length === 0 || events.length > 50) return res.status(400).json({ error: 'events must be an array of 1..50' });
    try {
      const where = await memberGroupOf(store, req.personId);
      const accepted = [];
      for (const ev of events) {
        if (!ev || ev.type !== 'LOGIN' || !CLIENT_ID_RE.test(String(ev.id ?? ''))) continue;
        const method = ['password', 'pattern', 'biometric', 'gopreach'].includes(ev.method) ? ev.method : null;
        await logActivities(store, {
          actorId: req.personId, where, key: `mct_${req.personId}_${ev.id}`, at: activityTime([ev.at]), app: 'MCT',
          entries: [{ type: 'LOGIN', summary: 'Signed in to Ministry Coordinates Tracker', details: method ? [{ label: 'Method', value: method[0].toUpperCase() + method.slice(1) }] : [] }],
        });
        accepted.push(ev.id);
      }
      res.json({ accepted });
    } catch (e) {
      console.error('group activity report failed', e);
      res.status(500).json({ error: 'Server error' });
    }
  });
}

/** Housekeeping (server.js, hourly). */
export async function purgeGroupActivity(store, now = Date.now()) {
  if (!store?.secPurgeKind) return 0;
  return store.secPurgeKind(ACTIVITY_KIND, now - ACTIVITY_KEEP_MS);
}
