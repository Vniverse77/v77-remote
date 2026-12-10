package dev.ccpocket.app.showcase

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.ccpocket.app.data.ChatItem
import dev.ccpocket.app.data.DemoData
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.theme.PocketTheme
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.app.ui.ChatScreen
import dev.ccpocket.app.ui.DirectoryPickerSheet
import dev.ccpocket.app.ui.tmux.SessionsHomeScreen
import dev.ccpocket.app.ui.PairingScreen
import dev.ccpocket.app.ui.entry.ComputersSurface
import dev.ccpocket.app.ui.entry.ConfigureSessionSheet
import dev.ccpocket.app.ui.entry.connRecovery
import dev.ccpocket.app.ui.FileViewerScreen
import dev.ccpocket.app.ui.ModelPicker
import dev.ccpocket.app.ui.QuestionCard
import dev.ccpocket.app.ui.SessionsScreen
import dev.ccpocket.app.ui.StartSessionModeSheet
import dev.ccpocket.app.ui.SubagentCard
import dev.ccpocket.app.ui.UsageScreen
import dev.ccpocket.app.ui.approval.ApprovalUi
import dev.ccpocket.app.ui.approval.SecureApprovalSheet
import dev.ccpocket.app.ui.approval.approvalUi
import dev.ccpocket.app.ui.fleet.FleetHomeScreen
import dev.ccpocket.protocol.AgentKind
import dev.ccpocket.protocol.DirectoryEntry
import dev.ccpocket.protocol.AskOption
import dev.ccpocket.protocol.AskQuestion
import dev.ccpocket.protocol.AssistantChunk
import dev.ccpocket.protocol.ChangedFile
import dev.ccpocket.protocol.ChatRole
import dev.ccpocket.app.data.ConnPhase
import dev.ccpocket.protocol.ConvoHistory
import dev.ccpocket.protocol.FileDiff
import dev.ccpocket.protocol.HistoryMessage
import dev.ccpocket.protocol.PermissionAsk
import dev.ccpocket.protocol.PermissionMode
import dev.ccpocket.protocol.PermissionRiskUpdated
import dev.ccpocket.protocol.SessionLive
import dev.ccpocket.protocol.Sessions
import dev.ccpocket.protocol.StreamPiece
import dev.ccpocket.protocol.TokenUsage
import dev.ccpocket.protocol.ToolEvent
import dev.ccpocket.protocol.ToolPhase
import dev.ccpocket.protocol.TurnDone
import dev.ccpocket.protocol.Usage
import dev.ccpocket.protocol.UsageDay
import dev.ccpocket.protocol.UsageModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.math.ceil
import kotlin.test.Test

/**
 * NOT a test — the marketing frame renderer (see marketing/video/README.md).
 *
 * Renders the REAL phone UI offscreen, frame by frame, driven by scripted mock beats — so promo
 * footage always matches the shipped app and a new feature only needs a new [Show] entry here.
 * Lives in desktopTest deliberately: this code and its mock data can never reach a shipped
 * artifact, and the source set already sees the `internal` screens (SessionsScreen precedent).
 *
 * Opt-in via environment (a bare `desktopTest` run skips it):
 *   SHOWCASE_OUT=/abs/dir [SHOWCASE_ONLY=stream] [SHOWCASE_FPS=30] \
 *     ./gradlew :mobile:composeApp:desktopTest --tests dev.ccpocket.app.showcase.ShowcaseRender
 *
 * Determinism: every frame is a pure function of t — beats mutate repository state at fixed
 * offsets, Compose animations advance via ImageComposeScene.render(tNanos), and the repo scope
 * is Unconfined so nothing depends on wall-clock scheduling.
 */
@OptIn(ExperimentalComposeUiApi::class)
class ShowcaseRender {

    private class Beat(val at: Long, val action: PocketRepository.() -> Unit)
    private class Show(
        val id: String,
        val durationMs: Long,
        val beats: List<Beat>,
        val content: @Composable (PocketRepository) -> Unit,
    )

    private companion object {
        init {
            // Generated-media scratch paths still use HOME; SecureStore itself is separately redirected
            // by the desktopTest task. Preview flag hides the demo banner (the marketing-capture switch).
            System.setProperty("user.home", createTempDirPath())
            System.setProperty("ccpPreview", "true")
        }

        fun createTempDirPath(): String =
            java.nio.file.Files.createTempDirectory("ccp-showcase").toString()
    }

    private val convo = "vid"
    private var seq = 0L
    private fun live(executing: Boolean) = SessionLive(
        convoId = convo, workdir = DemoData.LIVE_DIR, sessionId = DemoData.LIVE_SESSION_ID,
        mode = PermissionMode.DEFAULT, executing = executing,
        model = "claude-sonnet-4-5", agent = AgentKind.CLAUDE,
    )
    private fun text(s: String) = AssistantChunk(convo, seq++, StreamPiece.Text(s))
    private fun think(s: String) = AssistantChunk(convo, seq++, StreamPiece.Thinking(s))
    private fun tool(name: String, preview: String) =
        ToolEvent(convo, seq++, ToolPhase.START, name, preview)

    private val userAsk = "Add dark mode to the home page, ask me about the palette first, commit when done"

    /** Codex backend live frame: same session identity as [live], but agent/model switched to Codex (teal badge). */
    private fun liveCodex(executing: Boolean) = SessionLive(
        convoId = convo, workdir = DemoData.LIVE_DIR, sessionId = DemoData.LIVE_SESSION_ID,
        mode = PermissionMode.DEFAULT, executing = executing,
        model = "gpt-5-codex", agent = AgentKind.CODEX,
    )

    private fun shows(): List<Show> {
        // permtimeout script state: PermissionSheet's countdown runs on an internal LaunchedEffect+delay (not
        // deterministic off-screen), so a Beat swaps askId + decrements timeoutSec to reset the internal remember(askId);
        // at <=5s the digits/ring turn red, and the final timedOutSignal (daemon-authoritative, as in PermissionTimeoutTest) flips the end state.
        fun permAskAt(sec: Int) = PermissionAsk(
            convoId = convo, askId = "perm-$sec", tool = "Bash",
            inputPreview = "git push --force origin main",
            title = "Run command", rule = "git push:*", timeoutSec = sec,
        )
        val permAsk = mutableStateOf(permAskAt(12))
        val permTimedOut = mutableStateOf(false)

        // backend script state: StartSessionModeSheet's selected agent is an internal remember, so key() rebuilds it to switch
        val backendAgent = mutableStateOf(AgentKind.CLAUDE)

        // backfill narration material: the prefix streamed before the drop + the body the catch-up frame continues with
        val bfAsk = "Turn this refactor into a migration doc, write it to docs/migration.md"
        val bfA = "Sure, I will write the migration doc. First a pass over this refactor's commits, "
        val bfB = "then list the breaking changes separately."
        val bfRest = "\n\nThe doc has three parts:\n\n1. Prerequisites and versions\n2. Breaking changes (3 items, with fix examples)\n3. Rollback steps\n\nWritten to docs/migration.md, 148 lines."

        return listOf(

        // 1. session list + live session (the backdrop of 'take over from your phone')
        Show("sessions", 5200, beats = listOf(
            Beat(0) { receiveForTest(Sessions(DemoData.LIVE_DIR, DemoData.sessions(DemoData.LIVE_DIR))) },
        )) { repo -> SessionsScreen(repo) },

        // 2. streaming work: thinking -> output -> tool call ('watch it write code live')
        Show("stream", 7000, beats = listOf(
            Beat(0) {
                receiveForTest(live(executing = true))
                receiveForTest(ConvoHistory(convo, listOf(HistoryMessage(ChatRole.USER, userAsk))))
            },
            Beat(500) { receiveForTest(think("Read the existing token structure, plan the dark palette, then decide where the toggle goes.")) },
            Beat(1600) { receiveForTest(text("I will add dark mode to the home page. First extract the colors into tokens, ")) },
            Beat(2400) { receiveForTest(text("then follow the system theme.")) },
            Beat(3100) { receiveForTest(tool("Read", "src/styles/tokens.css")) },
            Beat(3900) { receiveForTest(tool("Edit", "src/styles/tokens.css  +38 −6")) },
            Beat(4700) { receiveForTest(text("Tokens are ready, wiring the toggle into the home page...")) },
        )) { repo -> ChatScreen(repo) },

        // 3. AskUserQuestion card ('it asks, I tap'): standalone card, no overlay dependency
        Show("askq", 5600, beats = emptyList()) { _ ->
            Box(Modifier.fillMaxSize().background(Tok.base).padding(14.dp), contentAlignment = Alignment.Center) {
                QuestionCard(
                    ask = PermissionAsk(
                        convoId = convo, askId = "ask-q1", tool = "AskUserQuestion",
                        inputPreview = "", title = "Claude wants to check something", neverRemember = true,
                        questions = listOf(
                            AskQuestion(
                                question = "Which palette should dark mode use?", header = "Palette",
                                options = listOf(
                                    AskOption("Warm near-black", "Same as the website · #0E0F11"),
                                    AskOption("Graphite blue-grey", "Cool, more neutral"),
                                    AskOption("Pure black OLED", "Saves power, hardest contrast"),
                                ),
                            ),
                        ),
                    ),
                    onAnswer = { _, _ -> }, onSkip = {},
                )
            }
        },

        // 4. done state: commit tool + TurnDone chapter ('it is finished')
        Show("done", 5600, beats = listOf(
            Beat(0) {
                receiveForTest(live(executing = true))
                receiveForTest(ConvoHistory(convo, listOf(HistoryMessage(ChatRole.USER, userAsk))))
                receiveForTest(text("Dark mode done: tokens extracted, system theme followed, contrast cases all pass."))
            },
            Beat(700) { receiveForTest(text("As agreed, I committed it myself:")) },
            Beat(1500) { receiveForTest(tool("Bash", "git commit -m \"feat: dark mode with system-follow\"")) },
            Beat(2600) { receiveForTest(TurnDone(convo, usage = TokenUsage(inputTokens = 48_213, outputTokens = 6_402))) },
        )) { repo -> ChatScreen(repo) },

        // 5. line diff viewer ('every change at a glance')
        Show("diff", 5600, beats = listOf(
            Beat(0) {
                changedFiles.add(ChangedFile("src/styles/tokens.css", op = "edit", adds = 38, dels = 6))
                viewedFilePath.value = "src/styles/tokens.css"
                viewedFileDiff.value = FileDiff(
                    workdir = DemoData.LIVE_DIR, sessionId = DemoData.LIVE_SESSION_ID,
                    path = "src/styles/tokens.css", adds = 38, dels = 6,
                    diff = """
                        @@ -12,4 +12,9 @@
                         :root {
                        -  --bg: #ffffff;
                        -  --text: #1a1a19;
                        +  --bg: light-dark(#ffffff, #0E0F11);
                        +  --text: light-dark(#1a1a19, #ECEDEE);
                        +  --surface: light-dark(#f7f6f3, #16181B);
                        +  color-scheme: light dark;
                         }
                        +
                        +[data-theme="dark"] { color-scheme: dark; }
                    """.trimIndent(),
                )
            },
        )) { repo -> FileViewerScreen(repo, onBack = {}) },

        // 6. usage page: hourly bars today + 30-day heatmap ('see what it cost')
        Show("usage", 6000, beats = listOf(
            Beat(250) {
                val hours = listOf(8, 6, 5, 4, 4, 7, 13, 24, 40, 54, 62, 68, 58, 66, 94, 76, 68, 55, 44, 36, 30, 22, 16, 10)
                    .mapIndexed { h, v -> UsageDay("%02d".format(h), v * 9_000L) }
                val heat = listOf(12, 20, 8, 34, 52, 16, 40, 66, 24, 80, 44, 28, 10, 48, 72, 90, 36, 20, 60, 30, 84, 54, 18, 46, 22, 70, 38, 96, 26, 58)
                val days = (0 until 30).map { i ->
                    val d = java.time.LocalDate.of(2026, 6, 13).plusDays(i.toLong())
                    UsageDay("${d.monthValue}/${d.dayOfMonth}", heat[i] * 62_000L, date = d.toString())
                }
                usage.value = Usage(
                    days = days, hours = hours,
                    models = listOf(
                        UsageModel("claude-sonnet-4-5", 41_200_000),
                        UsageModel("claude-opus-4", 9_800_000),
                        UsageModel("gpt-5-codex", 3_100_000, AgentKind.CODEX),
                    ),
                    tokensToday = 1_840_000, requestsToday = 214, costUsdToday = 4.20,
                    // 30d window sub-metrics (issue #174): the cards follow the window, labeled "· 30d"
                    requestsWindow = 5_128, cacheHitPctWindow = 82, costUsdWindow = 128.40,
                )
                usageLoading.value = false
            },
        )) { repo -> UsageScreen(repo, onBack = {}) },

        // 7. approval timeout: countdown (12->4, red at the end) -> daemon-authoritative timeout signal flips to the red 'auto-denied' end state
        Show("permtimeout", 6400, beats = listOf(
            Beat(1000) { permAsk.value = permAskAt(9) },
            Beat(1800) { permAsk.value = permAskAt(7) },
            Beat(2600) { permAsk.value = permAskAt(5) },
            Beat(3200) { permAsk.value = permAskAt(4) },
            Beat(3800) { permTimedOut.value = true },
        )) { _ ->
            Box(Modifier.fillMaxSize().background(Tok.base)) {
                SecureApprovalSheet(
                    approvalUi(
                        permAsk.value, workdir = DemoData.LIVE_DIR, timedOutSignal = permTimedOut.value,
                    ),
                    onDeny = {}, onAllowOnce = {},
                )
            }
        },

        // 8. new session, pick one of two: CLAUDE/CODEX agent cards + their mode/preset lists, switching to CODEX mid-way
        Show("backend", 6000, beats = listOf(
            Beat(3000) { backendAgent.value = AgentKind.CODEX },
        )) { _ ->
            Box(Modifier.fillMaxSize().background(Tok.base)) {
                key(backendAgent.value) { // the selected agent is a remember inside the sheet: rebuilding with a new key switches the selection
                    StartSessionModeSheet(
                        workdir = DemoData.LIVE_DIR, agent = backendAgent.value,
                        onPick = { _, _, _, _, _ -> }, onDismiss = {},
                    )
                }
            }
        },

        // 9. Codex streaming work: same rhythm as the stream, but agent/model is Codex (teal badge)
        Show("codexstream", 7000, beats = listOf(
            Beat(0) {
                receiveForTest(liveCodex(executing = true))
                receiveForTest(ConvoHistory(convo, listOf(HistoryMessage(ChatRole.USER, "Change the API rate limit from per-IP to per-user, add unit tests when done"))))
            },
            Beat(500) { receiveForTest(think("Look at how the rate-limit middleware builds its key, then decide the scope.")) },
            Beat(1600) { receiveForTest(text("I am switching the rate-limit key from IP to user ID, ")) },
            Beat(2400) { receiveForTest(text("and keeping the IP limit as a fallback for signed-out requests.")) },
            Beat(3100) { receiveForTest(tool("Read", "server/middleware/rateLimit.ts")) },
            Beat(3900) { receiveForTest(tool("Edit", "server/middleware/rateLimit.ts  +24 −8")) },
            Beat(4700) { receiveForTest(text("Done, adding the per-user rate-limit tests...")) },
        )) { repo -> ChatScreen(repo) },

        // 10. sub-agent cards: running / done / failed stacked vertically (SubagentCard rendered directly, no overlay dependency)
        Show("subagents", 5600, beats = emptyList()) { _ ->
            Column(
                Modifier.fillMaxSize().background(Tok.base).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
            ) {
                SubagentCard(ChatItem.Tool(
                    tool = "Explore", preview = "Find the root cause of the occasional reconnect hang after a network change",
                    taskId = "sa-run", childCount = 7, lastChild = "Grep(reconnect)",
                ))
                SubagentCard(ChatItem.Tool(
                    tool = "Agent", preview = "Complete the reconnect regression tests",
                    taskId = "sa-ok", ok = true, childCount = 12,
                    output = "Root cause: the heartbeat path had no write timeout. Added 3 regression cases, all pass.",
                ))
                SubagentCard(ChatItem.Tool(
                    tool = "Agent", preview = "Upgrade dependencies and run the full test suite",
                    taskId = "sa-err", ok = false,
                    output = "Build failed: 3 cases timed out, dependency upgrade rolled back",
                ))
            }
        },

        // 11. multi-machine overview: demo fleet (four machines, 3 online, 2 waiting), overview state, no cross-machine approval
        Show("fleet", 5600, beats = listOf(
            Beat(0) { demoMode.value = true },
        )) { repo -> FleetHomeScreen(repo, onBack = {}, onOpenInbox = {}) },

        // 13. backfill after a drop: two sentences stream -> still mid-way (simulated offline) -> ConvoHistory continues the missed body in one go (TranscriptMerge)
        Show("backfill", 8000, beats = listOf(
            Beat(0) {
                receiveForTest(live(executing = true))
                receiveForTest(ConvoHistory(convo, listOf(HistoryMessage(ChatRole.USER, bfAsk))))
            },
            Beat(600) { receiveForTest(text(bfA)) },
            Beat(1400) { receiveForTest(text(bfB)) },
            // 1400->4800 no new frames: the offline pause
            Beat(4800) {
                receiveForTest(ConvoHistory(convo, listOf(
                    HistoryMessage(ChatRole.USER, bfAsk),
                    HistoryMessage(ChatRole.ASSISTANT, bfA + bfB + bfRest),
                    HistoryMessage(ChatRole.TOOL, "docs/migration.md", tool = "Write"),
                    HistoryMessage(ChatRole.ASSISTANT, "Want me to update the CHANGELOG too while I am at it?"),
                )))
            },
            Beat(6400) { receiveForTest(TurnDone(convo, usage = TokenUsage(inputTokens = 32_408, outputTokens = 4_117))) },
        )) { repo -> ChatScreen(repo) },

        // 14. model picker: real opus/sonnet/haiku aliases + context window pill + custom model id entry; selection moves to Fable mid-way
        Show("modelpicker", 6000, beats = listOf(
            Beat(0) { model.value = "claude-sonnet-4-5"; sessionAgent.value = AgentKind.CLAUDE },
            Beat(3200) { model.value = "claude-fable-5" }, // the selected check is derived from repo.model, so changing the state moves it
        )) { repo ->
            Box(Modifier.fillMaxSize().background(Tok.base)) {
                Column( // ModelPicker is the sheet's content layer: laid out by hand in PocketSheet's shell (QuestionCard precedent)
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                        .background(Tok.raised).padding(horizontal = 16.dp).padding(top = 14.dp, bottom = 26.dp),
                ) { ModelPicker(repo, onBack = {}, onDone = {}) }
            }
        },
        )
    }

    @Test
    fun render() {
        val outRoot = System.getenv("SHOWCASE_OUT") ?: return   // opt-in only
        val fps = (System.getenv("SHOWCASE_FPS") ?: "30").toInt()
        val only = System.getenv("SHOWCASE_ONLY")
        val scale = 2f
        val w = 390; val h = 844

        for (show in shows()) {
            if (only != null && show.id != only) continue
            seq = 0
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            val repo = PocketRepository(scope)
            val dir = File(outRoot, show.id).apply { mkdirs() }
            val scene = ImageComposeScene((w * scale).toInt(), (h * scale).toInt(), Density(scale)) {
                PocketTheme(dark = true) {
                    Box(Modifier.fillMaxSize().background(Tok.base)) { show.content(repo) }
                }
            }
            try {
                val frames = ceil(show.durationMs / 1000.0 * fps).toInt()
                var next = 0
                for (i in 0 until frames) {
                    val t = i * 1000L / fps
                    while (next < show.beats.size && show.beats[next].at <= t) {
                        show.beats[next].action(repo); next++
                    }
                    Snapshot.sendApplyNotifications()
                    val img = scene.render(t * 1_000_000L)
                    val png = img.encodeToData(EncodedImageFormat.PNG) ?: error("encode $i")
                    File(dir, "f%05d.png".format(i)).writeBytes(png.bytes)
                }
                println("showcase: ${show.id} → $frames frames @ ${fps}fps")
            } finally {
                scene.close()
                scope.cancel()
            }
        }
    }

    // ── Mobile UI 2.0 · Secure Approval acceptance frames ────────────────────────────────────────

    /** One still of [SecureApprovalSheet] at the release baseline. [dark] follows the handoff's own frames. */
    private class ApprovalFrame(val id: String, val dark: Boolean, val ui: ApprovalUi)

    private fun approvalFrames(): List<ApprovalFrame> {
        val dir = DemoData.LIVE_DIR
        fun ask(
            id: String, tool: String, title: String, preview: String,
            rule: String? = null, grants: List<String>? = null, danger: Boolean = false,
            dangerNote: String? = null, neverRemember: Boolean = false, noAutoDeny: Boolean = false,
            diff: String? = null, timeoutSec: Int? = null,
        ) = PermissionAsk(
            convoId = convo, askId = id, tool = tool, title = title, inputPreview = preview, rule = rule,
            grantOptions = grants, danger = danger, dangerNote = dangerNote, neverRemember = neverRemember,
            noAutoDeny = noAutoDeny, diff = diff, timeoutSec = timeoutSec,
        )
        // assessedAt is deliberately left null: it renders as a RELATIVE time, which would make the frames
        // drift with wall-clock. The reason-code half of the same line still proves the layout.
        fun risk(askId: String, level: String, reason: String, vararg codes: String) =
            PermissionRiskUpdated(convo, askId, level, reason = reason, reasonCodes = codes.toList())

        return listOf(
            // 01 · ordinary V2: task + session offered, every tile NEUTRAL (capability ≠ recommendation)
            ApprovalFrame(
                "ordinary", dark = true,
                approvalUi(
                    ask(
                        "ap-1", "Bash", "Run command", "./gradlew :protocol:allTests --rerun-tasks",
                        rule = "Bash(./gradlew test:*)", grants = listOf("once", "task", "session"), timeoutSec = 18,
                    ),
                    workdir = dir, risk = risk("ap-1", "medium", "modifies release tooling", "repo.tooling.write"),
                    queueProgress = 1 to 3,
                ),
            ),
            // 02 · danger: same action SET, emphasis moves to least privilege; dangerNote is bounded
            ApprovalFrame(
                "danger", dark = true,
                approvalUi(
                    ask(
                        "ap-2", "Bash", "Reset the working tree", "git clean -fdx && git reset --hard origin/main",
                        rule = "Bash(git clean:*)", grants = listOf("once", "task"), danger = true, timeoutSec = 24,
                        dangerNote = "Removes the build directory and every untracked file in the working tree, " +
                            "including anything not yet committed.",
                    ),
                    workdir = dir, risk = risk("ap-2", "high", "deletes files", "fs.delete.recursive"), queueProgress = 2 to 3,
                ),
            ),
            // 03 · legacy pre-M2 peer, light theme: no grants, no risk, no queue, 30s fallback
            ApprovalFrame(
                "legacy", dark = false,
                approvalUi(
                    ask("ap-3", "Bash", "Run command", "npm run build", rule = "Bash(npm run build:*)"),
                    workdir = dir,
                ),
            ),
            // 04 · one-off (the daemon's neverRemember): Deny + Allow once only, whatever scopes it offered
            ApprovalFrame(
                "oneoff", dark = true,
                approvalUi(
                    ask(
                        "ap-4", "Bash", "Run command",
                        "ssh deploy@build-01.internal 'sudo systemctl restart ccpocket-relay'",
                        rule = "Bash(ssh:*)", grants = listOf("once", "task", "session"), timeoutSec = 45,
                        neverRemember = true,
                    ),
                    workdir = dir, risk = risk("ap-4", "medium", "remote host"),
                ),
            ),
            // 05 · noAutoDeny: no ring, no number, no ∞ — a truthful waiting state; V2 with only `once`
            ApprovalFrame(
                "noautodeny", dark = true,
                approvalUi(
                    ask(
                        "ap-5", "Edit", "Edit file", "scripts/release.sh", rule = "Edit(scripts/release.sh)",
                        grants = listOf("once"), noAutoDeny = true, timeoutSec = 86_400,
                        diff = """
                            @@ -18,7 +18,9 @@
                             set -euo pipefail
                            -VERSION="${'$'}1"
                            +VERSION="${'$'}{1:?usage: release.sh <version>}"
                            +test -n "${'$'}{GITHUB_TOKEN:-}" || { echo "GITHUB_TOKEN unset" >&2; exit 1; }
                             gh release create "v${'$'}VERSION" --generate-notes
                        """.trimIndent(),
                    ),
                    workdir = dir,
                ),
            ),
            // 06 · grant-aware local display floor: no false 0s/auto-deny claim while the daemon remains authoritative
            ApprovalFrame(
                "authoritywait", dark = true,
                approvalUi(
                    ask(
                        "ap-6", "Bash", "Run command", "./scripts/deploy-preview.sh",
                        grants = listOf("once", "task"), timeoutSec = 0,
                    ),
                    workdir = dir,
                ),
            ),
        )
    }

    // ── Mobile UI 2.0 · Sessions + Chat acceptance frames ───────────────────────────────────────

    /** One Sessions/Chat still at the release baseline. [scale] doubles as the Dynamic Type proof. */
    private class CoreFrame(
        val id: String,
        val dark: Boolean = true,
        val fontScale: Float = 1f,
        val seed: PocketRepository.() -> Unit,
        val content: @Composable (PocketRepository) -> Unit,
    )

    private fun coreFrames(): List<CoreFrame> {
        // every fixture below lives in [ShowcaseSeeds] so the App Store frames tell the same story
        fun live(executing: Boolean) = ShowcaseSeeds.live(executing)
        val transcript = ShowcaseSeeds.transcript()
        val ask = ShowcaseSeeds.approvalAsk()
        val sessions = ShowcaseSeeds.sessions()
        val blocked = ShowcaseSeeds.blockedApprovals()
        return listOf(
            // 01/02 · Sessions in both palettes: context hierarchy, Active/Recent, one pinned dock, and an
            // attention row that is the only filled control on the screen
            CoreFrame("sessions-dark", seed = { receiveForTest(sessions); receiveForTest(blocked) }) { SessionsScreen(it) },
            CoreFrame("sessions-light", dark = false, seed = { receiveForTest(sessions); receiveForTest(blocked) }) { SessionsScreen(it) },
            // 03 · Chat mid-turn: Running is the pinned state because nothing outranks it
            CoreFrame("chat-streaming", seed = { receiveForTest(live(true)); receiveForTest(transcript) }) { ChatScreen(it) },
            // 04 · Chat under a real open approval. The Secure Approval sheet is a ROOT overlay and is
            // deliberately not composed here: this frame proves the block beneath it states the same state
            // in the same grammar without becoming a second decision path.
            CoreFrame(
                "chat-approval",
                seed = { receiveForTest(live(true)); receiveForTest(transcript); receiveForTest(ask) },
            ) { ChatScreen(it) },
            // 05 · Dynamic Type: header, pinned state and composer all still reachable at 200%
            CoreFrame(
                "chat-type200", fontScale = 2f,
                seed = { receiveForTest(live(true)); receiveForTest(transcript) },
            ) { ChatScreen(it) },
        )
    }

    /**
     * NOT a test — the Sessions/Chat acceptance stills at the Mobile UI 2.0 release baseline (402 × 874 pt,
     * iPhone 17), rendered from real protocol frames.
     *
     *   CORE_UI_OUT=/abs/dir ./gradlew :mobile:composeApp:desktopTest \
     *     --tests dev.ccpocket.app.showcase.ShowcaseRender
     */
    @Test
    fun renderCoreFrames() {
        val outRoot = System.getenv("CORE_UI_OUT") ?: return   // opt-in only
        val scale = 2f
        val w = 402; val h = 874
        val dir = File(outRoot).apply { mkdirs() }
        for (frame in coreFrames()) {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            val repo = PocketRepository(scope, coreAccount).apply(frame.seed)
            val scene = ImageComposeScene((w * scale).toInt(), (h * scale).toInt(), Density(scale)) {
                CompositionLocalProvider(LocalDensity provides Density(scale, frame.fontScale)) {
                    PocketTheme(dark = frame.dark) {
                        Box(Modifier.fillMaxSize().background(Tok.base)) { frame.content(repo) }
                    }
                }
            }
            try {
                Snapshot.sendApplyNotifications()
                // one beat past the 180ms landing grace, so the transcript is revealed rather than faded out
                scene.render(0L)
                Snapshot.sendApplyNotifications()
                val png = scene.render(400L * 1_000_000L).encodeToData(EncodedImageFormat.PNG)
                    ?: error("encode ${frame.id}")
                File(dir, "core-${frame.id}.png").writeBytes(png.bytes)
                println("core frame: ${frame.id} → ${w}x$h @${frame.fontScale}x type")
            } finally {
                scene.close()
                scope.cancel()
            }
        }
    }

    // ── Entry Flow UI 2.0 · acceptance frames ────────────────────────────────────────────────────

    /** One entry-flow still at the release baseline. Same shape as [CoreFrame], different surfaces. */
    private class EntryFrame(
        val id: String,
        val dark: Boolean = true,
        val fontScale: Float = 1f,
        val seed: PocketRepository.() -> Unit = {},
        val content: @Composable (PocketRepository) -> Unit,
    )

    private fun entryFrames(): List<EntryFrame> {
        val dir = DemoData.LIVE_DIR
        // real DirectoryEntry shapes only, shared with the App Store frames — see [ShowcaseSeeds]
        val directories = ShowcaseSeeds.directories()
        return listOf(
            // 01 · Pairing: code-first, camera-free. The scanner is a route below the hairline, never the page.
            EntryFrame("pair") { PairingScreen(it) },
            // 02 · Computers under a real failure: one recovery region, the paired list flat underneath
            EntryFrame("offline", seed = { pairedList.clear(); pairedList.add(coreAccount) }) {
                ComputersSurface(
                    it, recovery = connRecovery(ConnPhase.ComputerOffline), onSwitch = {}, onAdd = {},
                )
            },
            EntryFrame("projects-dark", seed = { enterDemo() }) { SessionsHomeScreen(it) },
            EntryFrame("projects-light", dark = false, seed = { enterDemo() }) { SessionsHomeScreen(it) },
            EntryFrame("projects-type200", fontScale = 2f, seed = { enterDemo() }) { SessionsHomeScreen(it) },
            // 05 · Directory picker: header and decision region pinned, only the middle list scrolls
            EntryFrame("picker", seed = { enterDemo() }) {
                DirectoryPickerSheet(it, onDismiss = {}, onTypePath = {}, onOptions = {}, onStart = {})
            },
            // 06 · Configure · Claude: workdir → Agent → Model → Mode → one Start printing the combination
            EntryFrame("configure-claude") {
                ConfigureSessionSheet(
                    workdir = dir, agent = AgentKind.CLAUDE, computer = "alex-macbook",
                    onPick = { _, _, _, _, _ -> }, onDismiss = {},
                )
            },
            // 07 · Configure · OpenCode: a statement where a ladder would be, not a disabled one
            EntryFrame("configure-opencode") {
                ConfigureSessionSheet(
                    workdir = dir, agent = AgentKind.AGY, computer = "alex-macbook",
                    onPick = { _, _, _, _, _ -> }, onDismiss = {},
                )
            },
            // 08 · Dynamic Type: context pinned, body scrolling, the final decision still reachable
            EntryFrame("configure-type200", fontScale = 2f) {
                ConfigureSessionSheet(
                    workdir = dir, agent = AgentKind.CLAUDE, computer = "alex-macbook",
                    onPick = { _, _, _, _, _ -> }, onDismiss = {},
                )
            },
        )
    }

    /**
     * NOT a test — the Entry Flow acceptance stills at the release baseline (402 × 874 pt, iPhone 17).
     *
     *   ENTRY_UI_OUT=/abs/dir ./gradlew :mobile:composeApp:desktopTest \
     *     --tests dev.ccpocket.app.showcase.ShowcaseRender
     */
    @Test
    fun renderEntryFrames() {
        val outRoot = System.getenv("ENTRY_UI_OUT") ?: return   // opt-in only
        val scale = 2f
        val w = 402; val h = 874
        val dir = File(outRoot).apply { mkdirs() }
        for (frame in entryFrames()) {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            val repo = PocketRepository(scope, coreAccount).apply(frame.seed)
            val scene = ImageComposeScene((w * scale).toInt(), (h * scale).toInt(), Density(scale)) {
                CompositionLocalProvider(LocalDensity provides Density(scale, frame.fontScale)) {
                    PocketTheme(dark = frame.dark) {
                        Box(Modifier.fillMaxSize().background(Tok.base)) { frame.content(repo) }
                    }
                }
            }
            try {
                Snapshot.sendApplyNotifications()
                scene.render(0L)
                Snapshot.sendApplyNotifications()
                val png = scene.render(400L * 1_000_000L).encodeToData(EncodedImageFormat.PNG)
                    ?: error("encode ${frame.id}")
                File(dir, "entry-${frame.id}.png").writeBytes(png.bytes)
                println("entry frame: ${frame.id} → ${w}x$h @${frame.fontScale}x type")
            } finally {
                scene.close()
                scope.cancel()
            }
        }
    }

    // ── Website / README · the public control loop (Watch → Approve → Continue → Inspect) ────────

    /**
     * The reel's shots. The four PUBLIC steps are Watch → Approve → Continue → Inspect; Watch gets two
     * shots (the machine's session list, then the stream itself) because that is what watching is.
     */
    private enum class Shot { SESSIONS, STREAM, APPROVE, CONTINUE, INSPECT }

    /** One localized reel script. Every string here is invented demo copy — never a real transcript. */
    private class LoopScript(
        val prompt: String,
        val thinking: String,
        val say1: String,
        val say2: String,
        val done1: String,
        val done2: String,
    )

    private fun loopScript(lang: String): LoopScript = if (lang == "zh") LoopScript(
        prompt = "Harden the relay reconnect loop, then run the protocol tests.",
        thinking = "First check which scope the reconnect timer lives in: it probably dies with the socket.",
        say1 = "The retry timer shares the socket's scope, so closing the socket cancels it. I am moving it to its own scope, ",
        say2 = "and adding a guard to the backoff so a closed socket cannot kill it.",
        done1 = "Guard added: closing the socket no longer cancels the reconnect.",
        done2 = "Protocol tests all pass. The change is in relay/src/net/WsClient.kt.",
    ) else LoopScript(
        prompt = "Harden the relay reconnect loop, then run the protocol tests.",
        thinking = "Reading the reconnect path first — the retry timer looks like it dies with the socket.",
        say1 = "The retry timer shares the socket's scope, so closing the socket cancels it. I'll move it out,",
        say2 = " then guard the backoff so a closed socket can't take it down.",
        done1 = "Guard added — a closed socket no longer cancels the reconnect.",
        done2 = "Protocol tests are green. The change is in relay/src/net/WsClient.kt.",
    )

    /**
     * NOT a test — the website / README control-loop reel (see `marketing/site/README.md`).
     *
     * One continuous 10.5s scene through the four PUBLIC jobs, rendered from the real production
     * composables (`SessionsScreen` → `ChatScreen` → `SecureApprovalSheet` → `FileViewerScreen`) so the
     * marketing media can never drift from the shipped UI. Every frame stays a pure function of t: beats
     * mutate repository state at fixed offsets and the approval countdown is stepped by re-keying
     * `timeoutSec` (its own `delay`-driven ticker is not deterministic offscreen — same trick as
     * `permtimeout`).
     *
     * `SHOWCASE_LANG=zh` switches BOTH the app's own resource locale and this scripted copy, so a frame
     * is never half-translated.
     *
     *   SITE_LOOP_OUT=/abs/dir [SHOWCASE_LANG=en|zh] [SHOWCASE_FPS=30] \
     *     ./gradlew :mobile:composeApp:desktopTest --tests dev.ccpocket.app.showcase.ShowcaseRender
     */
    @Test
    fun renderSiteLoop() {
        val outRoot = System.getenv("SITE_LOOP_OUT") ?: return   // opt-in only
        val lang = (System.getenv("SHOWCASE_LANG") ?: "en").lowercase()
        val fps = (System.getenv("SHOWCASE_FPS") ?: "30").toInt()
        val durationMs = 10_500L
        val scale = 2f
        val w = 390; val h = 844
        val s = loopScript(lang)

        val previousLocale = java.util.Locale.getDefault()
        java.util.Locale.setDefault(if (lang == "zh") java.util.Locale.SIMPLIFIED_CHINESE else java.util.Locale.US)

        val shot = mutableStateOf(Shot.SESSIONS)
        val askSec = mutableStateOf(18)
        fun ask(sec: Int) = PermissionAsk(
            convoId = convo, askId = "loop-ap", tool = "Bash", title = "Run command",
            inputPreview = "./gradlew :protocol:allTests --rerun-tasks",
            rule = "Bash(./gradlew test:*)", grantOptions = listOf("once", "task", "session"),
            timeoutSec = sec,
        )

        val beats = listOf(
            // WATCH · the machine's running work, then the stream itself
            Beat(0) {
                phase.value = ConnPhase.Ready       // a paired, attached machine — not a connecting spinner
                connected.value = true
                receiveForTest(Sessions(DemoData.LIVE_DIR, DemoData.sessions(DemoData.LIVE_DIR)))
                receiveForTest(live(executing = true))
                receiveForTest(ConvoHistory(convo, listOf(HistoryMessage(ChatRole.USER, s.prompt))))
            },
            Beat(1600) { shot.value = Shot.STREAM },
            Beat(1900) { receiveForTest(think(s.thinking)) },
            Beat(2500) { receiveForTest(text(s.say1)) },
            Beat(3000) { receiveForTest(text(s.say2)) },
            Beat(3400) { receiveForTest(tool("Read", "relay/src/net/WsClient.kt")) },
            // APPROVE · the agent stops at a sensitive action and the decision is made from here
            Beat(3900) { shot.value = Shot.APPROVE },
            Beat(4600) { askSec.value = 15 },
            Beat(5300) { askSec.value = 12 },
            // CONTINUE · the same session picks up where it stopped and finishes the turn
            Beat(6000) {
                shot.value = Shot.CONTINUE
                receiveForTest(tool("Bash", "./gradlew :protocol:allTests --rerun-tasks"))
            },
            Beat(6600) { receiveForTest(tool("Edit", "relay/src/net/WsClient.kt  +24 −6")) },
            Beat(7100) { receiveForTest(text(s.done1)) },
            Beat(7600) { receiveForTest(text(s.done2)) },
            Beat(8000) { receiveForTest(TurnDone(convo, usage = TokenUsage(inputTokens = 42_180, outputTokens = 5_360))) },
            // INSPECT · what actually changed, line by line
            Beat(8300) {
                changedFiles.add(ChangedFile("relay/src/net/WsClient.kt", op = "edit", adds = 24, dels = 6))
                viewedFilePath.value = "relay/src/net/WsClient.kt"
                viewedFileDiff.value = FileDiff(
                    workdir = DemoData.LIVE_DIR, sessionId = DemoData.LIVE_SESSION_ID,
                    path = "relay/src/net/WsClient.kt", adds = 24, dels = 6,
                    diff = """
                        @@ -41,9 +41,14 @@
                         private fun scheduleReconnect(n: Int) {
                        -    socketScope.launch {
                        -        delay(backoff(n))
                        -        connect()
                        -    }
                        +    // the socket scope dies with it
                        +    retryScope.launch {
                        +        delay(backoff(n))
                        +        if (!closedByUser) connect()
                        +    }
                         }
                        +
                        +private fun backoff(n: Int) =
                        +    minOf(30_000L, 250L shl n)
                    """.trimIndent(),
                )
                shot.value = Shot.INSPECT
            },
        )

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val repo = PocketRepository(scope, coreAccount)
        val dir = File(outRoot).apply { mkdirs() }
        seq = 0
        val scene = ImageComposeScene((w * scale).toInt(), (h * scale).toInt(), Density(scale)) {
            PocketTheme(dark = true) {
                Box(Modifier.fillMaxSize().background(Tok.base)) {
                    when (shot.value) {
                        Shot.SESSIONS -> SessionsScreen(repo)
                        Shot.STREAM, Shot.CONTINUE -> ChatScreen(repo)
                        Shot.APPROVE -> {
                            ChatScreen(repo)
                            SecureApprovalSheet(
                                approvalUi(ask(askSec.value), workdir = DemoData.LIVE_DIR),
                                onDeny = {}, onAllowOnce = {},
                            )
                        }
                        Shot.INSPECT -> FileViewerScreen(repo, onBack = {})
                    }
                }
            }
        }
        try {
            val frames = ceil(durationMs / 1000.0 * fps).toInt()
            var next = 0
            for (i in 0 until frames) {
                val t = i * 1000L / fps
                while (next < beats.size && beats[next].at <= t) { beats[next].action(repo); next++ }
                Snapshot.sendApplyNotifications()
                val png = scene.render(t * 1_000_000L).encodeToData(EncodedImageFormat.PNG) ?: error("encode $i")
                File(dir, "f%05d.png".format(i)).writeBytes(png.bytes)
            }
            println("site-loop[$lang]: $frames frames @ ${fps}fps → ${(w * scale).toInt()}x${(h * scale).toInt()}")
        } finally {
            scene.close()
            scope.cancel()
            java.util.Locale.setDefault(previousLocale)
        }
    }

    /** A real paired binding, so the machine name in the Sessions header is a rendered fact, not a blank. */
    private val coreAccount = ShowcaseSeeds.ACCOUNT

    /**
     * NOT a test — the Secure Approval acceptance stills at the Mobile UI 2.0 release baseline (402 × 874 pt,
     * iPhone 17). Separate from [render] on purpose: the marketing reel keeps its own scenes, size and
     * cadence, and a bare `desktopTest` run still renders nothing.
     *
     *   APPROVAL_OUT=/abs/dir ./gradlew :mobile:composeApp:desktopTest \
     *     --tests dev.ccpocket.app.showcase.ShowcaseRender
     */
    @Test
    fun renderApprovalFrames() {
        val outRoot = System.getenv("APPROVAL_OUT") ?: return   // opt-in only
        val scale = 2f
        val w = 402; val h = 874
        val dir = File(outRoot).apply { mkdirs() }
        for (frame in approvalFrames()) {
            val scene = ImageComposeScene((w * scale).toInt(), (h * scale).toInt(), Density(scale)) {
                PocketTheme(dark = frame.dark) {
                    Box(Modifier.fillMaxSize().background(Tok.base)) {
                        SecureApprovalSheet(frame.ui, onDeny = {}, onAllowOnce = {})
                    }
                }
            }
            try {
                Snapshot.sendApplyNotifications()
                val png = scene.render(0L).encodeToData(EncodedImageFormat.PNG) ?: error("encode ${frame.id}")
                File(dir, "approval-${frame.id}.png").writeBytes(png.bytes)
                println("approval frame: ${frame.id} → ${w}x$h")
            } finally {
                scene.close()
            }
        }
    }
}
