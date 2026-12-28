package se.sbab.eventsourcing.partition

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import se.sbab.demo.es.AccountId
import se.sbab.event.AccountOpenedEvent
import se.sbab.event.MoneyDepositedEvent
import se.sbab.eventsourcing.repository.EventRepository
import se.sbab.eventsourcing.repository.SequenceRepository
import se.sbab.eventsourcing.service.EventStoreService
import java.time.Instant
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@SpringBootTest(
    properties = [
        "spring.kafka.properties.schema.registry.url=mock://localhost:8081", // mock:// prefix creates a mocked schema registry
        "spring.kafka.properties.auto.register.schemas=true",
        "event-store.payload-topic=account-events",
        "event-store.partitions=4",
    ],
)
class PartitionedEventStoreIT {
    @Autowired
    lateinit var eventStoreService: EventStoreService

    @Autowired
    lateinit var eventRepository: EventRepository

    @Autowired
    lateinit var sequenceRepository: SequenceRepository

    @Autowired
    lateinit var partitionResolver: PartitionResolver

    private val now = Instant.now()

    @BeforeEach
    fun init() {
        eventRepository.deleteAll()
    }

    @Test
    fun `sequences should be created for all configured partitions when the application starts`() {
        assertEquals(4, partitionResolver.numberOfPartitions)
        assertEquals(listOf("EVENTID_0", "EVENTID_1", "EVENTID_2", "EVENTID_3"), sequenceNames())
    }

    @Test
    fun `events should be stored in the partition of the aggregate id`() {
        val accountIds = List(100) { AccountId() }
        accountIds.forEach { openAccount(it) }

        accountIds.forEach { accountId ->
            val events = eventRepository.findAllByAggregateIdOrderByRevision(accountId.get())
            assertEquals(1, events.size)
            assertEquals(partitionResolver.partitionFor(accountId.get()), events.single().partitionId)
        }
        assertEquals(setOf(0, 1, 2, 3), eventRepository.findAll().map { it.partitionId }.toSet())
    }

    @Test
    fun `all events of an aggregate should be stored in the same partition`() {
        val accountId = AccountId()
        openAccount(accountId)
        repeat(5) {
            eventStoreService.save(id = accountId, updatedFrom = eventStoreService.getRevision(accountId), events = listOf(deposit(accountId)))
        }
        val events = eventRepository.findAllByAggregateIdOrderByRevision(accountId.get())
        assertEquals(6, events.size)
        assertEquals(1, events.map { it.partitionId }.toSet().size)
        assertEquals(eventStoreService.getRevision(accountId), events.last().revision)
    }

    @Test
    fun `concurrent writes to different partitions should get unique and consecutive ids within each partition`() {
        val accountIds = List(100) { AccountId() }
        val executorService = Executors.newFixedThreadPool(8)
        val futures = accountIds.map { accountId ->
            executorService.submit {
                val events = listOf(AccountOpenedEvent(now, accountId), deposit(accountId), deposit(accountId))
                eventStoreService.save(id = accountId, events = events)
            }
        }
        futures.forEach { it.get(30, TimeUnit.SECONDS) }
        executorService.shutdown()

        val eventsByPartition = eventRepository.findAll().groupBy { it.partitionId }
        assertEquals(setOf(0, 1, 2, 3), eventsByPartition.keys)
        assertEquals(accountIds.size * 3, eventsByPartition.values.sumOf { it.size })
        eventsByPartition.forEach { (partitionId, events) ->
            val ids = events.map { it.id }.sorted()
            assertEquals((ids.first()..ids.last()).toList(), ids, "Ids of partition $partitionId")
        }
    }

    private fun sequenceNames() = sequenceRepository.findAll().map { it.name }.sorted()

    private fun openAccount(accountId: AccountId) =
        eventStoreService.save(id = accountId, events = listOf(AccountOpenedEvent(now, accountId)))

    private fun deposit(accountId: AccountId) = MoneyDepositedEvent(now, accountId, 100)
}
