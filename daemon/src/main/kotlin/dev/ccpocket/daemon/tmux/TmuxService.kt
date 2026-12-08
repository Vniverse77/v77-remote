package dev.ccpocket.daemon.tmux

import dev.ccpocket.protocol.ChooseTmuxOption
import dev.ccpocket.protocol.ReadTmux
import dev.ccpocket.protocol.SendTmux
import dev.ccpocket.protocol.SetTmuxMode
import dev.ccpocket.protocol.SetTmuxModel
import dev.ccpocket.protocol.TMUX_KEYS
import dev.ccpocket.protocol.TMUX_MODE_BYPASS
import dev.ccpocket.protocol.TmuxAgentState
import dev.ccpocket.protocol.TmuxScreen
import dev.ccpocket.protocol.TmuxSession
import dev.ccpocket.protocol.TmuxStateReply
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Mirrors the tmux sessions of the daemon's user (V77 tmux attach): lists every live tmux server socket,
 * reads a pane as plain text and types into it. Input only ever comes from a phone request; nothing here
 * sends keys on its own. A session id is re-resolved against the live list on every call, so a phone can
 * never address an arbitrary socket path.
 */
class TmuxService(
    private val tmux: String = System.getenv("V77_TMUX_BIN") ?: "tmux",
    private val socketDir: () -> Path? = ::defaultSocketDir,
    /** Where claude transcripts live (tests point it at a temp dir). */
    private val claudeProjects: () -> Path = dev.ccpocket.daemon.disk.ProjectPaths::projectsRoot,
    /** Claude's user settings file (only its `effortLevel` is read; tests point it at a temp file). */
    private val claudeSettings: () -> Path = { Path.of(System.getenv("CLAUDE_CONFIG_DIR") ?: (System.getProperty("user.home") + "/.claude"), "settings.json") },
    /** The owner's --grok-bin, for sessions the phone starts ([start]). */
    private val grokBin: String? = null,
    /** grok's home (`~/.grok`); tests point it at a temp dir. */
    private val grokHome: () -> Path = dev.ccpocket.daemon.grok.GrokTranscript::grokHome,
) {
    /** One switch/typing operation per session at a time, so a model switch never interleaves with typed text. */
    private val locks = ConcurrentHashMap<String, Mutex>()

    /** Serializes [start]: choosing the next free `grok-N` and creating it must not interleave. */
    private val startLock = Mutex()

    /** Sessions where THIS daemon opened an agy picker and has not closed it yet: the only picker we auto-escape. */
    internal val ownPickers: MutableSet<String> = ConcurrentHashMap.newKeySet()

    suspend fun list(): List<TmuxSession> = withContext(Dispatchers.IO) { listBlocking() }

    private fun listBlocking(): List<TmuxSession> {
        val dir = socketDir() ?: return emptyList()
        val sockets = runCatching { Files.list(dir).use { s -> s.filter { !Files.isDirectory(it) }.toList() } }
            .getOrDefault(emptyList())
        return sockets.sortedBy { order(it.fileName.toString()) }.flatMap { sock ->
            val name = sock.fileName.toString()
            val out = run(listOf(tmux, "-S", sock.toString(), "list-sessions", "-F",
                "#{session_name}\t#{session_attached}\t#{pane_current_path}\t#{pane_pid}")) ?: return@flatMap emptyList()
            out.lines().filter { it.isNotBlank() }.map { line ->
                val p = line.split('\t')
                val session = p[0]
                val hosted = p.getOrNull(3)?.trim()?.toLongOrNull()?.let { agentOfPane(it) }
                val agent = hosted?.agent ?: agentOf(name)
                val screen = run(listOf(tmux, "-S", sock.toString(), "capture-pane", "-p", "-t", "=$session:"))
                TmuxSession(
                    id = "$name:$session",
                    label = labelOf(name, session),
                    socket = name,
                    session = session,
                    agent = agent,
                    attached = (p.getOrNull(1)?.toIntOrNull() ?: 0) > 0,
                    cwd = p.getOrNull(2)?.takeIf { it.isNotBlank() },
                    sessionId = hosted?.sessionId,
                    workdir = hosted?.workdir,
                    state = screen?.let { stateOf(agent, it, hosted?.workdir ?: p.getOrNull(2), hosted?.sessionId) },
                )
            }
        }
    }

    /** The agent process hosted by a pane. */
    internal data class Hosted(val agent: String, val sessionId: String?, val workdir: String?)

    private val lastMode = ConcurrentHashMap<String, String>()
    private val lastEffort = ConcurrentHashMap<String, String>()
    private val lastModel = ConcurrentHashMap<String, String>()
    private val effortScan = ConcurrentHashMap<Path, Pair<Long, String?>>()

    /** Claude model display names last read from the CLI's own `/model` picker (survives until the daemon restarts). */
    @Volatile private var pickerModels: List<String> = emptyList()
    @Volatile private var knownModelsCache: Pair<Long, Map<String, String>>? = null

    /** Pane text + transcript -> [TmuxAgentState]. Claude's model, effort and context usage are not (reliably) on
     *  the pane, so they come from the transcript, the CLI's settings and what this daemon saw last: never from typing. */
    internal fun stateOf(agent: String?, screen: String, workdir: String?, sessionId: String?): TmuxAgentState? {
        val parsed = PaneParser.parse(agent, screen) ?: return null
        // The mode footer / effort badge are hidden while a dialog covers the pane: keep showing the last seen values.
        val key = "$agent:${sessionId ?: workdir}"
        if (agent != "claude") {
            val base = parsed.copy(mode = parsed.mode ?: lastMode[key], effort = parsed.effort ?: lastEffort[key])
            parsed.mode?.let { lastMode[key] = it }
            parsed.effort?.let { lastEffort[key] = it }
            return base
        }
        parsed.dialog?.takeIf { it.kind == "model_picker" }?.options?.let(::rememberPickerModels)
        val transcript = ClaudeTranscriptState.transcriptFor(workdir, sessionId, claudeProjects())
        val info = transcript?.let { ClaudeTranscriptState.read(it) }
        val effort = parsed.effort
            ?: transcript?.let { transcriptEffort(it) }
            ?: lastEffort[key]
            ?: settingsEffort()
        val mode = parsed.mode ?: lastMode[key] ?: transcript?.let { ClaudeTranscriptState.readMode(it) }
        val model = info?.displayName ?: PaneParser.claudeBannerModel(screen) ?: lastModel[key]
        mode?.let { lastMode[key] = it }
        effort?.let { lastEffort[key] = it }
        model?.let { lastModel[key] = it }
        return parsed.copy(
            mode = mode, effort = effort, model = model, modelId = info?.modelId,
            modes = if (mode == dev.ccpocket.protocol.TMUX_MODE_BYPASS && mode !in parsed.modes) parsed.modes + mode else parsed.modes,
            contextTokens = info?.tokens, contextWindow = info?.window, contextPercent = info?.percent,
            models = claudeModels(model),
        )
    }

    private fun transcriptEffort(file: Path): String? {
        val size = runCatching { Files.size(file) }.getOrDefault(-1L)
        effortScan[file]?.let { if (it.first == size) return it.second }
        return ClaudeTranscriptState.readEffort(file).also { effortScan[file] = size to it }
    }

    private fun settingsEffort(): String? = System.getenv("CLAUDE_CODE_EFFORT_LEVEL")?.let(PaneParser::normalizeEffort)
        ?: runCatching {
            val el = kotlinx.serialization.json.Json.parseToJsonElement(Files.readString(claudeSettings()))
            (el as? kotlinx.serialization.json.JsonObject)?.get("effortLevel")
                ?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }?.let(PaneParser::normalizeEffort)
        }.getOrNull()

    private fun rememberPickerModels(options: List<dev.ccpocket.protocol.TmuxDialogOption>) {
        val names = options.map { it.label }.filter { Regex("""^(Opus|Sonnet|Haiku) \d""").containsMatchIn(it) }
        if (names.isNotEmpty()) pickerModels = names
    }

    /** `Opus 5.5` / `Sonnet 5.5` / `Haiku 5.5` as the CLI reports them; a family never seen keeps its bare name. */
    private fun claudeModels(current: String?): List<String> {
        pickerModels.takeIf { it.isNotEmpty() }?.let { return it }
        val now = System.currentTimeMillis()
        val cached = knownModelsCache?.takeIf { now - it.first < 300_000 }?.second
            ?: ClaudeTranscriptState.knownModels(claudeProjects()).also { knownModelsCache = now to it }
        return listOf("opus", "sonnet", "haiku").map { fam ->
            val seen = cached[fam]
            val cur = current?.takeIf { it.startsWith(fam, ignoreCase = true) }
            cur ?: seen ?: fam.replaceFirstChar { it.uppercase() }
        }
    }

    /** claude/agy/codex process in the pane's process tree (conversation id from argv, cwd from /proc); null when none. */
    private fun agentOfPane(panePid: Long): Hosted? = runCatching {
        val root = ProcessHandle.of(panePid).orElse(null) ?: return null
        (sequenceOf(root) + root.descendants().toList().asSequence()).forEach { h ->
            // argv[0] from /proc: ~/.local/bin/claude is a symlink to a versioned binary, so the resolved
            // command's basename can be a version number rather than "claude"
            val argv = runCatching { Files.readAllBytes(Path.of("/proc/${h.pid()}/cmdline")).toString(Charsets.UTF_8).split(Char(0)).filter { it.isNotEmpty() } }
                .getOrDefault(emptyList())
            val name = (argv.firstOrNull() ?: h.info().command().orElse("")).substringAfterLast('/')
            if (name != "claude" && name != "agy" && name != "codex" && name != "grok") return@forEach
            val args = argv.drop(1)
            val cwd = runCatching { Files.readSymbolicLink(Path.of("/proc/${h.pid()}/cwd")).toString() }.getOrNull()
            val startMs = h.info().startInstant().map { it.toEpochMilli() }.orElse(0L)
            val id = if (name == "grok") {
                // `--resume` may name a title rather than an id: only a session uuid is trusted from argv
                parseConversationId(args)?.takeIf { dev.ccpocket.daemon.grok.GrokTranscript.isSessionId(it) }
                    ?: inferGrokSession(grokHome(), h, cwd, startMs)
            } else parseConversationId(args) ?: when (name) {
                "agy" -> inferAgyConversation(agyConversationsDir(), h.pid(), startMs)
                "claude" -> inferClaudeSession(claudeProjects(), cwd, h.pid(), startMs)
                else -> null
            }
            return Hosted(name, id, cwd)
        }
        null
    }.getOrNull()

    suspend fun read(req: ReadTmux): TmuxScreen = withContext(Dispatchers.IO) {
        val target = resolve(req.id) ?: return@withContext TmuxScreen(req.id, error = "tmux session not found")
        val history = req.history.coerceIn(0, 2000)
        val text = run(listOf(tmux, "-S", target.socket, "capture-pane", "-p", "-J", "-t", target.pane, "-S", "-$history"))
            ?: return@withContext TmuxScreen(req.id, error = "could not read the tmux pane")
        val size = run(listOf(tmux, "-S", target.socket, "display-message", "-p", "-t", target.pane, "#{pane_width} #{pane_height}"))
            ?.trim()?.split(' ')
        TmuxScreen(
            id = req.id,
            text = text.trimEnd('\n', ' '),
            cols = size?.getOrNull(0)?.toIntOrNull() ?: 0,
            rows = size?.getOrNull(1)?.toIntOrNull() ?: 0,
            state = target.live.state,
        )
    }

    /** Types [req] into the pane. Returns an error message, or null on success. */
    suspend fun send(req: SendTmux): String? = withContext(Dispatchers.IO) {
        val target = resolve(req.id) ?: return@withContext "tmux session not found"
        locks.getOrPut(req.id) { Mutex() }.withLock { sendLocked(req, target) }
    }

    private fun sendLocked(req: SendTmux, target: Target): String? {
        // Exit tmux copy-mode if a desktop viewer left the pane scrolled back, otherwise send-keys is swallowed.
        if (run(listOf(tmux, "-S", target.socket, "display-message", "-p", "-t", target.pane, "#{pane_in_mode}"))?.trim() == "1") {
            run(listOf(tmux, "-S", target.socket, "copy-mode", "-q", "-t", target.pane))
        }
        val base = listOf(tmux, "-S", target.socket, "send-keys", "-t", target.pane)
        val hasText = !req.text.isNullOrEmpty()
        if (hasText) guardDialog(req.id, target, base)?.let { return it }
        req.key?.let { key ->
            if (key !in TMUX_KEYS) return "key not allowed: $key"
            run(base + key) ?: return "send-keys failed"
        }
        req.text?.takeIf { it.isNotEmpty() }?.let { text ->
            if (text.length > MAX_TEXT) return "text too long"
            run(base + listOf("-l", "--", text)) ?: return "send-keys failed"
        }
        if (req.enter) {
            // Brief settle after literal text so TUI input/autocomplete never treats text+Enter as a paste burst.
            if (hasText) Thread.sleep(250)
            run(base + "Enter") ?: return "send-keys failed"
        }
        return null
    }

    /**
     * Dialog guard (typed text must never land in a picker's search box or a selection dialog). Returns the
     * refusal, or null when the pane is free for text. The one dialog closed automatically is the agy model
     * picker THIS daemon left open ([ownPickers]); every other dialog is the agent's and the phone has to show
     * it as a card ([TmuxAgentState.dialog]) and answer it with keys.
     */
    private fun guardDialog(id: String, target: Target, base: List<String>): String? {
        val screen = run(listOf(tmux, "-S", target.socket, "capture-pane", "-p", "-t", target.pane)) ?: return null
        val dialog = PaneParser.parse(target.live.agent, screen)?.dialog ?: return null
        if (dialog.kind == "model_picker" && target.live.agent == "agy" && id in ownPickers) {
            repeat(2) { run(base + "Escape"); Thread.sleep(150) }
            ownPickers.remove(id)
            val after = run(listOf(tmux, "-S", target.socket, "capture-pane", "-p", "-t", target.pane)) ?: return null
            if (PaneParser.parse(target.live.agent, after)?.dialog == null) return null
        }
        return DIALOG_OPEN
    }

    // ── model / effort / mode switching (daemon drives the CLI's own dialogs) ──────────────────────────────────

    /** Switch the model and/or effort of an agy or claude pane, session-only, and verify it from the screen. */
    suspend fun setModel(req: SetTmuxModel): TmuxStateReply = withContext(Dispatchers.IO) {
        val target = resolve(req.id) ?: return@withContext TmuxStateReply(req.id, false, "tmux session not found")
        locks.getOrPut(req.id) { Mutex() }.withLock {
            val r = runCatching {
                when (target.live.agent) {
                    "agy" -> switchAgy(req, target)
                    "claude" -> switchClaude(req, target)
                    // grok's `/model <id> <effort>` also rewrites its global default (~/.grok/config.toml [models]),
                    // so it is never typed on the owner's behalf; switch in the pane itself.
                    "grok" -> GROK_MODEL_REFUSAL
                    else -> "model switching is only supported for claude and agy panes"
                }
            }.getOrElse { "switch failed: ${it.message}" }
            val state = captureState(target)
            TmuxStateReply(req.id, r == null, r, state)
        }
    }

    /** Cycle shift+tab until the footer shows [req]'s mode; fails when the CLI's cycle never reaches it. */
    suspend fun setMode(req: SetTmuxMode): TmuxStateReply = withContext(Dispatchers.IO) {
        val target = resolve(req.id) ?: return@withContext TmuxStateReply(req.id, false, "tmux session not found")
        locks.getOrPut(req.id) { Mutex() }.withLock {
            val err = runCatching { cycleMode(req.mode, target) }.getOrElse { "mode switch failed: ${it.message}" }
            TmuxStateReply(req.id, err == null, err, captureState(target))
        }
    }

    /**
     * Answer the open numbered dialog: move the cursor to row [req].index with Up/Down, check on a fresh capture
     * that it really is there, press Enter, and re-read the pane to see that the dialog reacted.
     */
    suspend fun choose(req: ChooseTmuxOption): TmuxStateReply = withContext(Dispatchers.IO) {
        val target = resolve(req.id) ?: return@withContext TmuxStateReply(req.id, false, "tmux session not found")
        locks.getOrPut(req.id) { Mutex() }.withLock {
            val err = runCatching { chooseLocked(req.index, target) }.getOrElse { "choice failed: ${it.message}" }
            TmuxStateReply(req.id, err == null, err, captureState(target))
        }
    }

    private fun chooseLocked(index: Int, target: Target): String? {
        val agent = target.live.agent
        val before = capture(target)
        if (agent == "grok") {
            // grok's dialogs show no cursor: each row has a one-key shortcut, pressed directly
            val rows = PaneParser.grokHotkeyRows(before.lines())
            if (rows.isNotEmpty()) {
                val row = rows.getOrNull(index) ?: return "option ${index + 1} does not exist"
                literal(target, row.key)
                waitFor(target, 3500) { it != before } ?: return "the dialog did not react to the choice"
                return null
            }
        }
        val options = PaneParser.parse(agent, before)?.dialog?.options.orEmpty()
        if (options.isEmpty()) return "no numbered dialog is open"
        if (index !in options.indices) return "option ${index + 1} does not exist"
        val cursor = options.indexOfFirst { it.selected }
        if (cursor < 0) return "cannot see the dialog cursor"
        moveBy(target, index - cursor)
        val at = waitFor(target, 2500) { s -> PaneParser.parse(agent, s)?.dialog?.options?.getOrNull(index)?.selected == true }
            ?: return "could not move the cursor to option ${index + 1}"
        keys(target, "Enter")
        waitFor(target, 3500) { it != at } ?: return "the dialog did not react to the choice"
        return null
    }

    private fun keys(target: Target, vararg k: String) { run(listOf(tmux, "-S", target.socket, "send-keys", "-t", target.pane) + k) }
    private fun literal(target: Target, text: String) { run(listOf(tmux, "-S", target.socket, "send-keys", "-t", target.pane, "-l", "--", text)) }
    private fun capture(target: Target): String = run(listOf(tmux, "-S", target.socket, "capture-pane", "-p", "-t", target.pane)) ?: ""
    private fun captureState(target: Target): TmuxAgentState? =
        stateOf(target.live.agent, capture(target), target.live.workdir ?: target.live.cwd, target.live.sessionId)

    private fun waitFor(target: Target, timeoutMs: Long = 4000, until: (String) -> Boolean): String? {
        val end = System.currentTimeMillis() + timeoutMs
        while (true) {
            val s = capture(target)
            if (until(s)) return s
            if (System.currentTimeMillis() > end) return null
            Thread.sleep(120)
        }
    }

    private fun closePicker(target: Target, id: String) {
        repeat(3) {
            if (PaneParser.parse(target.live.agent, capture(target))?.dialog == null) return@repeat
            keys(target, "Escape"); Thread.sleep(200)
        }
        if (PaneParser.parse(target.live.agent, capture(target))?.dialog == null) ownPickers.remove(id)
    }

    /** Refuses when a dialog (other than our own leftover agy picker) is open or the agent is mid-turn. */
    private fun precheck(target: Target, id: String): String? {
        val state = PaneParser.parse(target.live.agent, capture(target)) ?: return "pane is empty"
        if (state.dialog != null) {
            if (state.dialog!!.kind == "model_picker" && target.live.agent == "agy" && id in ownPickers) closePicker(target, id)
            else return DIALOG_OPEN
            if (PaneParser.parse(target.live.agent, capture(target))?.dialog != null) return DIALOG_OPEN
        }
        if (state.busy) return "agent is busy — wait for the turn to finish"
        return null
    }

    private fun moveBy(target: Target, delta: Int) {
        if (delta > 0) repeat(delta) { keys(target, "Down"); Thread.sleep(60) }
        if (delta < 0) repeat(-delta) { keys(target, "Up"); Thread.sleep(60) }
    }

    /** Left to the first stop, then Right [index] times (the slider's labels are read from the screen). */
    private fun setSlider(target: Target, labels: List<String>, want: String) {
        val idx = labels.indexOf(want)
        repeat(labels.size) { keys(target, "Left"); Thread.sleep(50) }
        repeat(idx) { keys(target, "Right"); Thread.sleep(50) }
    }

    private fun switchAgy(req: SetTmuxModel, target: Target): String? {
        val id = req.id
        precheck(target, id)?.let { return it }
        val wantEffort = PaneParser.normalizeEffort(req.effort) ?: req.model?.let(PaneParser::effortSuffix)
        if (req.model.isNullOrBlank() && wantEffort == null) return "nothing to change"
        val query = req.model?.takeIf { it.isNotBlank() }?.let(PaneParser::agyModelQuery)
        ownPickers.add(id)
        try {
            keys(target, "-l", "/model") // never type the model into the command line: agy opens a picker and the text lands in its search box
            Thread.sleep(250); keys(target, "Enter")
            val picker = waitFor(target) { "Switch Model" in it } ?: run { closePicker(target, id); return "the /model picker did not open" }
            var screen = picker
            var chosen: String? = null
            if (!query.isNullOrBlank()) {
                literal(target, query); Thread.sleep(350)
                screen = capture(target)
                val rows = agyPickerRows(screen)
                if (rows.labels.isEmpty()) { closePicker(target, id); return "no model matches \"$query\"" }
                val pick = rows.labels.indexOfFirst { norm(it) == norm(query) }.takeIf { it >= 0 } ?: 0
                moveBy(target, pick - rows.cursor)
                chosen = rows.labels[pick]
                Thread.sleep(150); screen = capture(target)
            }
            if (wantEffort != null) {
                val labels = PaneParser.sliderLabels(screen)
                if (wantEffort !in labels) { closePicker(target, id); return "effort \"$wantEffort\" is not available for this model (${labels.joinToString("/")})" }
                setSlider(target, labels, wantEffort)
            }
            keys(target, "Enter")
            waitFor(target) { "Switch Model" !in it } ?: run { closePicker(target, id); return "the picker did not close" }
            val state = captureState(target)
            if (state?.dialog != null) { closePicker(target, id); return DIALOG_OPEN }
            if (chosen != null && state?.model?.let(::norm) != norm(chosen)) return "switch not confirmed: footer shows ${state?.model}"
            if (wantEffort != null && state?.effort != wantEffort) return "effort not confirmed: footer shows ${state?.effort}"
            return null
        } finally {
            if (PaneParser.parse("agy", capture(target))?.dialog == null) ownPickers.remove(id) else closePicker(target, id)
        }
    }

    private fun norm(s: String) = s.lowercase().replace(Regex("""\(current\)"""), "").replace(Regex("[^a-z0-9.]+"), " ").trim()

    /** Rows of the agy `Switch Model` list (between the Search rule and the Effort slider). */
    internal fun agyPickerRows(screen: String): PaneParser.PickerRows {
        val lines = screen.lines()
        val start = lines.indexOfFirst { it.trim().startsWith("Search:") }
        if (start < 0) return PaneParser.PickerRows(emptyList(), 0)
        val labels = ArrayList<String>()
        var cursor = 0
        for (l in lines.drop(start + 1)) {
            val t = l.trim()
            if (t.isEmpty() || t.all { it in "─━-" }) continue
            if (t.startsWith("Effort") || t.startsWith("Keyboard:")) break
            val marked = t.startsWith(">")
            val label = t.removePrefix(">").replace("(current)", "").trim()
            if (marked) cursor = labels.size
            labels.add(label)
        }
        return PaneParser.PickerRows(labels, cursor)
    }

    private fun switchClaude(req: SetTmuxModel, target: Target): String? {
        val id = req.id
        precheck(target, id)?.let { return it }
        val wantEffort = PaneParser.normalizeEffort(req.effort)
        if (req.model.isNullOrBlank() && wantEffort == null) return "nothing to change"
        if (!req.model.isNullOrBlank()) {
            // `/model` WITHOUT an argument opens the picker; `/model <alias>` would save the choice as the user's
            // default for new sessions, the picker's `s` key switches this session only.
            keys(target, "-l", "/model"); Thread.sleep(250); keys(target, "Enter")
            val picker = waitFor(target) { "Select model" in it } ?: return "the /model picker did not open"
            val rows = PaneParser.claudePickerRows(picker)
            if (rows == null) { keys(target, "Escape"); return "could not read the model picker" }
            rememberPickerModels(rows.labels.mapIndexed { n, l -> dev.ccpocket.protocol.TmuxDialogOption(n, l) })
            val row = PaneParser.claudeRowFor(rows.labels, req.model!!)
            if (row < 0) { keys(target, "Escape"); return "model \"${req.model}\" is not in the picker (${rows.labels.joinToString(", ")})" }
            moveBy(target, row - rows.cursor)
            Thread.sleep(150)
            keys(target, "s")
            var after = waitFor(target) { "Select model" !in it } ?: run { keys(target, "Escape"); return "the picker did not close" }
            // A long conversation is cached for the current model: the CLI asks "Switch model?" first. The user already
            // chose the model on the phone, so accept the pre-selected "Yes" row.
            if ("Switch model?" in after) {
                if (Regex("""❯\s*1\.\s*Yes""").containsMatchIn(after)) keys(target, "Enter") else { keys(target, "Escape"); return "switch not confirmed" }
                after = waitFor(target) { "Switch model?" !in it } ?: run { keys(target, "Escape"); return "the switch confirmation did not close" }
            }
            if ("this session only" !in after && "Kept model" !in after) return "switch not confirmed"
        }
        if (wantEffort != null) {
            keys(target, "-l", "/effort"); Thread.sleep(250); keys(target, "Enter")
            val slider = waitFor(target) { "to use this session only" in it || "s to use this session" in it } ?: return "the /effort slider did not open"
            val labels = PaneParser.sliderLabels(slider)
            if (wantEffort !in labels) { keys(target, "Escape"); return "effort \"$wantEffort\" is not available (${labels.joinToString("/")})" }
            setSlider(target, labels, wantEffort)
            Thread.sleep(150)
            keys(target, "s")
            waitFor(target) { "to use this session only" !in it } ?: run { keys(target, "Escape"); return "the slider did not close" }
            Thread.sleep(300)
            val state = captureState(target)
            if (state?.effort != wantEffort) return "effort not confirmed: pane shows ${state?.effort}"
        }
        return null
    }

    private fun cycleMode(mode: String, target: Target): String? {
        val agent = target.live.agent
        if (agent == "grok") return cycleGrokMode(mode, target)
        if (agent != "claude" && agent != "agy") return "mode switching is only supported for claude, agy and grok panes"
        val first = PaneParser.parse(agent, capture(target)) ?: return "pane is empty"
        if (first.dialog != null) return DIALOG_OPEN
        val start = first.mode ?: return "the pane shows no mode"
        if (start == mode) return null
        if (mode == TMUX_MODE_BYPASS && agent == "claude" && start != TMUX_MODE_BYPASS) {
            // only offered by a session started with bypass allowed: the cycle tells (we walk it fully below)
        }
        val seen = arrayListOf(start)
        repeat(8) {
            keys(target, "BTab"); Thread.sleep(350)
            val cur = PaneParser.parse(agent, capture(target))?.mode
            if (cur == mode) return null
            if (cur == null) return@repeat
            if (cur == start) return "mode \"$mode\" is not available in this session (cycle: ${seen.joinToString(" > ")})"
            seen.add(cur)
        }
        return "mode \"$mode\" not reached (cycle: ${seen.joinToString(" > ")})"
    }

    /**
     * Start [agent] (only `grok` today) in a new detached tmux session on its own socket, in [workdir]. Never with an
     * auto-approve flag. Answers once tmux reports the session, with the pane state read a moment later.
     */
    suspend fun start(agent: String, workdir: String): TmuxStateReply = withContext(Dispatchers.IO) {
        if (agent != "grok") return@withContext TmuxStateReply("", false, "starting a tmux session is only supported for grok")
        val exe = runCatching { dev.ccpocket.daemon.grok.GrokLauncher.resolveExecutable(grokBin) }.getOrElse {
            return@withContext TmuxStateReply("", false, dev.ccpocket.daemon.grok.GrokLauncher.NOT_FOUND)
        }
        val socket = dev.ccpocket.daemon.grok.GrokLauncher.TMUX_SOCKET
        // picking grok-N and creating it is one step: two starts at once must not race for the same name, and
        // tmux itself refuses a duplicate name (new-session fails), so a clash with an outside start retries
        val name = startLock.withLock {
            var created: String? = null
            for (attempt in 0 until 5) {
                val existing = run(listOf(tmux, "-L", socket, "list-sessions", "-F", "#{session_name}"))?.lines()?.toSet().orEmpty()
                val candidate = nextGrokSessionName(existing)
                if (run(dev.ccpocket.daemon.grok.GrokLauncher.tmuxStartArgs(tmux, exe, candidate, workdir)) != null) { created = candidate; break }
                if (run(listOf(tmux, "-L", socket, "has-session", "-t", "=$candidate")) == null) break // failed for another reason
            }
            created
        } ?: return@withContext TmuxStateReply("", false, "tmux could not start the grok session")
        val id = "$socket:$name"
        Thread.sleep(1_500)
        val target = resolve(id) ?: return@withContext TmuxStateReply(id, false, "the grok session exited right after it started")
        TmuxStateReply(id, true, null, captureState(target))
    }

    /**
     * grok mode change, safe by construction: [grokModeSteps] never lands on or passes through always-approve, and
     * every step is verified on a fresh capture. Refused while grok is busy or shows a dialog. If the pane ever reads
     * always-approve the walk stops at once with [GROK_BYPASS_ALARM] (nothing more is typed).
     */
    private fun cycleGrokMode(mode: String, target: Target): String? {
        if (!GROK_PHONE_MODE_SWITCH) return "mode switching for grok panes is turned off in this daemon"
        if (mode == TMUX_MODE_BYPASS) return GROK_BYPASS_REFUSAL
        val first = PaneParser.parse("grok", capture(target)) ?: return "pane is empty"
        if (first.dialog != null) return DIALOG_OPEN
        if (first.busy) return "grok is busy — wait for the turn to finish"
        val start = first.mode ?: return "the pane shows no mode"
        val steps = grokModeSteps(start, mode) ?: return "mode \"$mode\" cannot be set on a grok pane from the phone"
        var expected = start
        for (step in steps) {
            expected = grokModeAfter(expected, step)
            when (step) {
                GrokModeStep.ShiftTab -> keys(target, "BTab")
                is GrokModeStep.Command -> { keys(target, "-l", step.text); Thread.sleep(250); keys(target, "Enter") }
            }
            val now = waitFor(target, 2500) { s -> PaneParser.parse("grok", s)?.mode == expected }
                ?.let { PaneParser.parse("grok", it)?.mode }
                ?: PaneParser.parse("grok", capture(target))?.mode
            if (now == TMUX_MODE_BYPASS) return GROK_BYPASS_ALARM
            if (now != expected) return "mode switch not confirmed: the pane shows ${now ?: "no mode"}, expected $expected"
        }
        return null
    }

    internal data class Target(val socket: String, val pane: String, val live: TmuxSession)

    /** `<socket>:<session>` → (socket path, exact session target), only for a session that is live now. */
    private fun resolve(id: String): Target? {
        val live = listBlocking().firstOrNull { it.id == id } ?: return null
        val dir = socketDir() ?: return null
        return Target(dir.resolve(live.socket).toString(), "=${live.session}:", live)
    }

    private fun run(cmd: List<String>): String? = runCatching {
        val p = ProcessBuilder(cmd).redirectErrorStream(false).start()
        val out = p.inputStream.bufferedReader().readText()
        if (!p.waitFor(5, TimeUnit.SECONDS)) { p.destroyForcibly(); return null }
        if (p.exitValue() != 0) null else out
    }.getOrNull()

    companion object {
        const val MAX_TEXT = 8_000

        /** The refusal [send] returns while the agent shows a dialog; the phone keys on this exact text. */
        const val DIALOG_OPEN = "agent is showing a dialog"

        /** The first `grok-N` (N from 1) that is not in [existing]. */
        internal fun nextGrokSessionName(existing: Set<String>): String =
            generateSequence(1) { it + 1 }.map { "grok-$it" }.first { it !in existing }

        /** The refusal [setModel] answers for a grok pane. */
        const val GROK_MODEL_REFUSAL =
            "model switching is not offered for grok panes: grok's /model also changes its default for every new session"

        fun agentOf(socket: String): String? = when (socket) {
            "claude" -> "claude"
            "agy" -> "agy"
            "grok", dev.ccpocket.daemon.grok.GrokLauncher.TMUX_SOCKET -> "grok"
            else -> null
        }

        fun labelOf(socket: String, session: String): String = when (socket) {
            "claude" -> "Claude RC"
            "agy" -> "Antigravity RC"
            "grok" -> "Grok RC"
            dev.ccpocket.daemon.grok.GrokLauncher.TMUX_SOCKET -> "Grok · $session"
            else -> if (socket == "default") "tmux · $session" else "tmux · $socket/$session"
        }

        private fun agyConversationsDir(): Path =
            (System.getenv("AGY_HOME")?.let { Path.of(it) }
                ?: Path.of(System.getProperty("user.home"), ".gemini", "antigravity-cli")).resolve("conversations")

        /** Files with [ext] under [dir] that the process [pid] holds open (via /proc/<pid>/fd). */
        private fun openFiles(pid: Long, dir: Path, ext: String): List<Path> = runCatching {
            Files.list(Path.of("/proc/$pid/fd")).use { s ->
                s.map { runCatching { Files.readSymbolicLink(it) }.getOrNull() }.toList().filterNotNull()
                    .filter { it.startsWith(dir) && it.fileName.toString().endsWith(ext) }
            }
        }.getOrDefault(emptyList())

        private const val START_SLACK_MS = 2_000L

        private fun pick(dir: Path, ext: String, pid: Long, startMs: Long, nameOk: (String) -> Boolean): String? {
            val held = openFiles(pid, dir, ext).map { it.fileName.toString().removeSuffix(ext) }.filter(nameOk)
            if (held.size == 1) return held[0]
            val files = runCatching { Files.list(dir).use { s -> s.toList() } }.getOrDefault(emptyList())
                .filter { it.fileName.toString().endsWith(ext) && nameOk(it.fileName.toString().removeSuffix(ext)) }
                .mapNotNull { f -> runCatching { f to Files.getLastModifiedTime(f).toMillis() }.getOrNull() }
                .filter { startMs <= 0 || it.second >= startMs - START_SLACK_MS }
            val cand = files.maxByOrNull { it.second }?.first ?: return held.firstOrNull()
            return cand.fileName.toString().removeSuffix(ext)
        }

        /** agy started without `--conversation`: the conversation db it holds open, else the one modified since it started. */
        internal fun inferAgyConversation(convDir: Path, pid: Long, startMs: Long): String? =
            pick(convDir, ".db", pid, startMs) { ID_RE.matches(it) }

        /** claude started without `--resume`: the transcript it holds open, else the newest in its cwd's project dir since start. */
        internal fun inferClaudeSession(projects: Path, cwd: String?, pid: Long, startMs: Long): String? {
            cwd ?: return null
            val dir = dev.ccpocket.daemon.disk.ProjectPaths.dirForUnder(projects, cwd)
            return pick(dir, ".jsonl", pid, startMs) { ID_RE.matches(it) }
        }

        private val ID_RE = Regex("[0-9A-Za-z][0-9A-Za-z_-]{7,79}")

        /** The conversation id in an agent command line: claude `--resume <id>` / `-r <id>` / `--session-id <id>`,
         *  agy `--conversation <id>` (also the `--flag=<id>` form). Null when the process was started without one. */
        fun parseConversationId(args: List<String>): String? {
            val flags = setOf("--resume", "-r", "--session-id", "--conversation")
            args.forEachIndexed { i, a ->
                val v = when {
                    a in flags -> args.getOrNull(i + 1)
                    flags.any { a.startsWith("$it=") } -> a.substringAfter('=')
                    else -> null
                }
                if (v != null && ID_RE.matches(v)) return v
            }
            return null
        }

        private fun order(socket: String) = when (socket) {
            "claude" -> 0; "agy" -> 1; "grok" -> 2; dev.ccpocket.daemon.grok.GrokLauncher.TMUX_SOCKET -> 3; else -> 4
        }

        /**
         * grok started without a session id: the `session.sqlite` the grok process (or one of its own children; grok
         * re-executes itself) holds open, else the newest session of its cwd updated since it started. A grok that
         * has not been sent a prompt yet has no session: null.
         */
        internal fun inferGrokSession(home: Path, h: ProcessHandle, cwd: String?, startMs: Long): String? {
            val sessions = dev.ccpocket.daemon.grok.GrokTranscript.sessionsDir(home)
            val pids = (sequenceOf(h) + h.descendants().toList().asSequence()).map { it.pid() }
            // only sessions of THIS grok home count
            val held = dev.ccpocket.daemon.grok.GrokLive.sessionsHeldBy(pids).filter { Files.isDirectory(sessions.resolve(it)) }.toSet()
            if (held.size == 1) return held.first()
            cwd ?: return held.firstOrNull()
            return dev.ccpocket.daemon.grok.GrokTranscript.newestFor(cwd, if (startMs > 0) startMs - START_SLACK_MS else 0L, home)
                ?: held.firstOrNull()
        }

        /** `$TMUX_TMPDIR/tmux-<uid>` (tmux's own rule; `/tmp` when unset). */
        fun defaultSocketDir(): Path? {
            val uid = runCatching {
                Files.readAllLines(Path.of("/proc/self/status")).firstOrNull { it.startsWith("Uid:") }
                    ?.split(Regex("\\s+"))?.getOrNull(1)
            }.getOrNull() ?: return null
            val base = System.getenv("TMUX_TMPDIR")?.takeIf { it.isNotBlank() } ?: "/tmp"
            return Path.of(base, "tmux-$uid").takeIf { Files.isDirectory(it) }
        }
    }
}
