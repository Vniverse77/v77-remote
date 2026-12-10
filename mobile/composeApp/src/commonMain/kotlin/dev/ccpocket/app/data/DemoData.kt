package dev.ccpocket.app.data

import dev.ccpocket.app.epochMillis
import dev.ccpocket.protocol.AgentInfo
import dev.ccpocket.protocol.ChatRole
import dev.ccpocket.protocol.CommandSource
import dev.ccpocket.protocol.DirectoryEntry
import dev.ccpocket.protocol.HistoryMessage
import dev.ccpocket.protocol.ProjectEntry
import dev.ccpocket.protocol.SessionSummary
import dev.ccpocket.protocol.SlashCommand
import dev.ccpocket.protocol.ThreadEntry
import dev.ccpocket.protocol.ThreadTranscript
import dev.ccpocket.protocol.ThreadTranscriptGet

/**
 * Self-contained sample data for the no-pairing Demo mode (App Store review + first-run preview).
 *
 * Pure content only: [PocketRepository.demoRespond] wraps these into protocol frames (adding the
 * live convoId / askId / seq) and feeds them through the normal `handle()` path, so the demo drives
 * the real UI state machine without any relay or daemon connection.
 */
object DemoData {
    private const val MIN = 60_000L
    private const val HOUR = 60 * MIN
    private const val DAY = 24 * HOUR
    private fun ago(ms: Long) = epochMillis() - ms

    const val LIVE_SESSION_ID = "demo-live-0001"
    const val LIVE_DIR = "/Users/alex/code/pairlet"

    /** The project list shown on the directory browser — one live row + several with history. */
    fun dirs(): List<DirectoryEntry> = listOf(
        DirectoryEntry(
            path = LIVE_DIR, name = "pairlet", isDir = true,
            hasSessions = true, recent = true, lastModified = ago(2 * MIN),
            open = true, executing = true,
            activeSessionId = LIVE_SESSION_ID, activeSessionTitle = "Add demo mode for App Review",
            gitBranch = "main",
        ),
        DirectoryEntry(
            path = "/Users/alex/code/pairlet-site", name = "pairlet-site", isDir = true,
            hasSessions = true, recent = true, lastModified = ago(3 * HOUR), gitBranch = "main",
        ),
        DirectoryEntry(
            path = "/Users/alex/code/relay-server", name = "relay-server", isDir = true,
            hasSessions = true, recent = true, lastModified = ago(28 * HOUR), gitBranch = "deploy",
        ),
        DirectoryEntry(
            path = "/Users/alex/code/notes-cli", name = "notes-cli", isDir = true,
            hasSessions = true, lastModified = ago(3 * DAY), gitBranch = "main",
        ),
        DirectoryEntry(
            path = "/Users/alex/dotfiles", name = "dotfiles", isDir = true,
            hasSessions = true, lastModified = ago(9 * DAY), gitBranch = "main",
        ),
    )

    /** Session history for a tapped project. The live project leads with the running session. */
    fun sessions(workdir: String): List<SessionSummary> = listOf(
        SessionSummary(
            sessionId = LIVE_SESSION_ID, title = "Add demo mode for App Review",
            firstPrompt = "Add a no-pairing demo mode so reviewers can see the app",
            messageCount = 12, cwd = workdir, lastModified = ago(2 * MIN),
            gitBranch = "main", live = workdir == LIVE_DIR,
        ),
        SessionSummary(
            sessionId = "demo-s2", title = "Fix reconnect banner flicker",
            firstPrompt = "The reconnecting banner flickers when opening a session",
            messageCount = 8, cwd = workdir, lastModified = ago(5 * HOUR), gitBranch = "main",
        ),
        SessionSummary(
            sessionId = "demo-s3", title = "Add push-to-talk voice input",
            firstPrompt = "Can we add dictation to the composer?",
            messageCount = 21, cwd = workdir, lastModified = ago(2 * DAY), gitBranch = "feature/voice",
        ),
        SessionSummary(
            sessionId = "demo-s4", title = "Localize all strings to Chinese",
            firstPrompt = "Add zh localization across every screen",
            messageCount = 15, cwd = workdir, lastModified = ago(6 * DAY), gitBranch = "main",
        ),
    )

    /** A preloaded transcript so an opened session looks real immediately (user / assistant / tool turns). */
    fun history(): List<HistoryMessage> = listOf(
        HistoryMessage(ChatRole.USER, "Add a dark mode toggle to the settings screen"),
        HistoryMessage(ChatRole.ASSISTANT, "I'll add a dark mode toggle. First let me look at the current settings screen and how the theme is set up."),
        HistoryMessage(ChatRole.TOOL, "SettingsScreen.kt", tool = "Read"),
        HistoryMessage(ChatRole.TOOL, "theme/Theme.kt", tool = "Read"),
        HistoryMessage(
            ChatRole.ASSISTANT,
            "The theme is a single light palette in `Theme.kt`. Here's the plan:\n\n" +
                "1. Add a `darkColors` palette next to the existing one\n" +
                "2. Persist a `darkMode` flag and switch palettes from it\n" +
                "3. Add a `Switch` row in **Settings → Appearance**\n\n" +
                "Starting on the theme change now.",
        ),
        HistoryMessage(ChatRole.TOOL, "theme/Theme.kt", tool = "Edit"),
        HistoryMessage(ChatRole.ASSISTANT, "Done — dark palette added and wired to a persisted flag, with a toggle in Settings. Want me to run the build to confirm it compiles?"),
    )

    /** Composer "/" autocomplete entries. */
    fun commands(): List<SlashCommand> = listOf(
        SlashCommand("help", "Show available commands"),
        SlashCommand("review", "Review the current diff", source = CommandSource.PROJECT),
        SlashCommand("test", "Run the test suite"),
        SlashCommand("commit", "Create a git commit", argumentHint = "[message]", source = CommandSource.USER),
    )

    // ── streamed-reply content for a freshly sent prompt ──────────────────────
    const val THINKING = "Let me look at the project layout and the most recent changes before answering."

    /** The first user turn demonstrates a tool call + permission prompt; these are its bits. */
    const val ASK_TOOL = "Bash"
    const val ASK_PREVIEW = "git status"
    const val ASK_TITLE = "Run command"
    const val ASK_RULE = "git status"
    // preview/recording mode uses a destructive command so the permission card shows danger styling
    const val PREVIEW_ASK_PREVIEW = "rm -rf ./build/cache"
    const val PREVIEW_ASK_RULE = "rm:*"

    /** Reply body, split into chunks so it visibly streams in. */
    val REPLY_CHUNKS = listOf(
        "Here's a quick read on where things stand:\n\n",
        "- The working tree is clean on `main`\n- The demo flow is wired through the normal message path\n\n",
        "Want me to start on the next change, or open a specific file first?",
    )

    /** Reply used when no permission step is involved (later turns). */
    val PLAIN_REPLY_CHUNKS = listOf(
        "Got it. ",
        "Here's what I'd do:\n\n1. Make the change in the relevant module\n2. Add a small test\n3. Run the build to confirm\n\n",
        "Should I go ahead?",
    )

    /** Sample git-flow state (phase 3A): a worktree branch with three changes, one commit ahead. */
    fun gitFlowFiles(): List<dev.ccpocket.protocol.GitFlowFile> = listOf(
        dev.ccpocket.protocol.GitFlowFile("src/main/App.kt", "M"),
        dev.ccpocket.protocol.GitFlowFile("src/main/Router.kt", "M", staged = true),
        dev.ccpocket.protocol.GitFlowFile("docs/notes.md", "?"),
    )

    /** Demo-mode reply to a git-flow request: reads show the sample, actions "succeed" and clear the changes. */
    fun gitFlowReply(r: dev.ccpocket.protocol.GitFlowRequest): dev.ccpocket.protocol.GitFlowResult {
        val committed = r.op == dev.ccpocket.protocol.GIT_FLOW_COMMIT
        val removed = r.op == dev.ccpocket.protocol.GIT_FLOW_REMOVE_WORKTREE
        return dev.ccpocket.protocol.GitFlowResult(
            r.requestId, r.op, ok = true, isRepo = !removed, branch = "v77/claude-demo-a1b2",
            upstream = if (r.op == dev.ccpocket.protocol.GIT_FLOW_PUSH || r.op == dev.ccpocket.protocol.GIT_FLOW_PR) "origin/v77/claude-demo-a1b2" else null,
            ahead = if (committed) 1 else 0, worktree = true,
            files = if (committed) emptyList() else gitFlowFiles(),
            prUrl = if (r.op == dev.ccpocket.protocol.GIT_FLOW_PR) "https://example.com/alex/demo/pull/12" else null,
        )
    }

    /** Sample Tailscale probe: a generic tailnet, no account name. */
    fun tailscaleStatus(): dev.ccpocket.protocol.TailscaleStatus = dev.ccpocket.protocol.TailscaleStatus(
        state = dev.ccpocket.protocol.TAILSCALE_READY,
        tailnet = "example.ts.net",
        ip = "100.64.1.2",
        os = dev.ccpocket.protocol.TAILSCALE_OS_LINUX,
    )

    /** Sample 0.4 agent catalog for Demo mode and previews. */
    fun agentCatalog(): List<AgentInfo> = listOf(
        AgentInfo(
            id = "claude",
            displayName = "Claude",
            installed = true,
            version = "2.1.4",
            loggedIn = true,
            account = "Claude Pro subscription",
            models = listOf("claude-opus-4-6", "claude-sonnet-4-6", "claude-haiku-4-5"),
            defaultModel = "claude-sonnet-4-6",
        ),
        AgentInfo(
            id = "codex",
            displayName = "Codex",
            installed = true,
            version = "0.42.0",
            loggedIn = true,
            account = "ChatGPT Plus subscription",
            models = listOf("gpt-5.4", "gpt-5.3-codex", "o4-mini"),
            defaultModel = "gpt-5.4",
        ),
        AgentInfo(
            id = "agy",
            displayName = "Antigravity",
            installed = true,
            version = "1.8.0",
            loggedIn = true,
            account = "Google account",
            models = listOf("gemini-4-neon", "gemini-3.5-pro", "gemini-3.5-flash"),
            defaultModel = "gemini-4-neon",
        ),
        AgentInfo(
            id = "grok",
            displayName = "Grok",
            installed = false,
            installHint = "npm install -g @xai/grok-cli",
        ),
    )

    /** Sample 0.4 recent project history for Demo mode and previews. */
    fun projectHistory(): List<ProjectEntry> = listOf(
        ProjectEntry(
            path = "/home/vniverse/projects/v77-remote",
            name = "v77-remote",
            lastUsedEpochMs = ago(4 * MIN),
            agents = listOf("claude", "agy"),
            threadCount = 12,
        ),
        ProjectEntry(
            path = "/home/vniverse/projects/relay-core",
            name = "relay-core",
            lastUsedEpochMs = ago(45 * MIN),
            agents = listOf("claude", "codex"),
            threadCount = 5,
        ),
        ProjectEntry(
            path = "/home/vniverse/projects/v77-web",
            name = "v77-web",
            lastUsedEpochMs = ago(3 * HOUR),
            agents = listOf("agy"),
            threadCount = 3,
        ),
        ProjectEntry(
            path = "/home/vniverse/projects/notes-cli",
            name = "notes-cli",
            lastUsedEpochMs = ago(26 * HOUR),
            agents = listOf("codex"),
            threadCount = 2,
        ),
        ProjectEntry(
            path = "/home/vniverse/dotfiles",
            name = "dotfiles",
            lastUsedEpochMs = ago(4 * DAY),
            agents = listOf("claude"),
            threadCount = 1,
        ),
    )

    // ── Phase 3B: imported threads (generic demo data) ───────────────────────────────────────────
    const val THREAD_FREE_ID = "5b0c1d2e-3f40-4a51-8b62-73849a5b6c01"
    const val THREAD_HELD_ID = "5b0c1d2e-3f40-4a51-8b62-73849a5b6c02"

    fun threads(): List<ThreadEntry> = listOf(
        ThreadEntry("claude", THREAD_FREE_ID, "/home/vniverse/projects/v77-remote", "Fix retry backoff in the worker pool", ago(2 * HOUR)),
        ThreadEntry("claude", THREAD_HELD_ID, "/home/vniverse/projects/v77-remote", "Review the relay reconnect flow", ago(5 * HOUR), heldBy = "claude-main"),
        ThreadEntry("codex", "5b0c1d2e-3f40-4a51-8b62-73849a5b6c03", "/home/vniverse/projects/relay-core", "List the failing tests", ago(26 * HOUR)),
        ThreadEntry("claude", "5b0c1d2e-3f40-4a51-8b62-73849a5b6c04", "/home/vniverse/dotfiles", "Continued session", ago(4 * DAY)),
    )

    /** An imported turn: the prompt, three tool calls (Worked for 3m 16s) and the clean answer. */
    fun threadTranscript(req: ThreadTranscriptGet): ThreadTranscript {
        val entry = threads().firstOrNull { it.threadId == req.threadId && it.agent == req.agent }
            ?: return ThreadTranscript(req.requestId, ok = false, error = "not_found", agent = req.agent, threadId = req.threadId)
        val rows = listOf(
            HistoryMessage(ChatRole.USER, "Add exponential backoff with capped jitter and make the flaky network test stable.", seq = 1),
            HistoryMessage(ChatRole.TOOL, "src/pool/WorkerPool.kt", tool = "Read", ok = true, durationSec = 38, seq = 2),
            HistoryMessage(ChatRole.TOOL, "src/pool/RetryPolicy.kt", tool = "Edit", ok = true, durationSec = 92, seq = 3),
            HistoryMessage(ChatRole.TOOL, "./gradlew test --tests RetryPolicyTest", tool = "Bash", ok = true, durationSec = 66, seq = 4),
            HistoryMessage(
                ChatRole.ASSISTANT,
                "Backoff is in. `RetryPolicy.nextDelayMs()` now uses decorrelated jitter capped at 15 s, and the flaky test no longer depends on wall-clock timing.\n\n- **Cap:** 15 000 ms, jitter on by default\n- **Tests:** `RetryPolicyTest` passes 12 of 12",
                seq = 5,
            ),
        )
        return ThreadTranscript(
            req.requestId, ok = true, agent = entry.agent, threadId = entry.threadId, path = entry.path, title = entry.title,
            messages = rows, firstSeq = 1, hasMore = false, heldBy = entry.heldBy,
        )
    }
}
