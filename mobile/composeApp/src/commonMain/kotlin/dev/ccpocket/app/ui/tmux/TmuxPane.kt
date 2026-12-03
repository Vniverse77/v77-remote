package dev.ccpocket.app.ui.tmux

/** An option of a TUI dialog: [key] is what to type to choose it (the digit shown in the dialog). */
data class TmuxDialogOption(val key: String, val label: String)

/** A TUI dialog waiting for an answer: the question text and, when numbered, its options. */
data class TmuxDialog(val text: String, val options: List<TmuxDialogOption>)

/**
 * What the app understands about an agent pane from its visible text. The text itself is never shown (no
 * terminal feel): only [busy], the current mode label and, when the agent is asking something, [dialog].
 */
data class TmuxPaneState(val busy: Boolean = false, val mode: String? = null, val dialog: TmuxDialog? = null) {
    companion object {
        private val OPTION = Regex("""^\s*([❯>›])?\s*(\d{1,2})[.)]\s+(\S.*)$""")

        fun parse(screen: String?): TmuxPaneState {
            if (screen.isNullOrBlank()) return TmuxPaneState()
            val lines = screen.lines().takeLast(40)
            val lower = lines.joinToString("\n").lowercase()
            val dialog = parseDialog(lines)
            // a dialog is waiting for a key, not working; "esc to interrupt/cancel" only shows while a turn runs
            val busy = dialog == null && ("esc to interrupt" in lower || "esc to cancel" in lower || "ctrl+c to stop" in lower)
            return TmuxPaneState(busy, modeOf(lines), dialog)
        }

        /** Claude's footer `⏵⏵ auto mode on (shift+tab to cycle)`; agy's last line `… auto · Gemini 4 Neon · medium`. */
        private fun modeOf(lines: List<String>): String? {
            lines.lastOrNull { "shift+tab to cycle" in it }?.let { l ->
                return l.substringBefore("(shift+tab").trim().trimStart('⏵', ' ').trim().takeIf { it.isNotEmpty() }
            }
            lines.lastOrNull { "? for shortcuts" in it }?.let { l ->
                return l.substringAfter("? for shortcuts").trim().takeIf { it.isNotEmpty() }
            }
            return null
        }

        private fun parseDialog(lines: List<String>): TmuxDialog? {
            // the selection marker on one numbered option is what separates a dialog from a numbered answer
            val marked = lines.indexOfLast { l -> OPTION.matchEntire(l)?.groupValues?.get(1)?.isNotEmpty() == true }
            if (marked < 0) return null
            var first = marked
            while (first > 0 && OPTION.matches(lines[first - 1])) first--
            var last = marked
            while (last + 1 < lines.size && (OPTION.matches(lines[last + 1]) || lines[last + 1].startsWith("   "))) last++
            val options = (first..last).mapNotNull { OPTION.matchEntire(lines[it]) }
                .map { TmuxDialogOption(it.groupValues[2], it.groupValues[3].trim()) }
            if (options.size < 2) return null
            val question = lines.subList(maxOf(0, first - 6), first)
                .filter { it.isNotBlank() && !it.trim().all { c -> c in "─━│╭╮╰╯ -" } }
                .joinToString("\n") { it.trim() }
            return TmuxDialog(question, options)
        }
    }
}
