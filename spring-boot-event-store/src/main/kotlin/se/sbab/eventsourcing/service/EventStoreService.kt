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

package se.sbab.eventsourcing.service

import io.micrometer.core.annotation.Timed
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.web.context.request.RequestContextHolder
import org.springframework.web.context.request.ServletRequestAttributes
import se.sbab.eventsourcing.AggregateId
import se.sbab.eventsourcing.DomainState
import se.sbab.eventsourcing.Event
import se.sbab.eventsourcing.partition.PartitionResolver
import se.sbab.eventsourcing.repository.EventEntity
import se.sbab.eventsourcing.repository.EventRepository
import se.sbab.eventsourcing.repository.Revision
import se.sbab.eventsourcing.snapshot.SnapshotService
import java.time.Duration
import java.util.UUID

interface EventStoreService {
    fun save(id: AggregateId, updatedFrom: Revision = Revision(), events: List<Event>)

    fun getState(id: AggregateId): Pair<Revision, DomainState?>

    /**
     * Brings [state], known to be at [revision], up to date by projecting only the events with a higher revision.
     */
    fun getState(id: AggregateId, revision: Revision, state: DomainState?): Pair<Revision, DomainState?>

    fun getRevision(id: AggregateId): Revision
}

@Service
class EventStoreServiceImpl(
    private val repository: EventRepository,
    private val projector: DomainStateProjector,
    private val serDeService: SerDeService,
    private val eventRepositoryService: EventRepositoryService,
    private val partitionResolver: PartitionResolver,
    private val snapshotService: SnapshotService? = null,
) : EventStoreService {
    private val logger = LoggerFactory.getLogger(javaClass) // TEMP

    companion object {
        const val REVISION_HEADER_NAME = "revision"
        const val AGGREGATE_ID_HEADER_NAME = "aggregate-id"
    }

    @Timed(value = "event_store_save_aggregate", percentiles = [0.1, 0.5, 0.75, 0.9, 0.95, 0.99])
    override fun save(id: AggregateId, updatedFrom: Revision, events: List<Event>) {
        var revision = updatedFrom
        val entities = events.map { event ->
            val eventEntity = convert(id.get(), revision, event)
            revision = revision.next()
            eventEntity
        }
        eventRepositoryService.saveAll(events, entities)
        addResponseHeaders(id.get(), revision)
    }

    @Timed(value = "event_store_read_aggregate", percentiles = [0.1, 0.5, 0.75, 0.9, 0.95, 0.99])
    override fun getState(id: AggregateId): Pair<Revision, DomainState?> {
        val snapshot = snapshotService?.load(id)
        if (snapshotService != null && snapshot == null) logger.debug("No snapshot of {}, reading all events", id)
        val startRevision = snapshot?.revision ?: Revision()
        val startedAt = System.nanoTime()
        val result = getState(id, startRevision, snapshot?.state)
        val (revision, state) = result
        if (snapshotService != null && state != null && revision != startRevision) {
            val projectionTime = Duration.ofNanos(System.nanoTime() - startedAt)
            snapshotService.storeIfNeeded(id, startRevision, revision, state, projectionTime)
        }
        return result
    }

    @Timed(value = "event_store_read_aggregate", percentiles = [0.1, 0.5, 0.75, 0.9, 0.95, 0.99])
    override fun getState(id: AggregateId, revision: Revision, state: DomainState?): Pair<Revision, DomainState?> {
        val newEventEntities = repository.findAllByAggregateIdAndRevisionGreaterThan(id.get(), revision)
        if (newEventEntities.isEmpty()) {
            return Pair(revision, state)
        }
        val events = serDeService.deserialize(newEventEntities)
        return Pair(getRevision(newEventEntities), projector.currentState(state, events))
    }

    override fun getRevision(id: AggregateId): Revision = repository.findRevisionForAggregateId(id.get())

    private fun getRevision(events: List<EventEntity>) = events.last().revision

    private fun convert(aggregateId: UUID, updatedFrom: Revision, event: Event) = EventEntity(
        partitionId = partitionResolver.partitionFor(aggregateId),
        aggregateId = aggregateId,
        revision = updatedFrom.next(),
        payload = serDeService.serialize(event),
    )

    private fun addResponseHeaders(aggregateId: UUID, revision: Revision) {
        (RequestContextHolder.getRequestAttributes() as? ServletRequestAttributes)?.response?.let { response ->
            response.setHeader(AGGREGATE_ID_HEADER_NAME, aggregateId.toString())
            response.setIntHeader(REVISION_HEADER_NAME, revision.value)
        }
    }
}
