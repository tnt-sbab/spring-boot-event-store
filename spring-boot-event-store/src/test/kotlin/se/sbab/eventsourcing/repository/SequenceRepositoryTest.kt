package se.sbab.eventsourcing.repository

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest
import org.springframework.test.context.junit.jupiter.SpringExtension

@ExtendWith(SpringExtension::class)
@DataJpaTest
class SequenceRepositoryTest {
    @Autowired
    lateinit var sequenceRepository: SequenceRepository

    private final val LAST_USED_SEQ = 1000L

    @BeforeEach
    fun init() {
        sequenceRepository.save(SequenceEntity("EVENTID_0", LAST_USED_SEQ))
        sequenceRepository.save(SequenceEntity("EVENTID_1", LAST_USED_SEQ * 2))
    }

    @Test
    fun `get an increasing number of sequences from the sequence repository`() {
        var lastUsedSeq = LAST_USED_SEQ
        for (numOfSequenceValuesToFetch in 1..10) {
            sequenceRepository.incrementBy("EVENTID_0", numOfSequenceValuesToFetch.toLong())
            val myLastId = sequenceRepository.getLastUsedSeq("EVENTID_0")
            assertEquals(lastUsedSeq + numOfSequenceValuesToFetch, myLastId)
            lastUsedSeq += numOfSequenceValuesToFetch
        }
    }

    @Test
    fun `incrementing one sequence does not change another sequence`() {
        assertEquals(1, sequenceRepository.incrementBy("EVENTID_0", 5))
        assertEquals(LAST_USED_SEQ + 5, sequenceRepository.getLastUsedSeq("EVENTID_0"))
        assertEquals(LAST_USED_SEQ * 2, sequenceRepository.getLastUsedSeq("EVENTID_1"))
    }

    @Test
    fun `incrementing a sequence that does not exist updates nothing`() {
        assertEquals(0, sequenceRepository.incrementBy("EVENTID_99", 5))
    }
}
