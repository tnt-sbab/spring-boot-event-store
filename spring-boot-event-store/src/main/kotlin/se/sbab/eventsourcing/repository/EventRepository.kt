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

package se.sbab.eventsourcing.repository

import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.CrudRepository
import java.time.Instant
import java.util.UUID

interface EventRepository : CrudRepository<EventEntity, EventId> {
    fun existsBy(): Boolean

    fun findAllByAggregateIdOrderByRevision(aggregateId: UUID): List<EventEntity>

    @Query("select e from EVENTS e where e.aggregateId = :aggregateId and e.revision > :revision order by e.revision")
    fun findAllByAggregateIdAndRevisionGreaterThan(aggregateId: UUID, revision: Revision): List<EventEntity>

    @Query("select coalesce(cast(max(revision) as int), 0) from EVENTS where aggregateId = :aggregateId")
    fun findRevisionForAggregateId(aggregateId: UUID): Revision

    @Query("select distinct aggregateId from EVENTS")
    fun findAllAggregateIds(): List<UUID>

    @Query("select distinct aggregateId from EVENTS where occurredAt >= :occurredAt")
    fun findAggregateIdsByOccurredAtAfter(occurredAt: Instant): List<UUID>

    @Query("select distinct aggregateId from EVENTS where occurredAt <= :occurredAt")
    fun findAggregateIdsByOccurredAtBefore(occurredAt: Instant): List<UUID>
}
