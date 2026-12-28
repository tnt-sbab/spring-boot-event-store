package se.sbab.eventsourcing.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.context.annotation.Import
import org.springframework.test.context.junit.jupiter.SpringExtension
import se.sbab.eventsourcing.repository.SequenceEntity
import se.sbab.eventsourcing.repository.SequenceRepository

@ExtendWith(SpringExtension::class)
@Import(SequenceRepositoryServiceImpl::class)
@DataJpaTest
class SequenceRepositoryServiceTest {
    @Autowired
    lateinit var sequenceRepositoryService: SequenceRepositoryServiceImpl

    @Autowired
    lateinit var sequenceRepository: SequenceRepository

    private final val LAST_USED_SEQ = 5000L

    @BeforeEach
    fun init() {
        sequenceRepository.save(SequenceEntity("EVENTID_0", LAST_USED_SEQ))
        sequenceRepository.save(SequenceEntity("EVENTID_1", 0))
    }

    @Test
    fun `get an increasing number of sequences from the sequence service`() {
        var lastUsedSeq = LAST_USED_SEQ
        for (numOfSequenceValuesToFetch in 1..10) {
            val range = sequenceRepositoryService.fetchSequenceValues(0, numOfSequenceValuesToFetch)
            val expectedRange = (lastUsedSeq + 1)..(lastUsedSeq + numOfSequenceValuesToFetch)
            assertEquals(expectedRange.toList(), range)
            lastUsedSeq += numOfSequenceValuesToFetch
        }
    }

    @Test
    fun `each partition has its own sequence`() {
        assertEquals(listOf(5001L, 5002L), sequenceRepositoryService.fetchSequenceValues(0, 2))
        assertEquals(listOf(1L, 2L, 3L), sequenceRepositoryService.fetchSequenceValues(1, 3))
        assertEquals(listOf(5003L), sequenceRepositoryService.fetchSequenceValues(0, 1))
        assertEquals(listOf(4L), sequenceRepositoryService.fetchSequenceValues(1, 1))
    }

    @Test
    fun `fetching sequence values for a partition without a sequence should fail`() {
        assertThrows<IllegalStateException> { sequenceRepositoryService.fetchSequenceValues(99, 1) }
    }
}
