package se.sbab.eventsourcing.repository

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class EventIdSequenceTest {
    @Test
    fun `the sequence of a partition is named after the partition`() {
        assertEquals("EVENTID_0", EventIdSequence.nameOf(0))
        assertEquals("EVENTID_12", EventIdSequence.nameOf(12))
    }

    @Test
    fun `only sequences named after a partition are event id sequences`() {
        assertTrue(EventIdSequence.isEventIdSequence("EVENTID_0"))
        assertTrue(EventIdSequence.isEventIdSequence("EVENTID_12"))
        assertFalse(EventIdSequence.isEventIdSequence("EVENTID"))
        assertFalse(EventIdSequence.isEventIdSequence("EVENTID_"))
        assertFalse(EventIdSequence.isEventIdSequence("EVENTID_A"))
        assertFalse(EventIdSequence.isEventIdSequence("OTHER_1"))
    }
}
