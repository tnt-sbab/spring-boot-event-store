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

package se.sbab.eventsourcing.partition

import org.slf4j.LoggerFactory
import org.springframework.beans.factory.SmartInitializingSingleton
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.stereotype.Component
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import se.sbab.eventsourcing.EventStoreProperties
import se.sbab.eventsourcing.repository.EventIdSequence
import se.sbab.eventsourcing.repository.EventRepository
import se.sbab.eventsourcing.repository.SequenceEntity
import se.sbab.eventsourcing.repository.SequenceRepository

/**
 * Makes sure that the SEQUENCES table has exactly one sequence per configured partition, named by [EventIdSequence],
 * when the application starts.
 *
 * The partitions are created the first time the application is started, while the event store is still empty. Since the
 * partition of an aggregate depends on the number of partitions, the number can not be changed once events are stored.
 * The application refuses to start if the configuration does not match the partitions of a populated event store, to
 * avoid that new events of an aggregate end up in another partition than its old events.
 *
 * The Liquibase changelog creates the sequence of partition 0, which is what an event store created before partitions
 * were introduced has. It is therefore compatible with the default of one partition.
 */
@Component
class PartitionInitializer(
    private val properties: EventStoreProperties,
    private val sequenceRepository: SequenceRepository,
    private val eventRepository: EventRepository,
    transactionManager: PlatformTransactionManager,
) : SmartInitializingSingleton {
    private val logger = LoggerFactory.getLogger(javaClass)
    private val transactionTemplate = TransactionTemplate(transactionManager)

    override fun afterSingletonsInstantiated() {
        try {
            transactionTemplate.executeWithoutResult { verifyOrCreatePartitions() }
        } catch (_: DataIntegrityViolationException) {
            logger.info("Another instance created the partitions at the same time. Verifying the result.")
            transactionTemplate.executeWithoutResult { verifyOrCreatePartitions() }
        }
    }

    private fun verifyOrCreatePartitions() {
        val configured = (0 until properties.partitions).map(EventIdSequence::nameOf).toSet()
        val existing = sequenceRepository.findAll().map { it.name }.filter(EventIdSequence::isEventIdSequence).toSet()
        if (existing == configured) {
            logger.info("The event store has {} partition(s)", configured.size)
            return
        }
        check(!eventRepository.existsBy()) {
            "The event store contains events in ${existing.size} partition(s), but event-store.partitions is " +
                "${configured.size}. The number of partitions can not be changed when events are stored without a " +
                "manual migration of the partition_id of the EVENTS table and of the sequences in the SEQUENCES table."
        }
        logger.info("Setting the number of partitions of the empty event store to {}", configured.size)
        sequenceRepository.deleteAllById(existing - configured)
        (configured - existing).forEach { sequenceRepository.save(SequenceEntity(name = it, lastUsedSeqNum = 0)) }
    }
}
