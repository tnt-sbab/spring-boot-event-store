package se.sbab.eventsourcing.snapshot

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test
import se.sbab.eventsourcing.domain.Account

class SnapshotSignatureTest {
    private data class Inner(val amount: Int)

    private data class Outer(val name: String, val inner: Inner, val tags: List<Inner>)

    private data class OuterWithChangedInner(val name: String, val inner: ChangedInner, val tags: List<ChangedInner>)

    private data class ChangedInner(val amount: Long)

    private data class OuterWithRenamedField(val title: String, val inner: Inner, val tags: List<Inner>)

    @Snapshottable(version = 1)
    private data class VersionOne(val value: Int)

    @Snapshottable(version = 2)
    private data class VersionTwo(val value: Int)

    private enum class Color { RED, GREEN }

    private enum class ColorWithMore { RED, GREEN, BLUE }

    private data class UsesColor(val color: Color)

    private data class UsesColorWithMore(val color: ColorWithMore)

    @Test
    fun `The signature is stable for the same class`() {
        assertEquals(SnapshotSignature.of(Account::class.java), SnapshotSignature.of(Account::class.java))
    }

    @Test
    fun `A renamed field changes the signature`() {
        assertNotEquals(SnapshotSignature.of(Outer::class.java), SnapshotSignature.of(OuterWithRenamedField::class.java))
    }

    @Test
    fun `A changed type of a nested class changes the signature`() {
        assertNotEquals(SnapshotSignature.of(Outer::class.java), SnapshotSignature.of(OuterWithChangedInner::class.java))
    }

    @Test
    fun `A changed version changes the signature`() {
        assertNotEquals(SnapshotSignature.of(VersionOne::class.java), SnapshotSignature.of(VersionTwo::class.java))
    }

    @Test
    fun `A changed enum changes the signature`() {
        assertNotEquals(SnapshotSignature.of(UsesColor::class.java), SnapshotSignature.of(UsesColorWithMore::class.java))
    }
}
