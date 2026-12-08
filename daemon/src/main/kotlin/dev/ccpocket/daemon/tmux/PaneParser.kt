package dev.ccpocket.daemon.tmux

import dev.ccpocket.protocol.TMUX_MODE_ACCEPT_EDITS
import dev.ccpocket.protocol.TMUX_MODE_ASK
import dev.ccpocket.protocol.TMUX_MODE_AUTO
import dev.ccpocket.protocol.TMUX_MODE_BYPASS
import dev.ccpocket.protocol.TMUX_MODE_PLAN
import dev.ccpocket.protocol.TMUX_MODE_READ_ONLY
import dev.ccpocket.protocol.TmuxAgentState
import dev.ccpocket.protocol.TmuxDialog
import dev.ccpocket.protocol.TmuxDialogOption

/**
 * Pure text parsing of an agent pane (`tmux capture-pane -p`). Everything here is derived from the strings the
 * CLIs really print (verified against claude 2.1.336 and agy 1.5.23 on 2026-12-04):
 *
 *  - agy footer (last line, right aligned): `[auto|plan|accept-edits · ]<Model name> · <low|medium|high|xhigh>`;
 *    no mode prefix means "ask". Its mode cycle on shift+tab is auto -> plan -> ask -> accept-edits.
 *  - claude footer (last line): `⏵⏵ bypass permissions on`, `⏵⏵ auto mode on`, `⏸ manual mode on`,
 *    `⏵⏵ accept edits on`, `⏸ plan mode on`; effort at the top right: `◐ medium · /effort`; mid-turn the footer
 *    gains `esc to interrupt`.
 *  - grok (2.0.15, 2026-12-08) footer is the input box's bottom border: `╰──── Grok 4.7 (high) · plan ─╯`; no mode
 *    label = its default "Agent" mode; shift+tab cycles default -> plan -> ask -> auto-review -> always-approve.
 *    Mid-turn the spinner row ends in `[stop]` and the hint line shows `Ctrl+c:cancel`; context is `17k / 256k`
 *    on the status row above. Dialogs have no cursor glyph but a hotkey column (`Yes, proceed      y`).
 *  - dialogs: agy `Switch Model` (+ `Keyboard: ... esc Go Back|Clear search`), claude `Select model` / `Effort`
 *    (`... Esc to cancel`), generic `Enter to confirm`, `↑/↓ Navigate`.
 */
object PaneParser {
    private val EFFORTS = listOf("low", "medium", "high", "xhigh", "max")

    // agy: the footer segment after the left hint, e.g. "auto · Gemini 4 Neon · low"
    private val AGY_FOOTER = Regex("""^(?:(auto|plan|accept-edits) · )?(.+?) · (low|medium|high|xhigh|max)$""")
    private val AGY_FOOTER_NO_EFFORT = Regex("""^(auto|plan|accept-edits) · (.+)$""")
    private val CLAUDE_EFFORT = Regex("""\b(low|medium|high|xhigh|max)\s+·\s+/effort""")
    private val BUSY = Regex("""esc to (interrupt|stop)""", RegexOption.IGNORE_CASE)
    /** agy's working footer: `esc to cancel` plus the right-aligned model status; not a modal's hint line. */
    private val AGY_BUSY_FOOTER = Regex("""^\s*esc to cancel\s{2,}\S""", RegexOption.IGNORE_CASE)
    private val NUMBERED_CURSOR_ROW = Regex("""^\s*❯\s*\d+\.\s+\S""")
    private val DIALOG_FOOTER = Regex(
        """(\besc\b[^\n]{0,20}(cancel|go back|clear search|exit|close)|enter to (confirm|select|save)|↑/↓\s+navigate|\bkeyboard:\s)""",
        RegexOption.IGNORE_CASE,
    )

    /** Display names agy shows -> what a caller may type as [SetTmuxModelQuery]. */
    fun agyModelQuery(requested: String): String {
        var m = requested.trim()
        m = m.replace(Regex("""[-_ ](low|medium|high|xhigh|max)$""", RegexOption.IGNORE_CASE), "")
        m = m.replace(Regex("""(\d)[-.](\d)"""), "$1.$2")
        return m.replace('-', ' ').replace('_', ' ').replace(Regex("\\s+"), " ").trim()
    }

    /** Effort suffix of an agy model id (`gemini-4-neon-high` -> `high`), or null. */
    fun effortSuffix(requested: String): String? =
        Regex("""[-_ ](low|medium|high|xhigh|max)$""", RegexOption.IGNORE_CASE).find(requested.trim())?.groupValues?.get(1)?.lowercase()

    fun parse(agent: String?, screen: String): TmuxAgentState? {
        val lines = screen.lines().map { it.trimEnd() }
        val nonEmpty = lines.filter { it.isNotBlank() }
        if (nonEmpty.isEmpty()) return null
        val dialog = findDialog(nonEmpty)
        return when (agent) {
            "agy" -> parseAgy(nonEmpty, dialog)
            "claude" -> parseClaude(nonEmpty, dialog)
            // grok echoes typed prompts as `❯ text`: the generic numbered-row fallback would read a prompt that starts
            // with "1." as a dialog, so for grok only a dialog with a real keyboard footer is taken from it
            "grok" -> parseGrok(nonEmpty, grokDialog(nonEmpty) ?: dialog?.takeIf { nonEmpty.takeLast(30).any { l -> DIALOG_FOOTER.containsMatchIn(l) } })
            else -> if (dialog != null) TmuxAgentState(dialog = dialog, busy = false) else null
        }
    }

    private fun parseAgy(lines: List<String>, dialog: TmuxDialog?): TmuxAgentState {
        // the footer is the last line; the dialog layout keeps it too (right aligned after the keyboard hint)
        val footer = lines.last().trim().split(Regex("\\s{2,}")).last().trim()
        var mode = TMUX_MODE_ASK
        var model: String? = null
        var effort: String? = null
        AGY_FOOTER.matchEntire(footer)?.let { m ->
            m.groupValues[1].takeIf { it.isNotEmpty() }?.let { mode = agyMode(it) }
            model = m.groupValues[2].trim()
            effort = m.groupValues[3]
        } ?: AGY_FOOTER_NO_EFFORT.matchEntire(footer)?.let { m ->
            mode = agyMode(m.groupValues[1])
            model = m.groupValues[2].trim()
        }
        val busy = lines.takeLast(6).any { BUSY.containsMatchIn(it) || AGY_BUSY_FOOTER.containsMatchIn(it) }
        return TmuxAgentState(
            model = model, effort = effort, mode = if (model == null) null else mode,
            modes = listOf(TMUX_MODE_AUTO, TMUX_MODE_PLAN, TMUX_MODE_ASK, TMUX_MODE_ACCEPT_EDITS),
            busy = busy, dialog = dialog,
        )
    }

    // ── grok ──────────────────────────────────────────────────────────────────────────────────────────────

    private val GROK_FOOTER = Regex("""^\s*╰─+\s(.+?)\s─+╯\s*$""")
    private val GROK_STATUS = Regex("""^(.+?)(?:\s+\((low|medium|high|xhigh|max)\))?(?:\s+·\s+(plan|ask|auto-review|always-approve))?$""")
    private val GROK_BUSY = Regex("""(\[stop]\s*$|\bCtrl\+c:cancel\b)""")
    private val GROK_CONTEXT = Regex("""(\d+(?:\.\d+)?)([kKmM]?)\s*/\s*(\d+(?:\.\d+)?)([kKmM])\b""")
    /** A dialog row with a one-key shortcut in its right column: `Yes, proceed                 y`. */
    private val GROK_HOTKEY_ROW = Regex("""^\s{2,}(\S.*?\S)\s{3,}([a-z0-9])$""")
    /** A list row with grok's cursor, outside the input box (`    ❯ Auto       Balanced …`). */
    private val GROK_CURSOR_ROW = Regex("""^(\s{2,})❯ (\S.*)$""")

    /** Shift+tab cycle of grok, as `TMUX_MODE_*` ids. always-approve is listed only while it is live. */
    fun grokModes(current: String?): List<String> = buildList {
        add(TMUX_MODE_ASK); add(TMUX_MODE_PLAN); add(TMUX_MODE_READ_ONLY); add(TMUX_MODE_AUTO)
        if (current == TMUX_MODE_BYPASS) add(TMUX_MODE_BYPASS)
    }

    fun grokMode(label: String?): String = when (label) {
        "plan" -> TMUX_MODE_PLAN
        "ask" -> TMUX_MODE_READ_ONLY
        "auto-review" -> TMUX_MODE_AUTO
        "always-approve" -> TMUX_MODE_BYPASS
        else -> TMUX_MODE_ASK
    }

    private fun parseGrok(lines: List<String>, dialog: TmuxDialog?): TmuxAgentState {
        val footer = lines.asReversed().take(6).firstNotNullOfOrNull { GROK_FOOTER.matchEntire(it)?.groupValues?.get(1)?.trim() }
        var model: String? = null
        var effort: String? = null
        var mode: String? = null
        footer?.let { f -> GROK_STATUS.matchEntire(f)?.let { m ->
            model = m.groupValues[1].trim().takeIf { it.isNotEmpty() }
            effort = m.groupValues[2].takeIf { it.isNotEmpty() }
            mode = grokMode(m.groupValues[3].takeIf { it.isNotEmpty() })
        } }
        val busy = lines.takeLast(6).any { GROK_BUSY.containsMatchIn(it) }
        var tokens: Long? = null
        var window: Long? = null
        lines.take(4).firstNotNullOfOrNull { GROK_CONTEXT.find(it) }?.let { m ->
            tokens = scaled(m.groupValues[1], m.groupValues[2])
            window = scaled(m.groupValues[3], m.groupValues[4])
        }
        val percent = if (tokens != null && window != null && window!! > 0) ((tokens!! * 100) / window!!).toInt().coerceIn(0, 100) else null
        return TmuxAgentState(
            model = model, effort = effort, mode = mode, modes = grokModes(mode),
            busy = busy && dialog == null, dialog = dialog,
            contextTokens = tokens, contextWindow = window, contextPercent = percent,
        )
    }

    private fun scaled(n: String, unit: String): Long? {
        val v = n.toDoubleOrNull() ?: return null
        return when (unit.lowercase()) { "k" -> v * 1_000; "m" -> v * 1_000_000; else -> v }.toLong()
    }

    /** One grok hotkey dialog row: the label and its key. */
    data class HotkeyRow(val label: String, val key: String)

    /** The hotkey rows of grok's open dialog (`Yes, proceed  y` / `No, quit  n`), or empty when none is open. */
    fun grokHotkeyRows(lines: List<String>): List<HotkeyRow> {
        val tail = lines.map { it.trimEnd() }.filter { it.isNotBlank() }.takeLast(30)
        val last = tail.indexOfLast { GROK_HOTKEY_ROW.matches(it) }
        if (last < 0) return emptyList()
        var first = last
        while (first > 0 && GROK_HOTKEY_ROW.matches(tail[first - 1])) first--
        if (last - first + 1 < 2) return emptyList()
        // a modal replaces grok's input box; rows ABOVE an input box are chat output (a file table, a listing)
        if (tail.drop(last + 1).any { l -> l.trimStart().let { it.startsWith("╭") || it.startsWith("╰") || it.startsWith("│ ❯") } }) return emptyList()
        return (first..last).map { GROK_HOTKEY_ROW.matchEntire(tail[it])!!.let { m -> HotkeyRow(m.groupValues[1].trim(), m.groupValues[2]) } }
    }

    /** grok's own dialogs: a hotkey list (trust folder, confirmations) or a cursor list above the input box. */
    fun grokDialog(lines: List<String>): TmuxDialog? {
        val tail = lines.map { it.trimEnd() }.filter { it.isNotBlank() }.takeLast(30)
        val hot = grokHotkeyRows(tail)
        if (hot.isNotEmpty()) {
            val firstRow = tail.indexOfFirst { GROK_HOTKEY_ROW.matchEntire(it)?.groupValues?.get(1)?.trim() == hot.first().label }
            val above = tail.subList(maxOf(0, firstRow - 6), maxOf(0, firstRow)).map { it.trim() }
            val question = above.lastOrNull { it.endsWith("?") }
            val detail = above.filter { it != question && it.any(Char::isLetterOrDigit) && it.none { c -> c in "⣀⣿⠀" } }
                .joinToString("\n").takeIf { it.isNotBlank() }?.take(600)
            return TmuxDialog(
                kind = "selection", title = question ?: hot.first().label,
                lines = (above + hot.map { "${it.label}  [${it.key}]" }).filter { it.isNotBlank() }.take(24),
                question = question, detail = detail,
                options = hot.mapIndexed { i, r -> TmuxDialogOption(i, r.label, "key: ${r.key}") },
            )
        }
        // a picker list (e.g. `/model` without arguments): rows at one indent, the cursor row marked `❯`, above the box
        val c = tail.indexOfLast { GROK_CURSOR_ROW.matches(it) && !it.trimStart().startsWith("│") }
        if (c < 0) return null
        val indent = GROK_CURSOR_ROW.matchEntire(tail[c])!!.groupValues[1].length
        val rowText = { l: String -> if (l.length > indent + 2 && l.take(indent + 2).isBlank() && !l[indent + 2].isWhitespace() && !l.trimStart().startsWith("│") && !l.trimStart().startsWith("─") && !l.trimStart().startsWith("╭")) l.substring(indent + 2) else null }
        var a = c
        while (a > 0 && rowText(tail[a - 1]) != null) a--
        var z = c
        while (z + 1 < tail.size && rowText(tail[z + 1]) != null) z++
        val rows = (a..z).map { i -> if (i == c) GROK_CURSOR_ROW.matchEntire(tail[i])!!.groupValues[2] else rowText(tail[i])!! }
        if (rows.size < 2) return null
        // the picker is framed by `────` rules above and below; a typed prompt in the history (`❯ text`) is not
        val ruled = { i: Int -> tail.getOrNull(i)?.trim()?.let { t -> t.length >= 6 && t.count { it == '─' } * 10 >= t.length * 8 } == true }
        if (!ruled(a - 1) || !ruled(z + 1)) return null
        if (rows.all { it.startsWith("/") }) return null // slash-command completion while typing, not a modal
        val options = rows.mapIndexed { i, r ->
            val cols = r.split(Regex("""\s{2,}"""), limit = 2)
            val label = cols[0].trim()
            TmuxDialogOption(i, label.replace("(current)", "").trim(), cols.getOrNull(1)?.trim(), selected = a + i == c, current = "(current)" in label)
        }
        val picker = options.any { o -> Regex("""^(Auto|Grok|Claude|GPT|Gemini|Composer)\b""").containsMatchIn(o.label) }
        return TmuxDialog(
            kind = if (picker) "model_picker" else "selection",
            title = if (picker) "Model" else null,
            lines = rows.map { it.trim() }.take(24),
            options = options,
        )
    }

    private fun agyMode(label: String) = when (label) {
        "auto" -> TMUX_MODE_AUTO
        "plan" -> TMUX_MODE_PLAN
        "accept-edits" -> TMUX_MODE_ACCEPT_EDITS
        else -> TMUX_MODE_ASK
    }

    /** claude mode from the footer line, or null when none of the labels is visible. */
    fun claudeMode(screen: String): String? {
        val tail = screen.lines().filter { it.isNotBlank() }.takeLast(4).joinToString("\n")
        return when {
            "bypass permissions on" in tail -> TMUX_MODE_BYPASS
            "auto mode on" in tail -> TMUX_MODE_AUTO
            "manual mode on" in tail -> TMUX_MODE_ASK
            "accept edits on" in tail -> TMUX_MODE_ACCEPT_EDITS
            "plan mode on" in tail -> TMUX_MODE_PLAN
            else -> null
        }
    }

    private fun parseClaude(lines: List<String>, dialog: TmuxDialog?): TmuxAgentState {
        val screen = lines.joinToString("\n")
        val mode = claudeMode(screen)
        val effort = CLAUDE_EFFORT.find(screen)?.groupValues?.get(1)
        val busy = lines.takeLast(4).any { BUSY.containsMatchIn(it) }
        // bypass is only in the shift+tab cycle when the session was started with it allowed: i.e. only list it
        // while it is the live mode (the cycle always passes through it then).
        val modes = buildList {
            add(TMUX_MODE_ASK); add(TMUX_MODE_ACCEPT_EDITS); add(TMUX_MODE_PLAN); add(TMUX_MODE_AUTO)
            if (mode == TMUX_MODE_BYPASS) add(TMUX_MODE_BYPASS)
        }
        return TmuxAgentState(effort = effort, mode = mode, modes = modes, busy = busy && dialog == null, dialog = dialog)
    }

    /** The open modal, or null. The banner `esc to dismiss` (agy) and `esc to interrupt` (claude busy) are not modals. */
    fun findDialog(lines: List<String>): TmuxDialog? {
        val tail = lines.takeLast(30)
        var idx = tail.indexOfLast { DIALOG_FOOTER.containsMatchIn(it) && !it.contains("esc to dismiss", ignoreCase = true) && !BUSY.containsMatchIn(it) && !AGY_BUSY_FOOTER.containsMatchIn(it) }
        if (idx < 0) {
            // claude's plan approval / permission questions end in a numbered list with the cursor on a row and no
            // "enter to confirm" footer: the dialog runs from the last full-width rule to the last non-blank line.
            if (tail.none { NUMBERED_CURSOR_ROW.containsMatchIn(it) } || tail.any { BUSY.containsMatchIn(it) }) return null
            idx = tail.indexOfLast { it.isNotBlank() }
            if (idx < 0) return null
        }
        val text = tail.joinToString("\n")
        val kind = when {
            "Switch Model" in text || "Select model" in text -> "model_picker"
            Regex("""^\s*Effort\s*$""", RegexOption.MULTILINE).containsMatchIn(text) -> "effort_picker"
            else -> "selection"
        }
        // block = from the last full-width rule / "Switch Model" / "Select model" / "Effort" header to the footer line
        var start = idx
        while (true) {
            while (start > 0 && !isBlockStart(tail[start - 1], tail[start])) start--
            // a full-width rule can sit INSIDE the option list (claude's AskUserQuestion puts one above "Chat about this"):
            // when the line under it is an option row continuing a list above it, the dialog starts further up
            val above = if (start > 1) tail.subList(0, start - 1).takeLastWhile { !isRuleLine(it) } else emptyList()
            if (start > 1 && OPTION_ROW.matches(tail[start]) && above.any { OPTION_ROW.matches(it) }) start-- else break
        }
        val raw = tail.subList(start, idx + 1)
        val block = raw.map { it.trim() }.filter { it.isNotEmpty() && !it.all { c -> c in "─▔━-" } }
        val title = block.firstOrNull { it == "Switch Model" || it == "Select model" || it == "Effort" } ?: block.firstOrNull()
        val parsed = parseOptions(raw, firstLineOnly = kind != "selection")
        return TmuxDialog(
            kind = kind, title = title, lines = block.take(24),
            question = parsed?.question, detail = parsed?.detail, options = parsed?.options.orEmpty(),
        )
    }

    class ParsedOptions(val question: String?, val detail: String?, val options: List<TmuxDialogOption>)

    private val OPTION_ROW = Regex("""^\s*(❯|>|›)?\s*(\d{1,2})[.)]\s+(\S.*)$""")
    private val HINT_LINE = Regex(
        """(shift\+tab|ctrl\+[a-z]\b|\besc\b.*(cancel|dismiss|back)|enter to |tab to |↑/↓|to navigate|for shortcuts|\bto adjust\b)""",
        RegexOption.IGNORE_CASE,
    )
    private val RULE = Regex("""^[\s─▔━╌┄-]{6,}$""")

    /**
     * The numbered rows of a TUI selection dialog (`❯ 1. Yes` / `  2. No`), the question above them and the
     * context lines above the question, with every keyboard-hint line dropped. Null when there are fewer than two
     * numbered rows (the phone then falls back to arrow keys).
     */
    fun parseOptions(raw: List<String>, firstLineOnly: Boolean = false): ParsedOptions? {
        val first = raw.indexOfFirst { OPTION_ROW.matches(it) }
        if (first < 0) return if (firstLineOnly) null else parseCursorList(raw)
        class Acc(var label: String, var desc: String?, val selected: Boolean)
        val acc = ArrayList<Acc>()
        var i = first
        var rowIndent = 0
        while (i < raw.size) {
            val line = raw[i]
            val m = OPTION_ROW.matchEntire(line)
            if (m != null) {
                rowIndent = line.indexOfFirst { it.isDigit() }
                val body = m.groupValues[3].trim()
                val cols = body.split(Regex("""\s{2,}"""), limit = 2)
                acc.add(Acc(cols[0].trim(), cols.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }, m.groupValues[1].isNotEmpty()))
            } else if (line.isBlank() || RULE.matches(line)) {
                // a rule between two option rows (claude's "Chat about this") does not end the list
                val continues = RULE.matches(line) && raw.drop(i + 1).firstOrNull { it.isNotBlank() }?.let { OPTION_ROW.matches(it) } == true
                if (!continues && (acc.size >= 2 || RULE.matches(line))) break
            } else if (acc.isNotEmpty() && !HINT_LINE.containsMatchIn(line) && line.length - line.trimStart().length > rowIndent) {
                val t = line.trim()
                if (t.startsWith("▸")) { i++; continue }
                val last = acc.last()
                // a label the pane wrapped continues in lower case; anything else is the row's own description
                if (last.desc == null && t.firstOrNull()?.isLowerCase() == true && !last.label.endsWith(".")) last.label = last.label + " " + t
                else last.desc = listOfNotNull(last.desc, t).joinToString(" ")
            }
            i++
        }
        if (acc.size < 2) return null
        val options = acc.mapIndexed { n, a ->
            val cur = "✔" in a.label
            TmuxDialogOption(n, a.label.replace("✔", "").trim(), a.desc, selected = a.selected, current = cur)
        }
        return withQuestion(raw, first, options, firstLineOnly)
    }

    private val CURSOR_ROW = Regex("""^(\s{0,2})(❯|>|›)\s+(\S.*)$""")

    /** agy-style lists without numbers: `> Yes, I trust this folder` / `  No, exit`, all rows at one text column. */
    private fun parseCursorList(raw: List<String>): ParsedOptions? {
        val c = raw.indexOfLast { CURSOR_ROW.matches(it) }
        if (c < 0) return null
        val m = CURSOR_ROW.matchEntire(raw[c])!!
        val col = m.groupValues[1].length + m.groupValues[2].length + 1
        fun textOf(l: String) = if (l.length > col && l.take(col).isBlank() && !l[col].isWhitespace()) l.substring(col).trim() else null
        var a = c
        while (a > 0 && textOf(raw[a - 1]) != null && !HINT_LINE.containsMatchIn(raw[a - 1])) a--
        var z = c
        while (z + 1 < raw.size && textOf(raw[z + 1]) != null && !HINT_LINE.containsMatchIn(raw[z + 1])) z++
        if (z - a + 1 < 2) return null
        val options = (a..z).mapIndexed { n, i ->
            TmuxDialogOption(n, if (i == c) m.groupValues[3].trim() else textOf(raw[i])!!, null, selected = i == c)
        }
        return withQuestion(raw, a, options, false)
    }

    /** The question (the `?` line, else the paragraph) above the first option row and the context above it. */
    private fun withQuestion(raw: List<String>, first: Int, options: List<TmuxDialogOption>, firstLineOnly: Boolean): ParsedOptions {
        val above = raw.subList(0, first)
        var e = above.size
        while (e > 0 && (above[e - 1].isBlank() || RULE.matches(above[e - 1]))) e--
        var b = e
        while (b > 0 && above[b - 1].isNotBlank() && !RULE.matches(above[b - 1])) b--
        val qLines = above.subList(b, e).map { it.trim() }.filter { !HINT_LINE.containsMatchIn(it) }
        val ask = qLines.lastOrNull { it.endsWith("?") }
        val question = when {
            firstLineOnly -> qLines.firstOrNull()
            ask != null -> ask
            else -> qLines.joinToString(" ")
        }?.takeIf { it.isNotBlank() }
        var d = b
        while (d > 0 && !RULE.matches(above[d - 1])) d--
        val ctx = above.subList(d, b).map { it.trim() } + qLines.filter { it != ask && ask != null }
        // a long block above the question is a document (a plan) the chat already shows, not context for the question
        val detail = if (firstLineOnly) null else ctx
            .filter { it.isNotEmpty() && !HINT_LINE.containsMatchIn(it) }
            .takeIf { it.size <= 6 }?.joinToString("\n")?.takeIf { it.isNotBlank() }?.take(600)
        return ParsedOptions(question?.take(400), detail, options)
    }

    /** Header banner of a claude pane (`Sonnet 5.5 · Claude Pro`): the model name before the plan, or null. */
    fun claudeBannerModel(screen: String): String? =
        Regex("""^[\s▐▛█▜▌▝▘]*((?:Opus|Sonnet|Haiku|Fable) \d+(?:\.\d+)?)\s+·\s""", RegexOption.MULTILINE).find(screen)?.groupValues?.get(1)

    private fun isRuleLine(l: String): Boolean = l.trim().let { it.length >= 40 && it.all { c -> c in "─▔━-" } }

    private fun isBlockStart(prev: String, cur: String): Boolean {
        val p = prev.trim()
        return p.isNotEmpty() && p.all { it in "─▔━-" } && p.length >= 40
    }

    /** Selected row (first `>`/`❯` marker) and the row labels of a model picker, for key navigation. */
    data class PickerRows(val labels: List<String>, val cursor: Int)

    /** claude `/model` rows: `  ❯ 3.  Sonnet 5.5 ✔  ...` / `    5.  Haiku 5.5 ...`. */
    fun claudePickerRows(screen: String): PickerRows? {
        val rows = Regex("""^\s*(❯)?\s*(\d+)\.\s+(.+?)(?:\s{2,}.*)?$""", RegexOption.MULTILINE).findAll(screen).toList()
        if (rows.isEmpty()) return null
        val labels = rows.map { it.groupValues[3].replace("✔", "").trim() }
        val cursor = rows.indexOfFirst { it.groupValues[1].isNotEmpty() }
        return if (cursor < 0) null else PickerRows(labels, cursor)
    }

    /** The effort slider's labels (`low medium high xhigh [max]`) from the line under the bar, or empty. */
    fun sliderLabels(screen: String): List<String> =
        screen.lines().map { it.trim() }.lastOrNull { l ->
            val toks = l.split(Regex("\\s+")).filter { it.isNotEmpty() }
            toks.size >= 2 && toks.all { it in EFFORTS } && toks.first() == "low"
        }?.split(Regex("\\s+"))?.filter { it.isNotEmpty() } ?: emptyList()

    /** Effort names accepted by [SetTmuxModel]. */
    fun normalizeEffort(e: String?): String? = e?.trim()?.lowercase()?.takeIf { it in EFFORTS }

    /** Claude `/model` row index for an alias/name (`sonnet`, `claude-haiku-5-5`, `Opus 5.5`), or -1. */
    fun claudeRowFor(labels: List<String>, requested: String): Int {
        val r = requested.trim().lowercase()
        if (r.isEmpty()) return -1
        if (r == "default") return labels.indexOfFirst { it.lowercase().startsWith("default") }
        val family = listOf("fable", "opus", "sonnet", "haiku").firstOrNull { it in r } ?: return -1
        // a specific version in the request (5.5 / 5-5) must match the row, otherwise the first row of the family
        val ver = Regex("""(\d)[-.](\d)""").find(r)?.let { "${it.groupValues[1]}.${it.groupValues[2]}" }
        val rows = labels.withIndex().filter { family in it.value.lowercase() && !it.value.lowercase().startsWith("default") }
        return (rows.firstOrNull { ver != null && ver in it.value }?.index) ?: rows.firstOrNull()?.index ?: -1
    }
}
