package se.sbab.eventsourcing.partition

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.test.context.junit.jupiter.SpringExtension
import org.springframework.transaction.PlatformTransactionManager
import se.sbab.eventsourcing.EventStoreProperties
import se.sbab.eventsourcing.repository.EventEntity
import se.sbab.eventsourcing.repository.EventRepository
import se.sbab.eventsourcing.repository.Revision
import se.sbab.eventsourcing.repository.SequenceEntity
import se.sbab.eventsourcing.repository.SequenceRepository
import java.util.UUID

// The tests run in a transaction that is rolled back, which also reverts the changes made by the initializer
@ExtendWith(SpringExtension::class)
@DataJpaTest
class PartitionInitializerTest {
    @Autowired
    lateinit var sequenceRepository: SequenceRepository

    @Autowired
    lateinit var eventRepository: EventRepository

    @Autowired
    lateinit var transactionManager: PlatformTransactionManager

    @Test
    fun `the Liquibase changelog creates the sequence of partition 0`() {
        assertEquals(listOf("EVENTID_0"), sequenceNames())
    }

    @Test
    fun `default number of partitions should keep the existing sequence of a populated event store`() {
        sequenceRepository.save(SequenceEntity("EVENTID_0", 1234))
        storeEvent()
        initializer(EventStoreProperties()).afterSingletonsInstantiated()
        assertEquals(listOf("EVENTID_0"), sequenceNames())
        assertEquals(1234, sequenceRepository.findById("EVENTID_0").get().lastUsedSeqNum)
    }

    @Test
    fun `sequences for all partitions should be created in an empty event store`() {
        sequenceRepository.save(SequenceEntity("EVENTID_0", 7))
        initializer(EventStoreProperties(4)).afterSingletonsInstantiated()
        assertEquals(listOf("EVENTID_0", "EVENTID_1", "EVENTID_2", "EVENTID_3"), sequenceNames())
        assertEquals(7, sequenceRepository.findById("EVENTID_0").get().lastUsedSeqNum)
        assertEquals(0, sequenceRepository.findById("EVENTID_3").get().lastUsedSeqNum)
    }

    @Test
    fun `sequences of partitions that are no longer configured should be removed from an empty event store`() {
        initializer(EventStoreProperties(4)).afterSingletonsInstantiated()
        initializer(EventStoreProperties(2)).afterSingletonsInstantiated()
        assertEquals(listOf("EVENTID_0", "EVENTID_1"), sequenceNames())
    }

    @Test
    fun `changing the number of partitions of a populated event store should fail`() {
        storeEvent()
        val exception = assertThrows<IllegalStateException> {
            initializer(EventStoreProperties(4)).afterSingletonsInstantiated()
        }
        assertEquals(
            "The event store contains events in 1 partition(s), but event-store.partitions is 4. The number of " +
                "partitions can not be changed when events are stored without a manual migration of the partition_id " +
                "of the EVENTS table and of the sequences in the SEQUENCES table.",
            exception.message,
        )
        assertEquals(listOf("EVENTID_0"), sequenceNames())
    }

    private fun sequenceNames() = sequenceRepository.findAll().map { it.name }.sorted()

    private fun initializer(properties: EventStoreProperties) =
        PartitionInitializer(properties, sequenceRepository, eventRepository, transactionManager)

    private fun storeEvent() {
        eventRepository.save(
            EventEntity(id = 1, partitionId = 0, aggregateId = UUID.randomUUID(), revision = Revision(1), payload = ByteArray(0)),
        )
    }
}
