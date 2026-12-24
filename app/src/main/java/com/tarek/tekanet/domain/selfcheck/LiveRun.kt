package com.tarek.tekanet.domain.selfcheck

/**
 * One step of the five-minute live run, and the timeline it builds.
 *
 * Pure: the runner supplies the facts and this decides how they read. A step records what
 * was asked for, what the app said back, and one of three verdicts. "Needs confirmation"
 * is a verdict of its own on purpose - the run cannot see a real app lose its internet or a
 * notification reach a human eye, and calling either of those passed would be a lie in the
 * report he sends.
 */
data class LiveStep(
    val at: String,
    val title: String,
    val requested: String,
    val reported: String,
    val verdict: LiveVerdict,
)

enum class LiveVerdict {
    PASSED,
    FAILED,
    NEEDS_CONFIRMATION,
}

/** The whole run, as the screen and the copied message both need it. */
data class LiveRunReport(
    val facts: List<String>,
    val steps: List<LiveStep>,
    /** Whether the settings this run changed were put back, and confirmed by a read-back. */
    val restored: Boolean?,
    val restoreDetail: String,
) {
    val passed: Int get() = steps.count { it.verdict == LiveVerdict.PASSED }
    val failed: Int get() = steps.count { it.verdict == LiveVerdict.FAILED }
    val needsConfirmation: Int get() = steps.count { it.verdict == LiveVerdict.NEEDS_CONFIRMATION }

    val firstFailure: LiveStep? get() = steps.firstOrNull { it.verdict == LiveVerdict.FAILED }

    fun toPlainText(): String = buildString {
        appendLine("Teka net - تجربة ٥ دقايق")
        facts.forEach { appendLine(it) }
        appendLine()
        steps.forEach { step ->
            val mark = when (step.verdict) {
                LiveVerdict.PASSED -> "✔"
                LiveVerdict.FAILED -> "✘"
                LiveVerdict.NEEDS_CONFIRMATION -> "؟"
            }
            append(mark)
            append(' ')
            append(step.at)
            append(" - ")
            append(step.title)
            appendLine()
            appendLine("   طلبت: ${step.requested}")
            appendLine("   رد التطبيق: ${step.reported}")
        }
        appendLine()
        appendLine(
            when (restored) {
                true -> "الإعدادات رجعت زي ما كانت: أيوه. $restoreDetail"
                false -> "الإعدادات رجعت زي ما كانت: لأ. $restoreDetail"
                null -> "الإعدادات رجعت زي ما كانت: مش معروف. $restoreDetail"
            },
        )
        appendLine("نجح $passed، فشل $failed، محتاج تأكيد $needsConfirmation")
        val first = firstFailure
        if (first != null) appendLine("أول خطوة فشلت: ${first.title} - ${first.reported}")
    }
}
