package com.jagabocil.app

internal sealed interface ReadingStep {
    data object Read : ReadingStep
    data object Recording : ReadingStep
    data object Preview : ReadingStep
    data class Waiting(val recitation: Recitation) : ReadingStep
    data class Approved(val recitation: Recitation) : ReadingStep

    val showsVerses get() = this == Read || this == Recording
}

internal fun readingStep(recording: Boolean, hasDraft: Boolean, history: List<Recitation>, now: Long): ReadingStep {
    if (recording) return ReadingStep.Recording
    if (hasDraft) return ReadingStep.Preview
    history.firstOrNull { it.canUse(now) }?.let { return ReadingStep.Approved(it) }
    history.firstOrNull { it.status == "pending" }?.let { return ReadingStep.Waiting(it) }
    return ReadingStep.Read
}

internal fun Dashboard.remotePermit(now: Long): TaskPermit? {
    if (role != "child") return null
    val child = children.firstOrNull() ?: return null
    if (child.readingAssignment == "plan") return taskPermit?.takeIf { it.expiresAt > now }
    val approved = recitations.firstOrNull { it.childId == child.id && it.canUse(now) } ?: return null
    return TaskPermit(approved.id, requireNotNull(approved.expiresAt))
}

internal fun Dashboard.approvalMessage(id: String, now: Long): String {
    val confirmed = "Bacaan disetujui."
    val reviewed = recitations.find { it.id == id } ?: return confirmed
    if (reviewed.taskId == null) return if (reviewed.canUse(now)) "$confirmed Izin TV siap." else confirmed
    val child = children.find { it.id == reviewed.childId } ?: return confirmed
    if (child.readingAssignment != "plan" || reviewed.taskCycle != child.readingCycle) return confirmed
    val tasks = child.readingTasks.map { it.id }.toSet()
    val approvals = recitations.filter {
        it.childId == child.id && it.taskCycle == child.readingCycle && it.taskId in tasks &&
            it.createdAt > now - 7L * 24 * 60 * 60 * 1000 && it.status == "approved" && it.usedAt == null
    }
    val count = approvals.map { it.taskId }.distinct().size
    val remaining = tasks.size - count
    if (remaining == 0) {
        val last = approvals.mapNotNull { it.reviewedAt }.maxOrNull() ?: return confirmed
        return if (last + child.unlockMinutes * 60_000L > now) "Semua tugas disetujui. Izin TV siap." else confirmed
    }
    // A full history page can omit earlier approvals from this child's round.
    if (recitations.size >= 100) return confirmed
    return taskProgress(count, tasks.size)
}

internal fun taskProgress(approved: Int, total: Int): String {
    val progress = "$approved dari $total tugas disetujui."
    return if (approved < total) "$progress Masih ada ${total - approved} tugas." else progress
}
