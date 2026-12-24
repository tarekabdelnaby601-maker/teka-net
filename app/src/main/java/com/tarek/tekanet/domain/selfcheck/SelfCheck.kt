package com.tarek.tekanet.domain.selfcheck

/**
 * One line of the self test: what was checked, and how it came out.
 *
 * Pure, so the ordering, the counting and the "first failure" rule are testable without a
 * phone. Nothing here touches Android.
 */
data class SelfCheckRow(
    val id: Int,
    val title: String,
    val state: SelfCheckState = SelfCheckState.WAITING,
    /** One short sentence under the row, in the user's words, when there is something to say. */
    val detail: String = "",
)

enum class SelfCheckState {
    WAITING,
    RUNNING,
    PASSED,
    FAILED,
    SKIPPED,
}

/** The result of one run, as the screen and the copied report both need it. */
data class SelfCheckReport(
    val rows: List<SelfCheckRow>,
    val facts: List<String>,
) {
    val passed: Int get() = rows.count { it.state == SelfCheckState.PASSED }
    val failed: Int get() = rows.count { it.state == SelfCheckState.FAILED }
    val skipped: Int get() = rows.count { it.state == SelfCheckState.SKIPPED }

    /**
     * The first red row, in the order they were run.
     *
     * Named on the summary line so he does not have to read the list: one line, the first
     * thing that went wrong, which is the only thing worth acting on.
     */
    val firstFailure: SelfCheckRow? get() = rows.firstOrNull { it.state == SelfCheckState.FAILED }

    /** Everything, as one message he can paste: the build facts first, then each row. */
    fun toPlainText(): String = buildString {
        appendLine("Teka net - نتيجة الفحص الذاتي")
        facts.forEach { appendLine(it) }
        appendLine()
        rows.forEach { row ->
            val mark = when (row.state) {
                SelfCheckState.PASSED -> "✔"
                SelfCheckState.FAILED -> "✘"
                SelfCheckState.SKIPPED -> "—"
                SelfCheckState.RUNNING -> "…"
                SelfCheckState.WAITING -> "·"
            }
            append(mark)
            append(' ')
            append(row.title)
            if (row.detail.isNotBlank()) {
                append(": ")
                append(row.detail)
            }
            appendLine()
        }
        appendLine()
        appendLine("نجح $passed، فشل $failed، اتخطى $skipped")
        val first = firstFailure
        if (first != null) {
            appendLine("أول مشكلة: ${first.title} - ${first.detail}")
        } else if (failed == 0) {
            appendLine("مفيش أي مشكلة في الفحص ده.")
        }
        append("النسخة: ${facts.firstOrNull { it.startsWith("النسخة") }.orEmpty()}")
    }
}
