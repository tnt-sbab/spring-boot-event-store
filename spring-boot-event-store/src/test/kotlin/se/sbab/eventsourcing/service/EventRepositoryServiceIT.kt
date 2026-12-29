package se.sbab.eventsourcing.service

import org.hibernate.resource.jdbc.spi.StatementInspector
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import se.sbab.demo.es.AccountId
import se.sbab.event.AccountOpenedEvent
import se.sbab.event.MoneyDepositedEvent
import se.sbab.eventsourcing.repository.Revision
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList

@SpringBootTest(
    properties = [
        "spring.kafka.properties.schema.registry.url=mock://localhost:8081", // mock:// prefix creates a mocked schema registry
        "spring.kafka.properties.auto.register.schemas=true",
        "event-store.payload-topic=account-events",
        "spring.jpa.properties.hibernate.session_factory.statement_inspector=se.sbab.eventsourcing.service.EventRepositoryServiceIT\$RecordingStatementInspector",
    ],
)
class EventRepositoryServiceIT {
    class RecordingStatementInspector : StatementInspector {
        override fun inspect(sql: String): String {
            statements.add(sql)
            return sql
        }
    }

    @Autowired
    lateinit var eventStoreService: EventStoreService

    @BeforeEach
    fun clearStatements() = statements.clear()

    @Test
    fun `Verify that saving events inserts them without selecting them first`() {
        val accountId = AccountId()
        val now = Instant.now()

        eventStoreService.save(id = accountId, events = listOf(AccountOpenedEvent(now, accountId), MoneyDepositedEvent(now, accountId, 100)))

        val eventStatements = statements.filter { it.contains("EVENTS", ignoreCase = true) }
        assertEquals(2, eventStatements.count { it.startsWith("insert", ignoreCase = true) })
        assertTrue(eventStatements.none { it.startsWith("select", ignoreCase = true) }, "Unexpected SELECT: $eventStatements")
        assertEquals(Revision(2), eventStoreService.getRevision(accountId))
    }

    private companion object {
        val statements = CopyOnWriteArrayList<String>()
    }
}
