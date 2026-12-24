package com.tarek.tekanet.domain.selfcheck

/**
 * The board's sections, in the order they are read.
 *
 * One card per section on the screen and one block per section in the copied text: the
 * report used to be a single flat list of thirteen lines, which is a log, not a panel.
 */
enum class SelfCheckGroup(val title: String) {
    VERSION("النسخة والجهاز"),
    ACCOUNT("الحساب والدور"),
    PERMISSIONS("الأذونات"),
    DATA("قاعدة البيانات والربط"),
    BLOCKING("الحجب والاستهلاك"),
    WIDGET("الويدجت"),
    FEATURES("الميزات"),
}

/**
 * One line of the self test: what was checked, and how it came out.
 *
 * Pure, so the ordering, the counting and the "first failure" rule are testable without a
 * phone. Nothing here touches Android.
 */
data class SelfCheckRow(
    val id: Int,
    val title: String,
    val group: SelfCheckGroup = SelfCheckGroup.VERSION,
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

/**
 * One line of the general settings card: the setting, its value now, and where it is set.
 *
 * [target] is null for a setting that lives on a screen this board cannot open, and the row
 * says so instead of looking tappable.
 */
data class SettingRow(
    val label: String,
    val value: String,
    val target: SettingTarget? = null,
)

enum class SettingTarget {
    SETTINGS,
    ACCOUNT,
    FEATURES,
}

/** The result of one run, as the screen and the copied report both need it. */
data class SelfCheckReport(
    val rows: List<SelfCheckRow>,
    val facts: List<String>,
    /** The general settings card, copied with the rest so one paste carries everything. */
    val settings: List<SettingRow> = emptyList(),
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

    /** The rows of one section, in the order they were run. */
    fun rowsOf(group: SelfCheckGroup): List<SelfCheckRow> = rows.filter { it.group == group }

    /**
     * Everything, as one message he can paste: the build facts first, then each section
     * under its own heading, then the settings.
     *
     * The headings are the point. The flat list this replaces put the version, the account
     * and the widget in one column, so the one red line he had to act on was somewhere in
     * the middle of thirteen.
     */
    fun toPlainText(): String = buildString {
        appendLine("Teka net - نتيجة الفحص الذاتي")
        facts.forEach { appendLine(it) }
        appendLine()
        SelfCheckGroup.entries.forEach { group ->
            val groupRows = rowsOf(group)
            if (groupRows.isEmpty()) return@forEach
            appendLine("— ${group.title} —")
            groupRows.forEach { row ->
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
        }
        if (settings.isNotEmpty()) {
            appendLine("— الإعدادات العامة —")
            settings.forEach { setting ->
                appendLine("${setting.label}: ${setting.value}")
            }
            appendLine()
        }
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
