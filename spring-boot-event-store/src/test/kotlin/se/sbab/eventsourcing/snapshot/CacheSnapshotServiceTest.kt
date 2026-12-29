package se.sbab.eventsourcing.snapshot

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.cache.concurrent.ConcurrentMapCache
import org.springframework.cache.concurrent.ConcurrentMapCacheManager
import org.springframework.cache.support.SimpleCacheManager
import se.sbab.demo.es.AccountId
import se.sbab.eventsourcing.DomainState
import se.sbab.eventsourcing.Event
import se.sbab.eventsourcing.domain.Account
import se.sbab.eventsourcing.domain.AccountStatus
import se.sbab.eventsourcing.repository.Revision
import java.time.Duration

class CacheSnapshotServiceTest {
    private class NotSnapshottable(val value: Int = 0) : DomainState {
        override fun onEvent(event: Event) = this
    }

    @Snapshottable(everyNRevisions = 2)
    data class EveryTwoRevisions(val value: Int = 0) : DomainState {
        override fun onEvent(event: Event) = this
    }

    @Snapshottable(everyNRevisions = 0)
    data class NeverByRevisions(val value: Int = 0) : DomainState {
        override fun onEvent(event: Event) = this
    }

    @Snapshottable(projectionTimeThresholdMs = 50)
    data class SlowProjection(val value: Int = 0) : DomainState {
        override fun onEvent(event: Event) = this
    }

    private class FlakyCache(var failReads: Boolean = false, var failWrites: Boolean = false, var failEvictions: Boolean = false) :
        ConcurrentMapCache("snapshots") {
        var evictions = 0

        override fun <T : Any> get(key: Any, type: Class<T>?): T? {
            check(!failReads) { "Cache is unavailable" }
            return super.get(key, type)
        }

        override fun put(key: Any, value: Any?) {
            check(!failWrites) { "Cache is unavailable" }
            super.put(key, value)
        }

        override fun evict(key: Any) {
            evictions++
            check(!failEvictions) { "Cache is unavailable" }
            super.evict(key)
        }
    }

    private val cacheName = "snapshots"
    private val cacheManager = ConcurrentMapCacheManager(cacheName)
    private val aggregateId = AccountId()
    private val account = Account(aggregateId, 500, AccountStatus.CLOSED)

    private fun service(
        everyNRevisions: Int = 3,
        threshold: Duration = Duration.ZERO,
    ) = CacheSnapshotService(cacheManager, SnapshotProperties(true, cacheName, everyNRevisions, threshold))

    private fun cachedJson() = cacheManager.getCache(cacheName)!!.get(aggregateId.toString(), String::class.java)

    @BeforeEach
    fun clear() {
        cacheManager.getCache(cacheName)!!.clear()
    }

    @Test
    fun `A stored snapshot is loaded with the same revision and state`() {
        service().storeIfNeeded(aggregateId, Revision(0), Revision(3), account, Duration.ZERO)
        val snapshot = service().load(aggregateId)
        assertEquals(Snapshot(Revision(3), account), snapshot)
    }

    @Test
    fun `No snapshot is stored before the revision interval has passed`() {
        service().storeIfNeeded(aggregateId, Revision(0), Revision(2), account, Duration.ZERO)
        assertNull(cachedJson())
    }

    @Test
    fun `The interval is counted from the revision of the previous snapshot`() {
        service().storeIfNeeded(aggregateId, Revision(3), Revision(5), account, Duration.ZERO)
        assertNull(cachedJson())
        service().storeIfNeeded(aggregateId, Revision(3), Revision(6), account, Duration.ZERO)
        assertNotNull(cachedJson())
    }

    @Test
    fun `A snapshot is stored when the projection time exceeds the threshold`() {
        val service = service(everyNRevisions = 0, threshold = Duration.ofMillis(100))
        service.storeIfNeeded(aggregateId, Revision(0), Revision(1), account, Duration.ofMillis(99))
        assertNull(cachedJson())
        service.storeIfNeeded(aggregateId, Revision(0), Revision(1), account, Duration.ofMillis(100))
        assertNotNull(cachedJson())
    }

    @Test
    fun `Nothing is stored when both criteria are disabled`() {
        val service = service(everyNRevisions = 0, threshold = Duration.ZERO)
        service.storeIfNeeded(aggregateId, Revision(0), Revision(1000), account, Duration.ofHours(1))
        assertNull(cachedJson())
    }

    @Test
    fun `A state class without the Snapshottable annotation is never stored`() {
        service().storeIfNeeded(aggregateId, Revision(0), Revision(10), NotSnapshottable(), Duration.ZERO)
        assertNull(cachedJson())
    }

    @Test
    fun `A snapshot with a different signature is ignored and evicted`() {
        service().storeIfNeeded(aggregateId, Revision(0), Revision(3), account, Duration.ZERO)
        val signature = SnapshotSignature.of(Account::class.java)
        cacheManager.getCache(cacheName)!!.put(aggregateId.toString(), cachedJson()!!.replace(signature, "old-signature"))

        assertNull(service().load(aggregateId))
        assertNull(cachedJson())
    }

    @Test
    fun `A snapshot of a class that no longer exists is ignored and evicted`() {
        service().storeIfNeeded(aggregateId, Revision(0), Revision(3), account, Duration.ZERO)
        val className = Account::class.java.name
        cacheManager.getCache(cacheName)!!.put(aggregateId.toString(), cachedJson()!!.replace(className, "se.sbab.Missing"))

        assertNull(service().load(aggregateId))
        assertNull(cachedJson())
    }

    @Test
    fun `A snapshot that is not valid JSON is ignored and evicted`() {
        cacheManager.getCache(cacheName)!!.put(aggregateId.toString(), "not json")

        assertNull(service().load(aggregateId))
        assertNull(cachedJson())
    }

    @Test
    fun `Loading a missing snapshot returns null`() {
        assertNull(service().load(aggregateId))
    }

    @Test
    fun `The annotation can lower the revision interval set in the properties`() {
        service(everyNRevisions = 3).storeIfNeeded(aggregateId, Revision(0), Revision(2), EveryTwoRevisions(), Duration.ZERO)
        assertEquals(Snapshot(Revision(2), EveryTwoRevisions()), service().load(aggregateId))
    }

    @Test
    fun `The annotation can disable the revision interval set in the properties`() {
        service(everyNRevisions = 3).storeIfNeeded(aggregateId, Revision(0), Revision(10), NeverByRevisions(), Duration.ZERO)
        assertNull(cachedJson())
    }

    @Test
    fun `The annotation can set a projection time threshold when none is set in the properties`() {
        val service = service(everyNRevisions = 0, threshold = Duration.ZERO)
        service.storeIfNeeded(aggregateId, Revision(0), Revision(1), SlowProjection(), Duration.ofMillis(49))
        assertNull(cachedJson())
        service.storeIfNeeded(aggregateId, Revision(0), Revision(1), SlowProjection(), Duration.ofMillis(50))
        assertNotNull(cachedJson())
    }

    @Test
    fun `The annotation threshold replaces the threshold in the properties`() {
        val service = service(everyNRevisions = 0, threshold = Duration.ofMillis(1000))
        service.storeIfNeeded(aggregateId, Revision(0), Revision(1), SlowProjection(), Duration.ofMillis(50))
        assertNotNull(cachedJson())
    }

    private fun flakyService(cache: FlakyCache) = CacheSnapshotService(
        SimpleCacheManager().apply {
            setCaches(listOf(cache))
            initializeCaches()
        },
        SnapshotProperties(true, cacheName, 3, Duration.ZERO),
    )

    @Test
    fun `Loading returns null when the cache cannot be read`() {
        val cache = FlakyCache()
        val service = flakyService(cache)
        service.storeIfNeeded(aggregateId, Revision(0), Revision(3), account, Duration.ZERO)

        cache.failReads = true
        assertNull(service.load(aggregateId))
    }

    @Test
    fun `Storing does not fail when the cache cannot be written`() {
        val cache = FlakyCache(failWrites = true)
        flakyService(cache).storeIfNeeded(aggregateId, Revision(0), Revision(3), account, Duration.ZERO)
        assertNull(cache.get(aggregateId.toString()))
    }

    @Test
    fun `Loading returns null when an obsolete snapshot cannot be evicted`() {
        val cache = FlakyCache(failEvictions = true)
        cache.put(aggregateId.toString(), "not json")

        assertNull(flakyService(cache).load(aggregateId))
        assertTrue(cache.evictions > 0)
    }
}
