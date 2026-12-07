package com.emfitsolutions.gopreach.data.sync

import com.emfitsolutions.gopreach.data.local.CachedDocumentEntity
import com.emfitsolutions.gopreach.data.local.PendingSyncOperationEntity
import com.emfitsolutions.gopreach.data.local.dao.CacheDao
import com.emfitsolutions.gopreach.data.local.dao.DocSyncRow
import com.emfitsolutions.gopreach.data.local.dao.SyncQueueDao
import com.emfitsolutions.gopreach.data.model.SyncOperationType
import com.emfitsolutions.gopreach.data.model.SyncState
import com.emfitsolutions.gopreach.data.remote.PullChange
import com.emfitsolutions.gopreach.data.remote.PullPage
import com.emfitsolutions.gopreach.data.remote.PushOp
import com.emfitsolutions.gopreach.data.remote.PushResult
import com.emfitsolutions.gopreach.data.remote.SyncApi
import com.emfitsolutions.gopreach.data.remote.SyncTransportException
import com.emfitsolutions.gopreach.data.remote.WatchChange
import com.emfitsolutions.gopreach.data.remote.WatchResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FakeCacheDao : CacheDao {
    val rows = mutableMapOf<Pair<String, String>, CachedDocumentEntity>()
    override suspend fun upsert(entity: CachedDocumentEntity) { rows[entity.collectionPath to entity.documentId] = entity }
    override fun observeCollection(collectionPath: String): Flow<List<CachedDocumentEntity>> = flowOf(rows.values.filter { it.collectionPath == collectionPath })
    override fun observeSyncStates(collectionPath: String): Flow<List<DocSyncRow>> = flowOf(emptyList())
    override fun observeCollectionsMatching(pathPattern: String): Flow<List<CachedDocumentEntity>> = flowOf(emptyList())
    override suspend fun getAll() = rows.values.toList()
    override suspend fun get(collectionPath: String, documentId: String) = rows[collectionPath to documentId]
    override suspend fun delete(collectionPath: String, documentId: String) { rows.remove(collectionPath to documentId) }
    override suspend fun updateSyncState(collectionPath: String, documentId: String, syncState: String) {
        rows[collectionPath to documentId]?.let { rows[collectionPath to documentId] = it.copy(syncState = syncState) }
    }
    override suspend fun deleteBlankIds() { rows.keys.removeAll { it.second.isEmpty() } }
    override suspend fun deleteSyncedData() { rows.entries.removeAll { it.value.syncState == SyncState.SYNCED.name && it.key.first != "_sync" } }
    override suspend fun deleteEntity(entity: CachedDocumentEntity) { rows.remove(entity.collectionPath to entity.documentId) }
}

class FakeQueueDao : SyncQueueDao {
    val ops = mutableListOf<PendingSyncOperationEntity>()
    private var nextId = 1L
    override suspend fun enqueue(operation: PendingSyncOperationEntity): Long { val id = nextId++; ops += operation.copy(id = id); return id }
    override suspend fun getAllPending() = ops.filter { !it.isPermanentFailure }.sortedBy { it.createdAt }
    override fun observePendingCount(): Flow<Int> = flowOf(ops.count { !it.isPermanentFailure })
    override fun observePermanentFailureCount(): Flow<Int> = flowOf(ops.count { it.isPermanentFailure })
    override suspend fun remove(operation: PendingSyncOperationEntity) { ops.removeAll { it.id == operation.id } }
    override suspend fun removeBlankIds() { ops.removeAll { it.documentId.isEmpty() } }
    override suspend fun removeForDocument(collectionPath: String, documentId: String) { ops.removeAll { it.collectionPath == collectionPath && it.documentId == documentId } }
    override suspend fun recordFailure(id: Long, error: String) = update(id) { it.copy(retryCount = it.retryCount + 1, lastError = error) }
    override suspend fun markPermanentFailure(id: Long, error: String) = update(id) { it.copy(retryCount = it.retryCount + 1, lastError = error, isPermanentFailure = true) }
    override fun observePermanentFailures(): Flow<List<PendingSyncOperationEntity>> = flowOf(ops.filter { it.isPermanentFailure })
    override suspend fun retryPermanentFailure(id: Long) = update(id) { it.copy(isPermanentFailure = false) }
    override suspend fun retryAllPermanentFailures() { for (i in ops.indices) ops[i] = ops[i].copy(isPermanentFailure = false) }
    private fun update(id: Long, f: (PendingSyncOperationEntity) -> PendingSyncOperationEntity) {
        val i = ops.indexOfFirst { it.id == id }
        if (i >= 0) ops[i] = f(ops[i])
    }
}

class FakeApi : SyncApi {
    var pushResults: (PushOp) -> PushResult = { PushResult(it.collection, it.id, "ok") }
    var pages = mutableListOf<PullPage>()
    var down = false
    val pushed = mutableListOf<PushOp>()
    val pullSince = mutableListOf<Long>()
    var watchAnswer: WatchResult? = null
    var watchCalls = 0
    override suspend fun watch(since: Long, timeoutSeconds: Int, collections: List<String>?): WatchResult? {
        if (down) throw SyncTransportException("offline")
        watchCalls++
        return watchAnswer
    }
    override suspend fun push(ops: List<PushOp>): List<PushResult> {
        if (down) throw SyncTransportException("offline")
        pushed += ops
        return ops.map(pushResults)
    }
    override suspend fun pull(since: Long, collections: List<String>?, limit: Int): PullPage {
        if (down) throw SyncTransportException("offline")
        pullSince += since
        return pages.removeFirstOrNull() ?: PullPage(cursor = since)
    }
}

class SyncEngineTest {
    private val cache = FakeCacheDao()
    private val queue = FakeQueueDao()
    private val api = FakeApi()
    private val engine = SyncEngine(api, cache, queue)

    private suspend fun queueSet(collection: String, id: String, json: String) {
        cache.upsert(CachedDocumentEntity(collection, id, json, SyncState.PENDING.name, 1))
        queue.enqueue(PendingSyncOperationEntity(collectionPath = collection, documentId = id, operationType = SyncOperationType.UPDATE.name, payloadJson = json, createdAt = 1))
    }

    @Test fun uploadsQueuedEditsAndMarksThemSynced() = runTest {
        queueSet("people", "juan", """{"id":"juan","firstName":"Juan"}""")
        val report = engine.syncOnce()
        assertEquals(1, report.uploaded)
        assertEquals("set", api.pushed.single().op)
        assertTrue(queue.ops.isEmpty())
        assertEquals(SyncState.SYNCED.name, cache.get("people", "juan")!!.syncState)
    }

    @Test fun deniedEditIsKeptAsPermanentFailureNotDropped() = runTest {
        api.pushResults = { PushResult(it.collection, it.id, "denied", reason = "Other congregation") }
        queueSet("people", "x", """{"id":"x"}""")
        val report = engine.syncOnce()
        assertEquals(1, report.rejected)
        val op = queue.ops.single()
        assertTrue(op.isPermanentFailure)
        assertTrue(op.lastError!!.contains("Other congregation"))
    }

    @Test fun serverErrorMarkedRetryStaysQueuedAndIsSentAgainLater() = runTest {
        var calls = 0
        api.pushResults = { if (calls++ < 6) PushResult(it.collection, it.id, "invalid", reason = "Server error", retry = true) else PushResult(it.collection, it.id, "ok") }
        queueSet("people", "juan", """{"id":"juan"}""")
        repeat(6) {
            val report = engine.syncOnce()
            assertEquals(1, report.retryLater)
            assertEquals(0, report.rejected)
            assertTrue(!queue.ops.single().isPermanentFailure, "a server-side problem never makes it a permanent failure")
        }
        val done = engine.syncOnce()
        assertEquals(1, done.uploaded)
        assertTrue(queue.ops.isEmpty())
    }

    @Test fun networkFailureKeepsTheQueueAndSkipsDownload() = runTest {
        queueSet("people", "juan", """{"id":"juan"}""")
        api.down = true
        val report = engine.syncOnce()
        assertEquals("offline", report.transportError)
        assertEquals(1, queue.ops.size)
        assertTrue(!queue.ops.single().isPermanentFailure)
        assertTrue(api.pullSince.isEmpty())
    }

    @Test fun deleteIsPushedAsDelete() = runTest {
        queue.enqueue(PendingSyncOperationEntity(collectionPath = "people", documentId = "gone", operationType = SyncOperationType.DELETE.name, payloadJson = null, createdAt = 1))
        engine.flushOutbox()
        assertEquals("delete", api.pushed.single().op)
        assertNull(api.pushed.single().data)
    }

    @Test fun downloadCachesDocumentsWithTheirIdAndAdvancesTheCursor() = runTest {
        api.pages += PullPage(listOf(PullChange("people", "ana", buildJsonObject { put("firstName", "Ana") }, seq = 5)), cursor = 5, hasMore = true)
        api.pages += PullPage(listOf(PullChange("people", "bob", null, deleted = true, seq = 6)), cursor = 6)
        cache.upsert(CachedDocumentEntity("people", "bob", "{}", SyncState.SYNCED.name, 1))
        val report = engine.pull()
        assertEquals(2, report.downloaded)
        val ana = cache.get("people", "ana")!!
        assertTrue(ana.payloadJson.contains("\"id\":\"ana\""), ana.payloadJson)
        assertEquals(SyncState.SYNCED.name, ana.syncState)
        assertNull(cache.get("people", "bob"))
        assertEquals(listOf(0L, 5L), api.pullSince)
        engine.pull()
        assertEquals(6L, api.pullSince.last())
    }

    @Test fun usesTheCollectionsOwnIdField() = runTest {
        val e = SyncEngine(api, cache, queue, idFieldByCollection = mapOf("sharedLocations" to "publisherPersonId"))
        api.pages += PullPage(listOf(PullChange("sharedLocations", "ana", buildJsonObject { put("lat", 1) }, seq = 1)), cursor = 1)
        e.pull()
        assertTrue(cache.get("sharedLocations", "ana")!!.payloadJson.contains("\"publisherPersonId\":\"ana\""))
    }

    @Test fun downloadNeverOverwritesAnUnsentLocalEdit() = runTest {
        queueSet("people", "juan", """{"id":"juan","firstName":"Local"}""")
        api.pages += PullPage(listOf(PullChange("people", "juan", buildJsonObject { put("firstName", "Server") }, seq = 9)), cursor = 9)
        engine.pull()
        assertTrue(cache.get("people", "juan")!!.payloadJson.contains("Local"))
    }

    @Test fun aRecordDeletedElsewhereIsNotBroughtBackByAStaleLocalEdit() = runTest {
        queueSet("people", "juan", """{"id":"juan","firstName":"Edited offline"}""")
        api.pages += PullPage(listOf(PullChange("people", "juan", null, deleted = true, seq = 12)), cursor = 12)
        engine.pull()
        assertNull(cache.get("people", "juan"), "the deletion is applied here too")
        val kept = queue.ops.single()
        assertTrue(kept.isPermanentFailure, "the edit is kept for attention, not thrown away")
        assertTrue(kept.lastError!!.contains("deleted on another device"))
        assertTrue(queue.getAllPending().isEmpty(), "and it is never uploaded again")
        engine.syncOnce()
        assertTrue(api.pushed.isEmpty(), "so nothing can recreate the deleted record")
    }

    // ---- one account's copy and download position per device ----

    @Test fun theFirstSignInOnlyRecordsTheOwnerAndRemovesNothing() = runTest {
        cache.upsert(CachedDocumentEntity("people", "juan", """{"id":"juan"}""", SyncState.SYNCED.name, 1))
        assertEquals(false, engine.claimCacheFor("sa"))
        assertTrue(cache.get("people", "juan") != null, "an update must never wipe what the device already holds")
        assertEquals(false, engine.claimCacheFor("sa"), "signing in again as the same person changes nothing")
    }

    @Test fun anotherAccountSigningInGetsAFreshCopyAndAFullDownload() = runTest {
        engine.claimCacheFor("publisher1")
        api.pages += PullPage(listOf(PullChange("people", "juan", buildJsonObject { put("firstName", "Juan") }, seq = 5)), cursor = 5)
        engine.pull()
        assertEquals(true, engine.claimCacheFor("sa"), "a different person than the last one")
        assertNull(cache.get("people", "juan"), "the previous account's downloaded copy is gone")
        api.pages += PullPage(cursor = 5)
        engine.pull()
        assertEquals(0L, api.pullSince.last(), "the download restarts from the beginning, so rows the first account could not read arrive")
    }

    @Test fun theOldAccountsUnsentChangesAreKeptButNeverSentAsTheNewAccount() = runTest {
        engine.claimCacheFor("publisher1")
        queueSet("deletedRecords", "r1", """{"id":"r1"}""")
        engine.claimCacheFor("sa")
        assertTrue(cache.get("deletedRecords", "r1") != null, "the unsent record itself stays")
        val kept = queue.ops.single()
        assertTrue(kept.isPermanentFailure && kept.lastError!!.startsWith("other-account"), "flagged for attention, visible under Sync Error")
        engine.syncOnce()
        assertTrue(api.pushed.isEmpty(), "nothing is uploaded with the new account's identity")
        queue.retryPermanentFailure(kept.id)
        engine.flushOutbox()
        assertEquals(1, api.pushed.size, "the person can still choose Retry")
    }

    @Test fun aResetDuringARunningDownloadIsNotLost() = runTest {
        // The sign-in saves the active congregation and resets the cursor while the first download (made before the server knew it) is still running.
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val slowApi = object : SyncApi by api {
            override suspend fun pull(since: Long, collections: List<String>?, limit: Int): PullPage {
                api.pullSince += since
                if (api.pullSince.size == 1) { gate.await(); return PullPage(cursor = 3800) }
                return PullPage(cursor = since)
            }
        }
        val e = SyncEngine(slowApi, cache, queue)
        val running = launch { e.pull() }
        kotlinx.coroutines.yield()
        val reset = launch { e.resetCursor() }
        kotlinx.coroutines.yield()
        gate.complete(Unit)
        running.join(); reset.join()
        e.pull()
        assertEquals(0L, api.pullSince.last(), "the next download starts from the beginning, so the rows hidden from the first one arrive")
    }

    @Test fun waitingForTheChangeFeedSaysWhetherToPull() = runTest {
        api.watchAnswer = WatchResult(listOf(WatchChange("people", 1, 0, listOf("ana"))), cursor = 20)
        assertEquals(true, engine.waitForChange(8))
        api.watchAnswer = WatchResult(emptyList(), cursor = 20)
        assertEquals(false, engine.waitForChange(8))
        api.watchAnswer = null
        assertNull(engine.waitForChange(8), "an older server without the feed: the caller falls back to timed rounds")
        api.down = true
        assertNull(engine.waitForChange(8), "a network problem is not a change")
    }
}
