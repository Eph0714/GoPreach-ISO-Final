package com.emfitsolutions.gopreach.data.sync

import com.emfitsolutions.gopreach.data.json.DocJson
import com.emfitsolutions.gopreach.data.local.CachedDocumentEntity
import com.emfitsolutions.gopreach.data.local.PendingSyncOperationEntity
import com.emfitsolutions.gopreach.data.local.dao.CacheDao
import com.emfitsolutions.gopreach.data.local.dao.SyncQueueDao
import com.emfitsolutions.gopreach.data.model.SyncOperationType
import com.emfitsolutions.gopreach.data.model.SyncState
import com.emfitsolutions.gopreach.data.remote.PullChange
import com.emfitsolutions.gopreach.data.remote.PushOp
import com.emfitsolutions.gopreach.data.remote.SyncApi
import com.emfitsolutions.gopreach.data.remote.SyncTransportException
import com.emfitsolutions.gopreach.platform.nowMillis
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

data class SyncReport(
    val uploaded: Int = 0,
    val rejected: Int = 0,
    val downloaded: Int = 0,
    /** Set when the network or server was unreachable; queued edits are kept for the next attempt. */
    val transportError: String? = null,
    /** Changes the server could not apply because of its own problem: still queued, sent again after a back-off. */
    val retryLater: Int = 0,
)

/**
 * Platform-independent sync against the Hostinger backend: upload the offline outbox, then download everything that
 * changed on the server since the last cursor. Same rules the Android Firestore path follows:
 *  - local edits are never overwritten by a download while they are still waiting to upload,
 *  - a rejected edit is kept (flagged as a permanent failure) instead of being silently dropped or retried forever,
 *  - a network problem keeps the queue exactly as it was.
 */
class SyncEngine(
    private val api: SyncApi,
    private val cacheDao: CacheDao,
    private val queueDao: SyncQueueDao,
    private val collections: List<String>? = null,
    private val batchSize: Int = 50,
    /** Collections whose model keeps the document id in a field other than `id` (e.g. sharedLocations -> publisherPersonId). */
    private val idFieldByCollection: Map<String, String> = emptyMap(),
) {
    /**
     * Guards the download position. [pull] keeps the cursor in a local variable and writes it back after every page, so a reset made while a pull
     * was running ([resetCursor] when the active congregation is saved at sign-in, [repullOnceFor], [claimCacheFor]) used to be overwritten by
     * that pull a moment later - and rows the account could not read before were never fetched again (FS GROUP 5's Field Service Report
     * showed 2 of its 14 publishers on the phone). A reset now waits for the running pull to finish, then applies to the next one.
     */
    private val cursorLock = Mutex()

    suspend fun syncOnce(): SyncReport {
        val up = flushOutbox()
        if (up.transportError != null) return up
        val down = pull()
        return up.copy(downloaded = down.downloaded, transportError = down.transportError)
    }

    /**
     * Waits (up to [timeoutSeconds]) for the server to say that something this person may read has changed since the last download, without downloading anything.
     * True: pull now. False: nothing yet. Null: the server cannot say (an older server, or a network problem) - the caller falls back to timed rounds.
     */
    suspend fun waitForChange(timeoutSeconds: Int): Boolean? {
        return try {
            val result = api.watch(readCursor(), timeoutSeconds, collections) ?: return null
            result.hasChanges
        } catch (e: CancellationException) {
            throw e
        } catch (e: SyncTransportException) {
            null
        }
    }

    suspend fun flushOutbox(): SyncReport {
        var uploaded = 0
        var rejected = 0
        var retryLater = 0
        for (batch in queueDao.getAllPending().chunked(batchSize)) {
            val ops = batch.map { it.toPushOp() }
            val results = try {
                api.push(ops)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SyncTransportException) {
                batch.forEach { queueDao.recordFailure(it.id, e.message ?: "Network error") }
                return SyncReport(uploaded, rejected, transportError = e.message, retryLater = retryLater)
            }
            batch.forEachIndexed { i, pending ->
                val result = results.getOrNull(i)
                when {
                    result == null -> queueDao.recordFailure(pending.id, "No result from server")
                    result.isOk -> {
                        queueDao.remove(pending)
                        // Only mark synced if the user has not edited the document again since this upload was queued.
                        if (queueDao.getAllPending().none { it.collectionPath == pending.collectionPath && it.documentId == pending.documentId }) {
                            cacheDao.updateSyncState(pending.collectionPath, pending.documentId, SyncState.SYNCED.name)
                        }
                        uploaded++
                    }
                    // A problem on the server's side, not in the change: the server rolled that write back, so it is kept and sent again.
                    result.retry -> {
                        queueDao.recordFailure(pending.id, "${result.reason ?: "Server error"}: will be sent again")
                        retryLater++
                    }
                    else -> {
                        queueDao.markPermanentFailure(pending.id, "${result.status}: ${result.reason ?: "rejected"}")
                        rejected++
                    }
                }
            }
        }
        return SyncReport(uploaded, rejected, retryLater = retryLater)
    }

    suspend fun pull(): SyncReport = cursorLock.withLock {
        var downloaded = 0
        var cursor = readCursor()
        try {
            do {
                val page = api.pull(since = cursor, collections = collections)
                page.changes.forEach { if (apply(it)) downloaded++ }
                cursor = maxOf(cursor, page.cursor)
                writeCursor(cursor)
            } while (page.hasMore)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SyncTransportException) {
            return@withLock SyncReport(downloaded = downloaded, transportError = e.message)
        }
        SyncReport(downloaded = downloaded)
    }

    /** Returns true if the change was written to the cache. */
    private suspend fun apply(change: PullChange): Boolean {
        val existing = cacheDao.get(change.collection, change.id)
        if (existing?.syncState == SyncState.PENDING.name) {
            // An unsent local edit wins over another device's EDIT until it is uploaded. But a record that was DELETED elsewhere must not come back from a stale local edit:
            // the edit stays in the queue (never thrown away) marked as needing attention, is not uploaded, and the record goes away here like it did everywhere else.
            if (change.deleted || change.data == null) {
                queueDao.getAllPending()
                    .filter { it.collectionPath == change.collection && it.documentId == change.id }
                    .forEach { queueDao.markPermanentFailure(it.id, "deleted: This record was deleted on another device, so your change was not applied.") }
                cacheDao.delete(change.collection, change.id)
                return true
            }
            return false
        }
        if (change.deleted || change.data == null) {
            cacheDao.delete(change.collection, change.id)
            return true
        }
        cacheDao.upsert(
            CachedDocumentEntity(
                collectionPath = change.collection,
                documentId = change.id,
                payloadJson = DocJson.encodeToString(JsonElement.serializer(), withId(change.data, change.collection, change.id)),
                syncState = SyncState.SYNCED.name,
                updatedAt = nowMillis(),
            ),
        )
        return true
    }

    // The server stores a document without its id (like Firestore); the app's models carry it as a field.
    private fun withId(data: JsonElement, collection: String, id: String): JsonElement {
        val field = idFieldByCollection[collection] ?: "id"
        return if (data is JsonObject && field !in data) JsonObject(data + (field to JsonPrimitive(id))) else data
    }

    /** The cursor only moves forward, so a row the server hid from this account at some earlier pull (a role assignment or a
     *  congregation's territory before the account's active role was known) would never come back. Bumping [CURSOR_EPOCH] makes every
     *  device re-pull from the start once; [resetCursor] does the same on demand. */
    private suspend fun readCursor(): Long {
        if (cacheDao.get(META_COLLECTION, EPOCH_DOC)?.payloadJson != CURSOR_EPOCH) {
            cacheDao.upsert(CachedDocumentEntity(META_COLLECTION, EPOCH_DOC, CURSOR_EPOCH, SyncState.SYNCED.name, nowMillis()))
            writeCursor(0L)
            return 0L
        }
        return cacheDao.get(META_COLLECTION, CURSOR_DOC)?.payloadJson?.toLongOrNull() ?: 0L
    }

    /** The next pull starts from the beginning (what this account may read changed, so rows skipped earlier must be fetched again). */
    suspend fun resetCursor() = cursorLock.withLock { writeCursor(0L) }

    /**
     * Called at every sign-in. The local copy and the download position belong to ONE account: when a DIFFERENT person signs in on this device,
     *  - what the previous account downloaded is removed (the next account must never see it, and the server still has it),
     *  - the download starts from the beginning (a wider account, e.g. the Super Admin, would otherwise never receive the rows the previous
     *    account could not read - a whole congregation's publishers stayed missing),
     *  - the previous account's UNSENT changes are kept (flagged, visible under Sync Error with Retry / Discard) but are NOT uploaded under the new account's identity.
     * The first sign-in after an update only records the owner (nothing is removed). Returns true when a different account was detected.
     */
    suspend fun claimCacheFor(personId: String): Boolean = cursorLock.withLock {
        val owner = cacheDao.get(META_COLLECTION, OWNER_DOC)?.payloadJson
        if (owner == personId) return@withLock false
        if (owner != null) {
            queueDao.getAllPending().forEach { queueDao.markPermanentFailure(it.id, "other-account: This change was made while another account was signed in, so it was not sent. Retry only if it is yours.") }
            cacheDao.deleteSyncedData()
            writeCursor(0L)
        }
        cacheDao.upsert(CachedDocumentEntity(META_COLLECTION, OWNER_DOC, personId, SyncState.SYNCED.name, nowMillis()))
        owner != null
    }

    /**
     * Once per person per install: pulls everything again from the start. The very first download after a fresh sign-in can run before the server knows this
     * person's active congregation, so it skips that congregation's FS Groups and territories - and the cursor then moves past them for good (the Territory Map
     * showed one group and no boundaries). The marker lives in the cache, so a new install or a cleared app repeats the catch-up once and nothing more.
     */
    suspend fun repullOnceFor(personId: String, congregationId: String?): Unit = cursorLock.withLock {
        // A Super Admin (or Circuit Overseer) has no active congregation but reads EVERY congregation: if another account signed in on this device before, the cursor already
        // moved past rows that account could not read (e.g. a congregation's publishers), so they too catch up once. The marker is per congregation, so a later change repeats it once.
        val marker = "repull:$personId:${congregationId ?: "ALL"}"
        if (cacheDao.get(META_COLLECTION, marker) != null) return@withLock
        writeCursor(0L)
        cacheDao.upsert(CachedDocumentEntity(META_COLLECTION, marker, "1", SyncState.SYNCED.name, nowMillis()))
    }

    private suspend fun writeCursor(cursor: Long) {
        cacheDao.upsert(CachedDocumentEntity(META_COLLECTION, CURSOR_DOC, cursor.toString(), SyncState.SYNCED.name, nowMillis()))
    }

    private fun PendingSyncOperationEntity.toPushOp(): PushOp =
        if (operationType == SyncOperationType.DELETE.name) PushOp(collectionPath, documentId, "delete")
        else PushOp(collectionPath, documentId, "set", DocJson.parseToJsonElement(payloadJson ?: "{}") as? JsonObject ?: JsonObject(emptyMap()))

    private companion object {
        // Bookkeeping row in the cache table (never queued, so it is never uploaded).
        const val META_COLLECTION = "_sync"
        const val CURSOR_DOC = "cursor"
        const val EPOCH_DOC = "cursorEpoch"
        const val OWNER_DOC = "cacheOwner"
        /** 4: temporary passwords are no longer sent to most accounts; every device downloads once more so an older copy that still holds one is replaced. */
        /** 5: a reset lost to a running pull (see [cursorLock]) left devices without older rows (most of an FS Group's publishers); every device downloads once more. */
        const val CURSOR_EPOCH = "5"
    }
}
