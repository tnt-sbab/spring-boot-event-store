package se.sbab.eventsourcing.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.annotation.Commit
import org.springframework.transaction.annotation.Transactional
import se.sbab.demo.es.AccountId
import se.sbab.event.AccountOpenedEvent
import se.sbab.event.MoneyDepositedEvent
import se.sbab.eventsourcing.AggregateId
import se.sbab.eventsourcing.DomainState
import se.sbab.eventsourcing.command.DepositMoneyCommand
import se.sbab.eventsourcing.command.OpenAccountCommand
import se.sbab.eventsourcing.command.WithdrawMoneyCommand
import se.sbab.eventsourcing.commandhandler.DepositMoneyCommandHandler
import se.sbab.eventsourcing.commandhandler.OpenAccountCommandHandler
import se.sbab.eventsourcing.commandhandler.WithdrawMoneyCommandHandler
import se.sbab.eventsourcing.domain.Account
import se.sbab.eventsourcing.domain.AccountStatus
import se.sbab.eventsourcing.repository.DomainStateRepository
import se.sbab.eventsourcing.repository.EventRepository
import se.sbab.eventsourcing.repository.Revision
import java.time.Instant
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@SpringBootTest(
    properties = [
        "spring.kafka.properties.schema.registry.url=mock://localhost:8081", // mock:// prefix creates a mocked schema registry
        "spring.kafka.properties.auto.register.schemas=true",
        "spring.jpa.properties.hibernate.jdbc.batch_size=20",
        "event-store.payload-topic=account-events",
        "logging.level.org.hibernate.engine.jdbc.spi.SqlExceptionHelper=OFF",
        "logging.level.org.hibernate.engine.jdbc.batch.internal.AbstractBatchImpl=WARN",
    ],
)
class CommandServiceIT {
    @Autowired
    lateinit var eventRepository: EventRepository

    @Autowired
    lateinit var domainStateRepository: DomainStateRepository

    @Autowired
    lateinit var accountCommandService: CommandService<Account>

    @Autowired
    lateinit var eventStoreService: EventStoreService

    @BeforeEach
    fun init() {
        eventRepository.deleteAll()
    }

    @Test
    fun `Open account command should result in correct account state`() {
        val accountId = AccountId()
        val command = OpenAccountCommand(accountId)
        accountCommandService.apply(accountId) { state -> OpenAccountCommandHandler(state).handle(command) }
        val accountState = domainStateRepository.getById(accountId) as Account
        assertEquals(Account(accountId, 0, AccountStatus.ACTIVE), accountState)
    }

    @Test
    fun `Open account followed by a deposit and a withdraw should result in correct account state`() {
        val accountId = AccountId()
        accountCommandService.apply(accountId) { state ->
            OpenAccountCommandHandler(state).handle(OpenAccountCommand(accountId))
        }
        accountCommandService.apply(accountId) { state ->
            DepositMoneyCommandHandler(state).handle(DepositMoneyCommand(accountId, 1000))
        }
        accountCommandService.apply(accountId) { state ->
            WithdrawMoneyCommandHandler(state).handle(WithdrawMoneyCommand(accountId, 100))
        }
        val accountState = domainStateRepository.getById(accountId) as Account
        assertEquals(Account(accountId, 1000 - 100, AccountStatus.ACTIVE), accountState)
    }

    @Test
    @Transactional
    @Commit
    fun `Concurrent commands should result in retries and correct account state`() {
        val numberOfConcurrentDeposits = 20
        val depositAmount = 37
        val accountId = AccountId()
        accountCommandService.apply(accountId) { state ->
            OpenAccountCommandHandler(state).handle(OpenAccountCommand(accountId))
        }
        val executorService = Executors.newFixedThreadPool(10)
        repeat(numberOfConcurrentDeposits) {
            executorService.execute(AsyncDepositMoneyCommandHandler(accountCommandService, accountId, depositAmount))
        }
        executorService.shutdown()
        executorService.awaitTermination(5, TimeUnit.SECONDS)
        val accountState = domainStateRepository.getById(accountId) as Account
        assertEquals(Account(accountId, numberOfConcurrentDeposits * depositAmount, AccountStatus.ACTIVE), accountState)
    }

    @Test
    fun `A conflicting save should result in a retry that only reads the new events and projects the correct state`() {
        val accountId = AccountId()
        accountCommandService.apply(accountId) { state ->
            OpenAccountCommandHandler(state).handle(OpenAccountCommand(accountId))
        }
        accountCommandService.apply(accountId) { state ->
            DepositMoneyCommandHandler(state).handle(DepositMoneyCommand(accountId, 1000))
        }
        val recordingStore = RecordingEventStoreService(eventStoreService)
        val commandService = CommandServiceImpl<Account>(recordingStore)
        val seenStates = mutableListOf<Account?>()

        val event = commandService.apply(accountId) { state ->
            seenStates.add(state)
            if (seenStates.size == 1) {
                competingDeposit(accountId, 200) // Causes the save below to fail with a DataIntegrityViolationException
            }
            DepositMoneyCommandHandler(state).handle(DepositMoneyCommand(accountId, 10))
        }

        assertEquals(MoneyDepositedEvent::class, event::class)
        assertEquals(listOf(Account(accountId, 1000), Account(accountId, 1200)), seenStates)
        assertEquals(1, recordingStore.fullReads)
        assertEquals(listOf(Revision(2)), recordingStore.incrementalReadsFrom)
        val accountState = domainStateRepository.getById(accountId) as Account
        assertEquals(Account(accountId, 1210, AccountStatus.ACTIVE), accountState)
        assertEquals(4, eventStoreService.getRevision(accountId).value)
    }

    @Test
    fun `Several consecutive conflicts should project all events written by others`() {
        val accountId = AccountId()
        accountCommandService.apply(accountId) { state ->
            OpenAccountCommandHandler(state).handle(OpenAccountCommand(accountId))
        }
        val recordingStore = RecordingEventStoreService(eventStoreService)
        val commandService = CommandServiceImpl<Account>(recordingStore)
        val seenStates = mutableListOf<Account?>()

        commandService.applyList(accountId) { state ->
            seenStates.add(state)
            when (seenStates.size) {
                1 -> {
                    competingDeposit(accountId, 100)
                    competingDeposit(accountId, 200)
                }
                2 -> competingDeposit(accountId, 300)
            }
            listOf(
                DepositMoneyCommandHandler(state).handle(DepositMoneyCommand(accountId, 1)),
                DepositMoneyCommandHandler(state).handle(DepositMoneyCommand(accountId, 2)),
            )
        }

        assertEquals(listOf(Account(accountId, 0), Account(accountId, 300), Account(accountId, 600)), seenStates)
        assertEquals(1, recordingStore.fullReads)
        assertEquals(listOf(Revision(1), Revision(3)), recordingStore.incrementalReadsFrom)
        val accountState = domainStateRepository.getById(accountId) as Account
        assertEquals(Account(accountId, 603, AccountStatus.ACTIVE), accountState)
        assertEquals(6, eventStoreService.getRevision(accountId).value)
    }

    @Test
    fun `A conflict when creating a new aggregate should project the state from the first event`() {
        val accountId = AccountId()
        val recordingStore = RecordingEventStoreService(eventStoreService)
        val commandService = CommandServiceImpl<Account>(recordingStore)
        val seenStates = mutableListOf<Account?>()

        commandService.apply(accountId) { state ->
            seenStates.add(state)
            if (seenStates.size == 1) {
                eventStoreService.save(accountId, Revision(), listOf(AccountOpenedEvent(Instant.now(), accountId)))
            }
            if (state == null) {
                OpenAccountCommandHandler(state).handle(OpenAccountCommand(accountId))
            } else {
                DepositMoneyCommandHandler(state).handle(DepositMoneyCommand(accountId, 50))
            }
        }

        assertEquals(listOf(null, Account(accountId, 0)), seenStates)
        assertNull(seenStates.first())
        assertEquals(listOf(Revision()), recordingStore.incrementalReadsFrom)
        val accountState = domainStateRepository.getById(accountId) as Account
        assertEquals(Account(accountId, 50, AccountStatus.ACTIVE), accountState)
    }

    private fun competingDeposit(accountId: AccountId, amount: Int) {
        eventStoreService.save(
            id = accountId,
            updatedFrom = eventStoreService.getRevision(accountId),
            events = listOf(MoneyDepositedEvent(Instant.now(), accountId, amount)),
        )
    }

    private class RecordingEventStoreService(private val delegate: EventStoreService) : EventStoreService by delegate {
        var fullReads = 0
        val incrementalReadsFrom = mutableListOf<Revision>()

        override fun getState(id: AggregateId): Pair<Revision, DomainState?> {
            fullReads++
            return delegate.getState(id)
        }

        override fun getState(id: AggregateId, revision: Revision, state: DomainState?): Pair<Revision, DomainState?> {
            incrementalReadsFrom.add(revision)
            return delegate.getState(id, revision, state)
        }
    }

    class AsyncDepositMoneyCommandHandler(
        private val accountCommandService: CommandService<Account>,
        private val accountId: AccountId,
        private val amount: Int,
    ) : Runnable {
        override fun run() {
            accountCommandService.apply(accountId) { state ->
                DepositMoneyCommandHandler(state).handle(DepositMoneyCommand(accountId, amount))
            }
        }
    }
}
