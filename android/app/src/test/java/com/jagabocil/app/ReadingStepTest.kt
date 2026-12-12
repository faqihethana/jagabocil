package com.jagabocil.app

import org.junit.Assert.assertEquals
import org.junit.Test

class ReadingStepTest {
    private val now = 1000L
    private val pending = Recitation("one", "child", "112", "pending", 15.0, 800L, feedback = "")
    private val approved = pending.copy(id = "two", status = "approved", expiresAt = now + 1)

    @Test fun currentRecordingAndDraftTakePriorityOverRemoteResults() {
        val history = listOf(pending, approved)
        assertEquals(ReadingStep.Recording, readingStep(true, false, history, now))
        assertEquals(ReadingStep.Preview, readingStep(false, true, history, now))
    }

    @Test fun availablePermissionTakesPriorityUntilItExpiresOrIsUsed() {
        val history = listOf(pending, approved)
        assertEquals(ReadingStep.Approved(approved), readingStep(false, false, history, now))
        assertEquals(ReadingStep.Waiting(pending), readingStep(false, false, history, now + 1))
        assertEquals(ReadingStep.Read, readingStep(false, false, listOf(approved.copy(usedAt = now)), now))
    }

    @Test fun aNewOrRejectedTaskCanBeRecorded() {
        assertEquals(ReadingStep.Read, readingStep(false, false, emptyList(), now))
        assertEquals(ReadingStep.Read, readingStep(false, false, listOf(pending.copy(status = "rejected")), now))
    }

    @Test fun childRemoteUsesOnlyAnActivePermitForTheCurrentAssignment() {
        val child = Child("child", "A", "manual", "112", 5, 2, "none", false)
        val data = Dashboard("child", "A", false, listOf(child), listOf(approved), emptyList(), now)
        assertEquals(TaskPermit(approved.id, now + 1), data.remotePermit(now))
        assertEquals(null, data.remotePermit(now + 1))
        assertEquals(null, data.copy(recitations = listOf(pending, approved.copy(usedAt = now))).remotePermit(now))
        assertEquals(null, data.copy(role = "parent").remotePermit(now))
        val plan = data.copy(children = listOf(child.copy(readingAssignment = "plan")))
        assertEquals(null, plan.remotePermit(now))
        val complete = plan.copy(taskPermit = TaskPermit("last", now + 5))
        assertEquals(complete.taskPermit, complete.remotePermit(now))
        assertEquals(null, complete.remotePermit(now + 5))
    }

    @Test fun parentAndChildAgreeOnPartialAndCompletePlans() {
        val child = Child("child", "A", "manual", "112", 5, 2, "none", false,
            readingAssignment = "plan", readingCycle = 2,
            readingTasks = listOf(ReadingTask("quran", "one"), ReadingTask("book", "two")))
        val first = approved.copy(id = "r1", taskId = "one", taskCycle = 2, reviewedAt = now, expiresAt = null)
        val second = first.copy(id = "r2", taskId = "two")
        val data = Dashboard("parent", "P", false, listOf(child),
            listOf(first, second.copy(taskCycle = 1), second.copy(childId = "other")), emptyList(), now)
        assertEquals("1 dari 2 tugas disetujui. Masih ada 1 tugas.", data.approvalMessage(first.id, now))
        assertEquals(taskProgress(1, 2), data.approvalMessage(first.id, now))
        val done = data.copy(recitations = listOf(first, second))
        assertEquals("Semua tugas disetujui. Izin TV siap.", done.approvalMessage(second.id, now))
        assertEquals("Bacaan disetujui.", done.approvalMessage(second.id, now + 120_000))
        val truncated = data.copy(recitations = listOf(first) + List(99) { pending })
        assertEquals("Bacaan disetujui.", truncated.approvalMessage(first.id, now))
    }

    @Test fun standaloneApprovalChecksWhetherThePermitIsUsable() {
        val data = Dashboard("parent", "P", false, emptyList(), listOf(approved), emptyList(), now)
        assertEquals("Bacaan disetujui. Izin TV siap.", data.approvalMessage(approved.id, now))
        assertEquals("Bacaan disetujui.", data.approvalMessage(approved.id, now + 1))
    }
}
