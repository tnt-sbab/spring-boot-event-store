package se.sbab.eventsourcing.repository

import jakarta.persistence.EntityManager
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.test.context.junit.jupiter.SpringExtension
import java.time.OffsetDateTime
import java.util.UUID

@ExtendWith(SpringExtension::class)
@DataJpaTest
internal class EventRepositoryTest {
    @Autowired
    lateinit var eventRepository: EventRepository

    @Autowired
    lateinit var entityManager: EntityManager

    @BeforeEach
    fun init() {
        eventRepository.deleteAll()
    }

    @Test
    fun `save and find by AggregateId should result in identical entities`() {
        val aggregateId = UUID.randomUUID()
        val entity = createEventEntity(aggregateId = aggregateId)
        eventRepository.save(entity)
        val events = eventRepository.findAllByAggregateIdOrderByRevision(aggregateId)
        assertEquals(1, events.size)
        assertEquals(entity, events[0])
    }

    @Test
    fun `save two EventEntity objects with same aggregate id and aggregate revision should result in a DataIntegrityViolationException`() {
        val aggregateId = UUID.randomUUID()
        eventRepository.save(createEventEntity(id = 1, aggregateId = aggregateId))
        Assertions.assertThrows(DataIntegrityViolationException::class.java) {
            eventRepository.save(createEventEntity(id = 2, aggregateId = aggregateId))
            eventRepository.count() // This will cause a flush to the database
        }
    }

    @Test
    fun `events with the same id in different partitions should be stored`() {
        eventRepository.save(createEventEntity(id = 1, partitionId = 0))
        eventRepository.save(createEventEntity(id = 1, partitionId = 1))
        entityManager.flush()
        entityManager.clear() // Read from the database instead of the persistence context
        assertEquals(2, eventRepository.count())
        assertEquals(1, eventRepository.findById(EventId(1, 0)).get().id)
        assertEquals(1, eventRepository.findById(EventId(1, 1)).get().partitionId)
    }

    @Test
    fun `existsBy should tell if there are any events`() {
        assertFalse(eventRepository.existsBy())
        eventRepository.save(createEventEntity())
        assertTrue(eventRepository.existsBy())
    }

    private fun createEventEntity(
        id: Long = 0,
        partitionId: Int = 0,
        aggregateId: UUID = UUID.randomUUID(),
        revision: Revision = Revision(1),
    ) = EventEntity(
        id = id,
        partitionId = partitionId,
        aggregateId = aggregateId,
        occurredAt = OffsetDateTime.now(),
        revision = revision,
        payload = ByteArray(0),
    )
}
