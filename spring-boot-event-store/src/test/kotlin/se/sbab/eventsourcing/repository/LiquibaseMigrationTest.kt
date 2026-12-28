package se.sbab.eventsourcing.repository

import liquibase.Liquibase
import liquibase.database.DatabaseFactory
import liquibase.database.jvm.JdbcConnection
import liquibase.resource.ClassLoaderResourceAccessor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.sql.Connection
import java.sql.DriverManager
import java.sql.SQLException
import java.util.UUID

class LiquibaseMigrationTest {
    private val changelog = "se/sbab/eventsourcing/db/liquibase/eventsourcing-changelog.yaml"

    @Test
    fun `events and sequence created before partitions were introduced should belong to partition 0`() {
        DriverManager.getConnection("jdbc:h2:mem:${UUID.randomUUID()}").use { connection ->
            val liquibase = liquibase(connection)
            liquibase.update(1, "") // Only the baseline, which is the schema of an application from before partitions
            connection.execute("insert into events (id, aggregate_id, revision, payload) values (1, random_uuid(), 1, X'00')")
            connection.execute("insert into events (id, aggregate_id, revision, payload) values (2, random_uuid(), 1, X'00')")
            connection.execute("update sequences set last_used_seq_num = 2 where name = 'EVENTID'")

            liquibase.update("")

            assertEquals(listOf("1:0", "2:0"), connection.query("select id || ':' || partition_id from events order by id"))
            assertEquals(listOf("EVENTID_0:2"), connection.query("select name || ':' || last_used_seq_num from sequences"))
        }
    }

    @Test
    fun `id and partition id should be the primary key of events`() {
        DriverManager.getConnection("jdbc:h2:mem:${UUID.randomUUID()}").use { connection ->
            liquibase(connection).update("")

            connection.execute("insert into events (id, partition_id, aggregate_id, revision, payload) values (1, 0, random_uuid(), 1, X'00')")
            connection.execute("insert into events (id, partition_id, aggregate_id, revision, payload) values (1, 1, random_uuid(), 1, X'00')")
            assertThrows<SQLException> {
                connection.execute("insert into events (id, partition_id, aggregate_id, revision, payload) values (1, 1, random_uuid(), 1, X'00')")
            }
        }
    }

    private fun liquibase(connection: Connection): Liquibase {
        val database = DatabaseFactory.getInstance().findCorrectDatabaseImplementation(JdbcConnection(connection))
        return Liquibase(changelog, ClassLoaderResourceAccessor(), database)
    }

    private fun Connection.execute(sql: String) = createStatement().use { it.execute(sql) }

    private fun Connection.query(sql: String): List<String> = createStatement().use { statement ->
        statement.executeQuery(sql).use { result ->
            generateSequence { if (result.next()) result.getString(1) else null }.toList()
        }
    }
}
