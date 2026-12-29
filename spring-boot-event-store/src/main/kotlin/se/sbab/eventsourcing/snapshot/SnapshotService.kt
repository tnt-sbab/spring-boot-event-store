/**
 * Copyright 2024 SBAB Bank AB
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package se.sbab.eventsourcing.snapshot

import org.slf4j.LoggerFactory
import org.springframework.cache.Cache
import org.springframework.cache.CacheManager
import se.sbab.eventsourcing.AggregateId
import se.sbab.eventsourcing.DomainState
import se.sbab.eventsourcing.repository.Revision
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.KotlinModule
import java.time.Duration

/**
 * The state of an aggregate as it was after the event with the given [revision].
 */
data class Snapshot(val revision: Revision, val state: DomainState)

interface SnapshotService {
    /**
     * Returns the cached snapshot, or null if there is none or if it was written by code with a different
     * structure of the aggregate class.
     */
    fun load(id: AggregateId): Snapshot?

    /**
     * Stores [state] (which includes the events up to [toRevision]) if the configured limits are exceeded.
     * @param fromRevision the revision the projection started from, zero if it started from the first event
     * @param projectionTime the time it took to read and project the events
     */
    fun storeIfNeeded(
        id: AggregateId,
        fromRevision: Revision,
        toRevision: Revision,
        state: DomainState,
        projectionTime: Duration,
    )
}

/**
 * Keeps the snapshots in a Spring cache. Each value is a self-contained JSON string, which works with every cache
 * provider, local or distributed, without requiring the aggregate to be [java.io.Serializable].
 */
class CacheSnapshotService(
    cacheManager: CacheManager,
    private val properties: SnapshotProperties,
) : SnapshotService {
    private val logger = LoggerFactory.getLogger(javaClass)
    private val mapper = JsonMapper.builder().addModule(KotlinModule.Builder().build()).build()
    private val cache: Cache = requireNotNull(cacheManager.getCache(properties.cacheName)) {
        "Snapshots are enabled but the cache '${properties.cacheName}' is not available. " +
            "Add it to spring.cache.cache-names or set event-store.snapshot.cache-name."
    }

    private data class Envelope(
        val aggregateClass: String,
        val signature: String,
        val revision: Int,
        val state: JsonNode,
    )

    // Snapshots are an optimization, so a failing cache must never fail the caller. All cache access is best-effort.
    override fun load(id: AggregateId): Snapshot? {
        val key = id.get().toString()
        val json = try {
            cache.get(key, String::class.java)
        } catch (e: Exception) {
            logger.warn("Could not read the snapshot of {} from the cache. The state will be rebuilt from the events.", id, e)
            return null
        } ?: return null
        return try {
            val envelope = mapper.readValue(json, Envelope::class.java)
            val type = Class.forName(envelope.aggregateClass, true, Thread.currentThread().contextClassLoader)
            if (!isSnapshottable(type) || SnapshotSignature.of(type) != envelope.signature) {
                logger.debug("Ignoring snapshot of {} since the aggregate class has changed", id)
                evictQuietly(id, key)
                return null
            }
            logger.debug("Snapshot of {} fetched from cache at revision {}", id, envelope.revision)
            Snapshot(Revision(envelope.revision), mapper.treeToValue(envelope.state, type) as DomainState)
        } catch (e: Exception) {
            logger.warn("Could not read the snapshot of {}. The state will be rebuilt from the events.", id, e)
            evictQuietly(id, key)
            null
        }
    }

    override fun storeIfNeeded(
        id: AggregateId,
        fromRevision: Revision,
        toRevision: Revision,
        state: DomainState,
        projectionTime: Duration,
    ) {
        val type = state::class.java
        if (!isSnapshottable(type)) return
        val due = isSnapshotDue(type, fromRevision, toRevision, projectionTime)
        logger.debug(
            "Snapshot of {} due={} (revisions {}..{}, projection time {} ms)",
            id,
            due,
            fromRevision,
            toRevision,
            projectionTime.toMillis(),
        )
        if (!due) return
        try {
            val envelope = Envelope(type.name, SnapshotSignature.of(type), toRevision.value, mapper.valueToTree(state))
            cache.put(id.get().toString(), mapper.writeValueAsString(envelope))
        } catch (e: Exception) {
            logger.warn("Could not store a snapshot of {}.", id, e)
        }
    }

    private fun evictQuietly(id: AggregateId, key: String) {
        try {
            cache.evict(key)
        } catch (e: Exception) {
            logger.warn("Could not evict the snapshot of {} from the cache.", id, e)
        }
    }

    private fun isSnapshotDue(type: Class<*>, fromRevision: Revision, toRevision: Revision, projectionTime: Duration): Boolean {
        val annotation = type.getAnnotation(Snapshottable::class.java)
        val everyNRevisions = annotation.everyNRevisions.takeIf { it >= 0 } ?: properties.everyNRevisions
        val threshold = annotation.projectionTimeThresholdMs.takeIf { it >= 0 }?.let(Duration::ofMillis)
            ?: properties.projectionTimeThreshold
        return (everyNRevisions > 0 && toRevision.value - fromRevision.value >= everyNRevisions) ||
            (!threshold.isZero && !threshold.isNegative && projectionTime >= threshold)
    }

    private fun isSnapshottable(type: Class<*>) =
        DomainState::class.java.isAssignableFrom(type) && type.isAnnotationPresent(Snapshottable::class.java)
}
