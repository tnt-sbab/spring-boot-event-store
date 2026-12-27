package se.sbab.eventsourcing.snapshot

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.cache.CacheManager
import se.sbab.demo.es.AccountId
import se.sbab.event.AccountOpenedEvent
import se.sbab.event.MoneyDepositedEvent
import se.sbab.eventsourcing.command.DepositMoneyCommand
import se.sbab.eventsourcing.command.OpenAccountCommand
import se.sbab.eventsourcing.commandhandler.DepositMoneyCommandHandler
import se.sbab.eventsourcing.commandhandler.OpenAccountCommandHandler
import se.sbab.eventsourcing.domain.Account
import se.sbab.eventsourcing.domain.AccountStatus
import se.sbab.eventsourcing.repository.Revision
import se.sbab.eventsourcing.service.CommandService
import se.sbab.eventsourcing.service.EventStoreService
import java.time.Instant

@SpringBootTest(
    properties = [
        "spring.kafka.properties.schema.registry.url=mock://localhost:8081", // mock:// prefix creates a mocked schema registry
        "spring.kafka.properties.auto.register.schemas=true",
        "event-store.payload-topic=account-events",
        "event-store.snapshot.enabled=true",
        "event-store.snapshot.every-n-revisions=3",
        "event-store.snapshot.projection-time-threshold=0",
    ],
)
class SnapshotIT {
    @Autowired
    lateinit var eventStoreService: EventStoreService

    @Autowired
    lateinit var accountCommandService: CommandService<Account>

    @Autowired
    lateinit var cacheManager: CacheManager

    private val now = Instant.now()

    private fun cachedJson(id: AccountId) =
        cacheManager.getCache("event-store-snapshots")!!.get(id.toString(), String::class.java)

    private fun open(id: AccountId) {
        eventStoreService.save(id, Revision(), listOf(AccountOpenedEvent(now, id)))
    }

    private fun deposit(id: AccountId, amount: Int) {
        eventStoreService.save(id, eventStoreService.getRevision(id), listOf(MoneyDepositedEvent(now, id, amount)))
    }

    @Test
    fun `A snapshot is stored once the configured number of events has been projected`() {
        val id = AccountId()
        open(id)
        deposit(id, 100)
        eventStoreService.getState(id)
        assertNull(cachedJson(id))

        deposit(id, 100)
        val (revision, state) = eventStoreService.getState(id)

        assertEquals(3, revision.value)
        assertEquals(Account(id, 200, AccountStatus.ACTIVE), state)
        assertNotNull(cachedJson(id))
    }

    @Test
    fun `The state is projected from the snapshot and the events written after it`() {
        val id = AccountId()
        open(id)
        deposit(id, 100)
        deposit(id, 100)
        eventStoreService.getState(id) // Stores a snapshot at revision 3
        // Modify the snapshot to prove that it is used as the starting point instead of the first event
        val json = cachedJson(id)!!
        cacheManager.getCache("event-store-snapshots")!!.put(id.toString(), json.replace("\"balance\":200", "\"balance\":1000"))
        deposit(id, 5)

        val (revision, state) = eventStoreService.getState(id)

        assertEquals(4, revision.value)
        assertEquals(Account(id, 1005, AccountStatus.ACTIVE), state)
    }

    @Test
    fun `The state is rebuilt from the events when the snapshot does not match the aggregate class`() {
        val id = AccountId()
        open(id)
        deposit(id, 100)
        deposit(id, 100)
        eventStoreService.getState(id)
        val signature = SnapshotSignature.of(Account::class.java)
        val json = cachedJson(id)!!.replace(signature, "old-signature").replace("\"balance\":200", "\"balance\":1000")
        cacheManager.getCache("event-store-snapshots")!!.put(id.toString(), json)

        val (revision, state) = eventStoreService.getState(id)

        assertEquals(3, revision.value)
        assertEquals(Account(id, 200, AccountStatus.ACTIVE), state)
        assertEquals(signature, Regex("\"signature\":\"([0-9a-f]+)\"").find(cachedJson(id)!!)!!.groupValues[1])
    }

    @Test
    fun `Commands give the correct state when snapshots are used`() {
        val id = AccountId()
        accountCommandService.apply(id) { state -> OpenAccountCommandHandler(state).handle(OpenAccountCommand(id)) }
        repeat(8) {
            accountCommandService.apply(id) { state ->
                DepositMoneyCommandHandler(state).handle(DepositMoneyCommand(id, 10))
            }
        }

        val (revision, state) = eventStoreService.getState(id)

        assertEquals(9, revision.value)
        assertEquals(Account(id, 80, AccountStatus.ACTIVE), state)
        assertNotNull(cachedJson(id))
    }
}
