package dev.ccpocket.app.ui.tmux

import androidx.compose.runtime.Immutable
import dev.ccpocket.protocol.TMUX_MODE_ACCEPT_EDITS
import dev.ccpocket.protocol.TMUX_MODE_ASK
import dev.ccpocket.protocol.TMUX_MODE_AUTO
import dev.ccpocket.protocol.TMUX_MODE_BYPASS
import dev.ccpocket.protocol.TMUX_MODE_PLAN
import dev.ccpocket.protocol.TmuxAgentState
import dev.ccpocket.protocol.TmuxDialog as ProtocolTmuxDialog

/**
 * Immutable UI snapshot of a tmux-hosted agent pane, combining the daemon's authoritative [TmuxAgentState]
 * with fallback parsing (for older daemons) and any active dialog-refusal state.
 */
@Immutable
data class TmuxLiveState(
    val model: String? = null,
    val modelId: String? = null,
    val effort: String? = null,
    /** Canonical `TMUX_MODE_*` id (`ask`, `accept_edits`, `plan`, `auto`, `bypass`), or null. */
    val mode: String? = null,
    /** Available canonical `TMUX_MODE_*` ids offered by the daemon for this session. */
    val modes: List<String> = emptyList(),
    val busy: Boolean = false,
    val contextPercent: Int? = null,
    val contextTokens: Long? = null,
    val contextWindow: Long? = null,
    val dialog: ProtocolTmuxDialog? = null,
    val dialogRefusedSend: Boolean = false,
    /** Model display names (`Opus 5.5`, ...) the CLI offers; empty on an older daemon. */
    val models: List<String> = emptyList(),
)

/**
 * The last model / effort / mode seen per session. A dialog hides the footer, a restarted daemon may not know the
 * effort yet, a poll may race a redraw: whatever is blank in the newest reading is filled from here, so the chips
 * and the cards never flash back to a placeholder.
 */
object TmuxKnown {
    private class Memo(var model: String? = null, var effort: String? = null, var mode: String? = null)
    private val memo = HashMap<String, Memo>()

    fun merge(id: String, s: TmuxLiveState): TmuxLiveState {
        val m = memo.getOrPut(id) { Memo() }
        s.model?.let { m.model = it }
        s.effort?.let { m.effort = it }
        s.mode?.let { m.mode = it }
        return s.copy(model = s.model ?: m.model, effort = s.effort ?: m.effort, mode = s.mode ?: m.mode)
    }

    fun forget(id: String) { memo.remove(id) }
}

/** Convert a legacy client-parsed [TmuxMode] into a canonical `TMUX_MODE_*` wire id. */
fun TmuxMode.toWireId(): String = when (this) {
    TmuxMode.MANUAL, TmuxMode.DEFAULT -> TMUX_MODE_ASK
    TmuxMode.ACCEPT_EDITS -> TMUX_MODE_ACCEPT_EDITS
    TmuxMode.PLAN -> TMUX_MODE_PLAN
    TmuxMode.AUTO -> TMUX_MODE_AUTO
    TmuxMode.BYPASS -> TMUX_MODE_BYPASS
}

/** Merge daemon [agentState] (preferred) with fallback [parsed] pane text and any [refusedDialog]. */
fun buildTmuxLiveState(
    agent: String?,
    agentState: TmuxAgentState?,
    parsed: TmuxPaneState?,
    refusedDialog: ProtocolTmuxDialog? = null,
): TmuxLiveState {
    if (agentState != null) {
        val dlg = agentState.dialog ?: refusedDialog
        return TmuxLiveState(
            model = agentState.model ?: parsed?.model,
            modelId = agentState.modelId,
            effort = agentState.effort ?: parsed?.effort,
            mode = agentState.mode ?: parsed?.normalizedMode?.toWireId(),
            modes = agentState.modes.ifEmpty { defaultModesFor(agent, agentState.mode) },
            busy = agentState.busy && dlg == null,
            contextPercent = agentState.contextPercent,
            contextTokens = agentState.contextTokens,
            contextWindow = agentState.contextWindow,
            dialog = dlg,
            dialogRefusedSend = refusedDialog != null,
            models = agentState.models,
        )
    }
    val mode = parsed?.normalizedMode?.toWireId()
    val fallbackDlg = refusedDialog ?: parsed?.dialog?.let { d ->
        ProtocolTmuxDialog(
            kind = "selection",
            title = null,
            lines = buildList {
                if (d.text.isNotBlank()) addAll(d.text.lines())
                d.options.forEach { add("${it.key}. ${it.label}") }
            },
        )
    }
    return TmuxLiveState(
        model = parsed?.model,
        effort = parsed?.effort,
        mode = mode,
        modes = defaultModesFor(agent, mode),
        busy = (parsed?.busy == true) && fallbackDlg == null,
        dialog = fallbackDlg,
        dialogRefusedSend = refusedDialog != null,
    )
}

/** Default ordered mode list when an older daemon does not populate [TmuxAgentState.modes]. */
fun defaultModesFor(agent: String?, currentMode: String? = null): List<String> = when (agent) {
    "agy" -> listOf(TMUX_MODE_AUTO, TMUX_MODE_PLAN, TMUX_MODE_ASK, TMUX_MODE_ACCEPT_EDITS)
    // grok's shift+tab cycle: default (ask first) -> plan -> ask (read-only) -> auto-review -> always-approve
    "grok" -> buildList {
        add(TMUX_MODE_ASK); add(TMUX_MODE_PLAN); add(dev.ccpocket.protocol.TMUX_MODE_READ_ONLY); add(TMUX_MODE_AUTO)
        if (currentMode == TMUX_MODE_BYPASS) add(TMUX_MODE_BYPASS)
    }
    else -> buildList {
        add(TMUX_MODE_ASK)
        add(TMUX_MODE_ACCEPT_EDITS)
        add(TMUX_MODE_PLAN)
        add(TMUX_MODE_AUTO)
        if (currentMode == TMUX_MODE_BYPASS) add(TMUX_MODE_BYPASS)
    }
}

/** Format ONLY the model display name (without effort), e.g. `claude-opus-5-5` -> `Opus 5.5`. */
fun formatTmuxModelOnly(agent: String?, stateModel: String?, stateModelId: String?, fallbackRaw: String? = null): String? {
    if (agent == "agy") {
        val raw = stateModel?.takeIf { it.isNotBlank() }
            ?: stateModelId?.takeIf { it.isNotBlank() }
            ?: fallbackRaw?.takeIf { it.isNotBlank() }
            ?: return null
        return stripAgyEffortLabel(raw)
    }
    // Prefer a clean display name already formatted by ClaudeTranscriptState (e.g. "Opus 5.5")
    val direct = stateModel?.trim()?.takeIf { it.isNotBlank() && !it.startsWith("claude-", ignoreCase = true) }
    if (direct != null) return direct
    val raw = stateModelId?.trim()?.takeIf { it.isNotBlank() }
        ?: stateModel?.trim()?.takeIf { it.isNotBlank() }
        ?: fallbackRaw?.trim()?.takeIf { it.isNotBlank() }
        ?: return null
    val low = raw.lowercase()
    val family = when {
        "opus" in low -> "Opus"
        "sonnet" in low -> "Sonnet"
        "haiku" in low -> "Haiku"
        else -> return raw
    }
    val ver = Regex("""(?:opus|sonnet|haiku)[-\s](\d+)(?:[-.](\d+))?""").find(low)
    return if (ver != null) {
        val major = ver.groupValues[1]
        val minor = ver.groupValues[2]
        if (minor.isNotEmpty() && minor.length <= 2) "$family $major.$minor" else "$family $major"
    } else family
}

/** Standard display capitalization for effort identifiers (`xhigh` -> `XHigh`). */
fun formatTmuxEffortDisplay(effort: String?): String? = when (effort?.trim()?.lowercase()) {
    "low" -> "Low"
    "medium" -> "Medium"
    "high" -> "High"
    "xhigh" -> "Extra high"
    "max" -> "Max"
    else -> null
}

/** Single-line model + effort chip label: `"Opus 5.5 · High"` or `"Opus 5.5"`. */
fun formatTmuxModelChip(modelName: String?, effortLabel: String?): String? {
    val m = modelName?.trim()?.takeIf { it.isNotEmpty() }
    val e = effortLabel?.trim()?.takeIf { it.isNotEmpty() }
    return when {
        m != null && e != null -> "$m · $e"
        m != null -> m
        e != null -> e
        else -> null
    }
}

/** Chat header subtitle: `"Ultron · Opus 5.5 · High"`. */
fun formatTmuxHeaderSubtitle(machineName: String?, modelName: String?, effortLabel: String?): String? =
    listOfNotNull(
        machineName?.trim()?.takeIf { it.isNotEmpty() },
        modelName?.trim()?.takeIf { it.isNotEmpty() },
        effortLabel?.trim()?.takeIf { it.isNotEmpty() },
    ).joinToString(" · ").takeIf { it.isNotEmpty() }

/** Home session card single-line summary: `"Opus 5.5 · High · Plan"`. */
fun formatTmuxSessionSummary(modelName: String?, effortLabel: String?, modeLabel: String?): String? =
    listOfNotNull(
        modelName?.trim()?.takeIf { it.isNotEmpty() },
        effortLabel?.trim()?.takeIf { it.isNotEmpty() },
        modeLabel?.trim()?.takeIf { it.isNotEmpty() },
    ).joinToString(" · ").takeIf { it.isNotEmpty() }

/** Grouped Antigravity base model (deduplicating per-effort rows like `Gemini 4 Neon (Low/Medium/High)`). */
@Immutable
data class AgyModelGroup(
    val baseName: String,
    val wireModel: String,
    val efforts: List<String>,
)

private val AGY_PAREN_EFFORT = Regex("""\s*\((low|medium|high|extra|xhigh|max)\)\s*$""", RegexOption.IGNORE_CASE)
private val AGY_ID_EFFORT = Regex("""[-_](low|medium|high|xhigh|max)$""", RegexOption.IGNORE_CASE)
private val EFFORT_ORDER = listOf("low", "medium", "high", "xhigh", "max")

private fun normalizeEffortToken(token: String?): String? = when (token?.trim()?.lowercase()) {
    "low" -> "low"
    "medium" -> "medium"
    "high" -> "high"
    "extra", "xhigh" -> "xhigh"
    "max" -> "max"
    else -> null
}

fun stripAgyEffortLabel(displayName: String): String =
    displayName.replace(AGY_PAREN_EFFORT, "").trim()

/** Group raw `(id, displayName)` pairs from `agy models` into one row per base model with its supported efforts. */
fun groupAgyModels(entries: List<Pair<String, String>>): List<AgyModelGroup> {
    if (entries.isEmpty()) return emptyList()
    data class Acc(val baseName: String, val wireModel: String, val efforts: LinkedHashSet<String>)
    val byKey = LinkedHashMap<String, Acc>()
    entries.forEach { (id, rawName) ->
        val cleanName = stripAgyEffortLabel(rawName).ifBlank { id }
        val key = cleanName.lowercase()
        val effFromName = AGY_PAREN_EFFORT.find(rawName)?.groupValues?.get(1)?.let(::normalizeEffortToken)
        val effFromId = AGY_ID_EFFORT.find(id)?.groupValues?.get(1)?.let(::normalizeEffortToken)
        val eff = effFromName ?: effFromId
        val wire = if (eff != null) cleanName else id
        val acc = byKey.getOrPut(key) { Acc(cleanName, wire, LinkedHashSet()) }
        if (eff != null) acc.efforts.add(eff)
    }
    return byKey.values.map { acc ->
        val sorted = acc.efforts.sortedBy { EFFORT_ORDER.indexOf(it).let { i -> if (i < 0) 99 else i } }
        AgyModelGroup(baseName = acc.baseName, wireModel = acc.wireModel, efforts = sorted)
    }
}

/** Effort stops to offer in the Effort sub-sheet for the active agent and model. */
fun supportedEffortsFor(
    agent: String?,
    activeModel: String?,
    agyGroups: List<AgyModelGroup> = emptyList(),
    currentEffort: String? = null,
): List<String> {
    val cur = normalizeEffortToken(currentEffort)
    if (agent == "agy") {
        val matched = activeModel?.let { m ->
            val normM = stripAgyEffortLabel(m).lowercase()
            agyGroups.firstOrNull { it.baseName.lowercase() == normM }
        }
        val base = matched?.efforts?.takeIf { it.isNotEmpty() } ?: listOf("low", "medium", "high", "xhigh")
        return if (cur != null && cur !in base) (base + cur).sortedBy { EFFORT_ORDER.indexOf(it) } else base
    }
    // Claude: Low / Medium / High / XHigh / Max (matches Claude 2.1.336 /effort slider)
    val base = listOf("low", "medium", "high", "xhigh", "max")
    return if (cur != null && cur !in base) base + cur else base
}

/** True when [group] corresponds to the currently active agy model. */
fun agyGroupMatches(group: AgyModelGroup, activeModel: String?): Boolean {
    val m = activeModel?.trim()?.takeIf { it.isNotEmpty() }?.let(::stripAgyEffortLabel)?.lowercase() ?: return false
    return group.baseName.lowercase() == m || group.wireModel.lowercase() == m
}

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
                .filter { l -> l.any { c -> c.isLetterOrDigit() } }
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

/**
 * The three Claude rows of the model sheet with their versions, as the CLI reports them (`Opus 5.5`): the daemon's
 * [reported] list, else the bare family names with the running model's version on its own row.
 */
fun claudeSheetModels(reported: List<String>, current: String?): List<String> {
    val byFamily = LinkedHashMap<String, String>()
    listOf("opus", "sonnet", "haiku").forEach { fam ->
        val named = reported.firstOrNull { claudeModelAlias(it) == fam }
            ?: current?.takeIf { claudeModelAlias(it) == fam }?.let { formatTmuxModelOnly("claude", it, null) }
        byFamily[fam] = named ?: fam.replaceFirstChar { it.uppercase() }
    }
    return byFamily.values.toList()
}

// ── Dialog card cleaning ─────────────────────────────────────────────────────────────────────────────────────
// The daemon hands the phone a TUI dialog nearly verbatim (footer hints, a status line, "4. Chat about this"
// as a title, "(Persist to settings.json)"). The card shows none of that jargon: a real title, short option
// labels and the command in its own box. The full original option text stays reachable (long-press).

enum class DialogOptionKind { YES, NO, ALWAYS_CHAT, ALWAYS, OTHER }

data class CleanDialogOption(
    val index: Int,
    val kind: DialogOptionKind,
    /** Short text for [DialogOptionKind.OTHER]; unused (localized in the UI) for the recognised kinds. */
    val text: String,
    /** The terminal's full wording, shown on long-press. */
    val full: String,
    val description: String?,
    val selected: Boolean,
    val current: Boolean,
)

data class CleanDialog(
    /** The question, or null when the pane offered nothing usable (the UI then says "Choose an option"). */
    val title: String?,
    /** A category chip such as "Color" (the CLI's `☐ Color` header). */
    val tag: String?,
    /** The command/file the agent asks permission for, shown in a mono box. */
    val command: String?,
    /** Plain context text (not a command). */
    val body: String?,
    val options: List<CleanDialogOption>,
)

private val DIALOG_HINT = Regex(
    """(?i)(enter to (select|confirm|submit)|esc(ape)? to (cancel|go back|exit)|to navigate|↑/↓|↑↓|tab to (amend|cycle)|press (enter|esc)|ctrl\+\w to)""",
)
private val DIALOG_STATUS_LINE = Regex("""(?i).*\s·\s(low|medium|high|extra high|xhigh|max)\s*$""")
private val DIALOG_NUMBERED = Regex("""^\s*[❯>›]?\s*\d+[.)]\s+""")
private val DIALOG_TAG_GLYPH = Regex("""^[☐☒□■✔✓]\s*""")
private val DIALOG_PERSIST = Regex("""\s*\((persist|saved?|stored)[^)]*\)\s*$""", RegexOption.IGNORE_CASE)
private val DIALOG_YES = Regex("""^yes(,? (run|proceed|allow|continue|approve|go ahead)( \w+){0,3})?$""", RegexOption.IGNORE_CASE)
private val DIALOG_NO = Regex("""^no(,? (cancel|deny|stop|reject|don't run)( \w+){0,3})?$""", RegexOption.IGNORE_CASE)
private val DIALOG_THIS_CHAT = Regex("""(this|current) (conversation|chat|session)|during this session""", RegexOption.IGNORE_CASE)

private fun isDialogJunk(line: String): Boolean {
    val t = line.trim()
    return t.isEmpty() || DIALOG_HINT.containsMatchIn(t) || DIALOG_STATUS_LINE.matches(t) || t.all { !it.isLetterOrDigit() }
}

private fun sentence(s: String): String = s.trim().trimEnd('.', ':').trim().let { if (it.isEmpty()) it else it[0].uppercaseChar() + it.substring(1) }

fun cleanDialogOption(o: dev.ccpocket.protocol.TmuxDialogOption): CleanDialogOption {
    val full = o.label.trim()
    val stripped = full.replace(DIALOG_PERSIST, "").trimEnd('.').trim()
    val l = stripped.lowercase()
    val kind = when {
        l.startsWith("yes") && (l.contains("always") || l.contains("don't ask again")) ->
            if (DIALOG_THIS_CHAT.containsMatchIn(l)) DialogOptionKind.ALWAYS_CHAT else DialogOptionKind.ALWAYS
        DIALOG_YES.matches(stripped) -> DialogOptionKind.YES
        DIALOG_NO.matches(stripped) -> DialogOptionKind.NO
        else -> DialogOptionKind.OTHER
    }
    return CleanDialogOption(o.index, kind, sentence(stripped), full, o.description?.trim()?.takeIf { it.isNotEmpty() }, o.selected, o.current)
}

fun cleanDialog(d: dev.ccpocket.protocol.TmuxDialog): CleanDialog {
    val options = d.options.map(::cleanDialogOption)
    fun usable(raw: String?): String? {
        val t = raw?.trim()?.replace(DIALOG_NUMBERED, "")?.trim().orEmpty()
        return t.takeIf { it.isNotEmpty() && !isDialogJunk(it) && !DIALOG_NUMBERED.containsMatchIn(raw.orEmpty()) }
    }
    val title = (if (options.size >= 2) usable(d.question) ?: usable(d.title) else usable(d.title))
    val src = (d.detail?.takeIf { it.isNotBlank() }?.lines()
        ?: d.lines.filterIndexed { i, line -> !(i == 0 && line.equals(d.title, ignoreCase = true)) })
    var tag: String? = null
    var command: String? = null
    var inCommand = false
    val body = mutableListOf<String>()
    for (raw in src) {
        val line = raw.trim()
        if (isDialogJunk(line) || DIALOG_NUMBERED.containsMatchIn(line)) continue
        if (title != null && line.equals(title, ignoreCase = true)) continue
        when {
            DIALOG_TAG_GLYPH.containsMatchIn(line) -> tag = line.replace(DIALOG_TAG_GLYPH, "").trim().trimEnd('.')
            line.startsWith("Requesting permission for", ignoreCase = true) -> {
                inCommand = true
                line.substringAfter(':', "").trim().takeIf { it.isNotEmpty() }?.let { command = it }
            }
            inCommand -> command = command?.let { it + "\n" + line } ?: line
            else -> body += line
        }
    }
    return CleanDialog(title, tag, command, body.joinToString("\n").takeIf { it.isNotBlank() }, options)
}
