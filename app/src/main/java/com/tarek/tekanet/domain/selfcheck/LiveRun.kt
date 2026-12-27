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

    /**
     * The step has nothing to do on this phone.
     *
     * The live run changes the device document, which belongs to the parent, and watches a
     * tunnel, which only a child has. A step outside this phone's role is not a failure: it
     * used to fail and take the whole run with it.
     */
    NOT_APPLICABLE,
}

/** The whole run, as the screen and the copied message both need it. */
data class LiveRunReport(
    val facts: List<String>,
    val steps: List<LiveStep>,
    /** Whether the settings this run changed were put back, and confirmed by a read-back. */
    val restored: Boolean?,
    val restoreDetail: String,
    /**
     * Every error the run actually hit, with its time, the step it was in, and what the
     * exception said.
     *
     * A green and red line per step is a summary, not evidence: when he sends this report
     * to someone, the exception is the only part that says what went wrong.
     */
    val errors: List<String> = emptyList(),
) {
    val passed: Int get() = steps.count { it.verdict == LiveVerdict.PASSED }
    val failed: Int get() = steps.count { it.verdict == LiveVerdict.FAILED }
    val needsConfirmation: Int get() = steps.count { it.verdict == LiveVerdict.NEEDS_CONFIRMATION }

    val firstFailure: LiveStep? get() = steps.firstOrNull { it.verdict == LiveVerdict.FAILED }

    fun toPlainText(context: android.content.Context): String = buildString {
        appendLine(context.getString(com.tarek.tekanet.R.string.live_report_title))
        facts.forEach { appendLine(it) }
        appendLine()
        steps.forEach { step ->
            val mark = when (step.verdict) {
                LiveVerdict.PASSED -> "✔"
                LiveVerdict.FAILED -> "✘"
                LiveVerdict.NEEDS_CONFIRMATION -> "؟"
                LiveVerdict.NOT_APPLICABLE -> "—"
            }
            append(mark)
            append(' ')
            append(step.at)
            append(" - ")
            append(step.title)
            appendLine()
            appendLine(
                "   " + context.getString(com.tarek.tekanet.R.string.live_report_asked, step.requested),
            )
            appendLine(
                "   " + context.getString(com.tarek.tekanet.R.string.live_report_replied, step.reported),
            )
        }
        appendLine()
        appendLine(
            when (restored) {
                true -> context.getString(com.tarek.tekanet.R.string.live_report_restored_yes, restoreDetail)
                false -> context.getString(com.tarek.tekanet.R.string.live_report_restored_no, restoreDetail)
                null -> context.getString(com.tarek.tekanet.R.string.live_report_restored_unknown, restoreDetail)
            },
        )
        if (errors.isNotEmpty()) {
            appendLine()
            appendLine(context.getString(com.tarek.tekanet.R.string.live_report_errors))
            errors.forEach { appendLine("✘ $it") }
        }
        appendLine()
        appendLine(
            context.getString(
                com.tarek.tekanet.R.string.live_report_tally,
                passed.toString(),
                failed.toString(),
                needsConfirmation.toString(),
            ),
        )
        val first = firstFailure
        if (first != null) {
            appendLine(
                context.getString(
                    com.tarek.tekanet.R.string.live_report_first_failure,
                    first.title,
                    first.reported,
                ),
            )
        }
    }
}
