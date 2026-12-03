package dev.ccpocket.app.ui.tmux

import androidx.compose.runtime.Immutable

/** An option of a TUI dialog: [key] is what to type to choose it (the digit shown in the dialog). */
@Immutable
data class TmuxDialogOption(val key: String, val label: String)

/** A TUI dialog waiting for an answer: the question text and, when numbered, its options. */
@Immutable
data class TmuxDialog(val text: String, val options: List<TmuxDialogOption>)

/** Normalized permission/execution mode parsed from a Claude Code or Antigravity TUI footer. */
enum class TmuxMode {
    MANUAL,
    DEFAULT,
    ACCEPT_EDITS,
    PLAN,
    AUTO,
    BYPASS,
}

/**
 * What the app understands about an agent pane from its visible text. The text itself is never shown (no
 * terminal feel): only [busy], the current mode, model, effort and, when the agent is asking something, [dialog].
 */
@Immutable
data class TmuxPaneState(
    val busy: Boolean = false,
    val mode: String? = null,
    val normalizedMode: TmuxMode? = null,
    val model: String? = null,
    val effort: String? = null,
    val dialog: TmuxDialog? = null,
) {
    companion object {
        private val OPTION = Regex("""^\s*([❯>›])?\s*(\d{1,2})[.)]\s+(\S.*)$""")
        private val EFFORT_FOOTER = Regex("""\b(low|medium|high|xhigh|max)\s*·\s*/effort\b""", RegexOption.IGNORE_CASE)
        private val EFFORT_WORDS = setOf("low", "medium", "high", "xhigh", "max")

        fun parse(screen: String?, agent: String? = null): TmuxPaneState {
            if (screen.isNullOrBlank()) return TmuxPaneState()
            val lines = screen.lines().takeLast(40)
            val lower = lines.joinToString("\n").lowercase()
            val dialog = parseDialog(lines)
            // a dialog is waiting for a key, not working; "esc to interrupt/cancel" only shows while a turn runs
            val busy = dialog == null && ("esc to interrupt" in lower || "esc to cancel" in lower || "ctrl+c to stop" in lower)
            val footer = parseFooter(lines, agent)
            val effort = footer.effort ?: parseClaudeEffort(lines)
            return TmuxPaneState(
                busy = busy,
                mode = footer.modeLabel,
                normalizedMode = footer.mode,
                model = footer.model,
                effort = effort,
                dialog = dialog,
            )
        }

        private data class FooterInfo(
            val modeLabel: String? = null,
            val mode: TmuxMode? = null,
            val model: String? = null,
            val effort: String? = null,
        )

        private fun parseClaudeEffort(lines: List<String>): String? {
            for (l in lines.takeLast(12).asReversed()) {
                val m = EFFORT_FOOTER.find(l) ?: continue
                return m.groupValues[1].lowercase()
            }
            return null
        }

        private fun parseFooter(lines: List<String>, agent: String?): FooterInfo {
            val tail = lines.takeLast(12)
            // 1. Explicit "(shift+tab to cycle)" banner (Claude Code and agy mode banners)
            tail.lastOrNull { "shift+tab to cycle" in it.lowercase() }?.let { l ->
                val raw = l.substringBefore("(shift+tab").substringBefore("(Shift+Tab")
                    .trim().trimStart('⏵', '⏸', '▸', '▶', '·', ' ').trim()
                val cleaned = raw.substringBefore(':').trim()
                val mode = classifyMode(cleaned, agent)
                // On agy, the statusline with model/effort can sit on another line near the bottom
                val agyMeta = parseAgyStatusLine(tail, agent)
                return FooterInfo(
                    modeLabel = cleaned.ifEmpty { null },
                    mode = mode ?: agyMeta?.mode,
                    model = agyMeta?.model,
                    effort = agyMeta?.effort,
                )
            }

            // 2. Claude Code manual mode line: `⏸ manual mode on · ? for shortcuts · ← for agents`
            tail.lastOrNull { "? for shortcuts" in it }?.let { l ->
                val before = l.substringBefore("? for shortcuts")
                    .trim().trimStart('⏵', '⏸', '▸', '▶', ' ').trimEnd('·', ' ')
                if (before.isNotEmpty()) {
                    val mode = classifyMode(before, agent)
                    if (mode != null) {
                        return FooterInfo(modeLabel = before, mode = mode)
                    }
                }
                // 3. Antigravity statusline: `? for shortcuts      auto · Gemini 4 Neon · medium`
                parseAgyStatusLine(listOf(l), agent)?.let { return it }
                // 4. Bare `? for shortcuts` (or `? for shortcuts · ← for agents`) = default/manual mode
                return FooterInfo(
                    modeLabel = if (agent == "agy") "default" else "manual",
                    mode = if (agent == "agy") TmuxMode.DEFAULT else TmuxMode.MANUAL,
                )
            }

            return FooterInfo()
        }

        private fun parseAgyStatusLine(lines: List<String>, agent: String?): FooterInfo? {
            val line = lines.lastOrNull { "? for shortcuts" in it } ?: return null
            val after = line.substringAfter("? for shortcuts").trim()
            if (after.isEmpty()) return null
            val parts = after.split('·').map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("←") && !it.contains("/effort") }
            if (parts.isEmpty()) return null
            val firstMode = classifyAgyModeToken(parts[0])
            return if (firstMode != null) {
                val rest = parts.drop(1)
                val (model, effort) = splitModelAndEffort(rest)
                FooterInfo(modeLabel = parts[0], mode = firstMode, model = model, effort = effort)
            } else if (agent == "agy" || (parts.size >= 2 && parts.last().lowercase() in EFFORT_WORDS)) {
                val (model, effort) = splitModelAndEffort(parts)
                FooterInfo(modeLabel = "default", mode = TmuxMode.DEFAULT, model = model, effort = effort)
            } else {
                null
            }
        }

        private fun splitModelAndEffort(parts: List<String>): Pair<String?, String?> {
            if (parts.isEmpty()) return null to null
            return if (parts.size >= 2 && parts.last().lowercase() in EFFORT_WORDS) {
                parts.dropLast(1).joinToString(" · ").takeIf { it.isNotBlank() } to parts.last().lowercase()
            } else {
                parts.joinToString(" · ").takeIf { it.isNotBlank() } to null
            }
        }

        private fun classifyAgyModeToken(token: String): TmuxMode? = when (token.lowercase().trim()) {
            "default" -> TmuxMode.DEFAULT
            "accept-edits", "accept edits" -> TmuxMode.ACCEPT_EDITS
            "auto" -> TmuxMode.AUTO
            "plan" -> TmuxMode.PLAN
            else -> null
        }

        private fun classifyMode(text: String, agent: String?): TmuxMode? {
            val t = text.lowercase().trim()
            return when {
                "bypass" in t -> TmuxMode.BYPASS
                "accept edits" in t || "accept-edits" in t -> TmuxMode.ACCEPT_EDITS
                "plan" in t -> TmuxMode.PLAN
                "auto" in t -> TmuxMode.AUTO
                "manual" in t -> TmuxMode.MANUAL
                "default" in t -> if (agent == "claude") TmuxMode.MANUAL else TmuxMode.DEFAULT
                else -> null
            }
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

/** Ordered Shift+Tab mode cycle for an agent TUI. */
fun modesForAgent(agent: String?): List<TmuxMode> = if (agent == "agy") {
    listOf(TmuxMode.DEFAULT, TmuxMode.ACCEPT_EDITS, TmuxMode.AUTO, TmuxMode.PLAN)
} else {
    listOf(TmuxMode.MANUAL, TmuxMode.ACCEPT_EDITS, TmuxMode.PLAN, TmuxMode.AUTO)
}

/** Expected Shift+Tab (`BTab`) count to reach [target] from [current] in [agent]'s cycle. */
fun btabSteps(agent: String?, current: TmuxMode?, target: TmuxMode): Int {
    if (current == target) return 0
    val cycle = modesForAgent(agent)
    val toIdx = cycle.indexOf(target)
    val fromIdx = current?.let { cycle.indexOf(it) } ?: -1
    if (toIdx < 0 || fromIdx < 0) return 1
    return (toIdx - fromIdx + cycle.size) % cycle.size
}

/** Map a Claude transcript model id (e.g. `claude-opus-5-5`) or alias to one of `opus`, `sonnet`, `haiku`. */
fun claudeModelAlias(raw: String?): String? {
    val t = raw?.lowercase()?.trim() ?: return null
    return when {
        "opus" in t -> "opus"
        "sonnet" in t -> "sonnet"
        "haiku" in t -> "haiku"
        else -> null
    }
}

/** Concise human-friendly model name for headers and chips (e.g. `claude-sonnet-5-5` -> `Sonnet 5.5`). */
fun formatTmuxModelName(agent: String?, rawModel: String?, paneModel: String?, paneEffort: String?): String? {
    if (agent == "agy") {
        val base = paneModel?.takeIf { it.isNotBlank() } ?: rawModel?.takeIf { it.isNotBlank() } ?: return null
        val eff = paneEffort?.takeIf { it.isNotBlank() }
        return if (eff != null && !base.lowercase().contains(eff.lowercase())) "$base · ${eff.replaceFirstChar { it.uppercase() }}" else base
    }
    val raw = rawModel?.trim()?.takeIf { it.isNotBlank() } ?: paneModel?.trim()?.takeIf { it.isNotBlank() } ?: return null
    val low = raw.lowercase()
    val family = when {
        "opus" in low -> "Opus"
        "sonnet" in low -> "Sonnet"
        "haiku" in low -> "Haiku"
        else -> return raw
    }
    val ver = Regex("""(?:opus|sonnet|haiku)-(\d+)(?:-(\d+))?""").find(low)
    return if (ver != null) {
        val major = ver.groupValues[1]
        val minor = ver.groupValues[2]
        if (minor.isNotEmpty() && minor.length <= 2) "$family $major.$minor" else "$family $major"
    } else family
}

/** True when an `agy models` entry matches the model + effort currently displayed in the agy pane footer. */
fun agyModelMatches(modelId: String, displayName: String, paneModel: String?, paneEffort: String?): Boolean {
    val pm = paneModel?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return false
    val dn = displayName.trim().lowercase()
    val id = modelId.trim().lowercase()
    val pe = paneEffort?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
    if (pe != null) {
        if (dn == "$pm ($pe)") return true
        if (dn.startsWith(pm) && (dn.contains("($pe)") || id.endsWith("-$pe"))) return true
        // `xhigh` is displayed as "Extra" in some agy versions
        if (pe == "xhigh" && dn.startsWith(pm) && (dn.contains("extra") || id.endsWith("-xhigh"))) return true
        return false
    }
    return dn == pm || id == pm
}
