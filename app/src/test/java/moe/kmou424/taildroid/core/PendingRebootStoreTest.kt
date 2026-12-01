package moe.kmou424.taildroid.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingRebootStoreTest {
    @Test
    fun sameBootAndVersionKeepTheRecord() {
        assertTrue(isPendingRebootForBoot(1042, 1042, 8, 8))
        assertTrue(isPendingRebootForBoot(1042, 1042, 0, 0))
    }

    @Test
    fun differentKnownBootCountsInvalidateTheRecord() {
        assertFalse(isPendingRebootForBoot(1042, 1042, 8, 9))
        assertFalse(isPendingRebootForBoot(1042, 1042, 8, 7))
    }

    @Test
    fun changingTheExpectedVersionInvalidatesTheRecordEvenWithoutBootCounts() {
        assertFalse(isPendingRebootForBoot(1042, 1043, 8, 8))
        assertFalse(isPendingRebootForBoot(1042, 1043, -1, -1))
    }

    @Test
    fun unknownBootCountsFallBackToTheMatchingVersion() {
        assertTrue(isPendingRebootForBoot(1042, 1042, -1, 8))
        assertTrue(isPendingRebootForBoot(1042, 1042, 8, -1))
        assertTrue(isPendingRebootForBoot(1042, 1042, -1, -1))
    }
}
