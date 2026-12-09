package dev.ccpocket.app.desktop

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import dev.ccpocket.app.assertPresent
import dev.ccpocket.app.passArrivalGuard
import dev.ccpocket.app.present
import dev.ccpocket.app.resources.Res
import dev.ccpocket.app.resources.*
import dev.ccpocket.app.str
import dev.ccpocket.app.theme.PocketTheme
import dev.ccpocket.app.theme.ThemeMode
import dev.ccpocket.app.ui.tilde
import dev.ccpocket.protocol.AgentKind
import dev.ccpocket.protocol.PermissionAsk
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString

/**
 * Headless automated tests for the desktop shell. They render the real composables (driven by [SeedDesktopModel],
 * the canned [DesktopModel] — the live app uses [RepoDesktopModel] instead) and exercise the same code paths:
 * core navigation is present, selecting the Codex session surfaces its diff approval + flips the header model,
 * and "New session" opens its popover. No display required.
 */
@OptIn(ExperimentalTestApi::class)
class DesktopUiTest {







    @Test
    fun seedGroupMutationsTrackState() {
        val m = SeedDesktopModel()
        assertEquals(2, m.customGroups.size)
        m.createGroup("Docs")
        assertEquals(3, m.customGroups.size)
        val docs = m.customGroups.first { it.name == "Docs" }
        m.assignGroup("s2", docs.id)                                   // move the ungrouped session in
        assertEquals(docs.id, m.sessions.first { it.sessionId == "s2" }.group)
        m.renameGroup(docs.id, "Documentation")
        assertEquals("Documentation", m.customGroups.first { it.id == docs.id }.name)
        m.assignGroup("s1", null)                                      // move s1 out of Auth work
        assertEquals(null, m.sessions.first { it.sessionId == "s1" }.group)
        m.deleteGroup(docs.id)                                         // deleting drops its sessions to Ungrouped
        assertTrue(m.customGroups.none { it.id == docs.id })
        assertEquals(null, m.sessions.first { it.sessionId == "s2" }.group)
    }

    @Test
    fun seedSessionRenameTracksState() {
        // issue #158: the sidebar's inline rename commits through the model and the row title follows
        // (production routes it daemon-side and the Sessions re-push refreshes; the seed applies locally)
        val m = SeedDesktopModel()
        assertTrue(m.canRenameSessions)
        val before = m.sessions.first { it.sessionId == "s2" }
        m.renameSession("s2", "  Stream parser hardening  ")
        val after = m.sessions.first { it.sessionId == "s2" }
        assertEquals("Stream parser hardening", after.title, "the committed title is trimmed and adopted")
        assertEquals(before.group, after.group, "a rename must not disturb group membership")
    }


    @Test
    fun seedGroupCollapseToggles() {
        val m = SeedDesktopModel()
        assertTrue(!m.groupCollapsed("~/code/pairlet", "g-auth"))
        m.setGroupCollapsed("~/code/pairlet", "g-auth", true)
        assertTrue(m.groupCollapsed("~/code/pairlet", "g-auth"))
        m.setGroupCollapsed("~/code/pairlet", "g-auth", false)
        assertTrue(!m.groupCollapsed("~/code/pairlet", "g-auth"))
    }

    @Test
    fun runningRowsDedupeAgainstRunningPins() {
        val m = SeedDesktopModel()
        assertEquals(3, m.running.size)
        // pairlet is already represented by the running pin "Refactor auth module" — shown once, not twice
        assertEquals(2, m.runningVisible.size)
        assertTrue(m.runningVisible.none { it.second.name == "pairlet" })
    }



    @Test
    fun pinAndUnpinRoundTrip() {
        val m = SeedDesktopModel()
        assertEquals(3, m.pins.size)
        m.pin(m.sessions[1])                   // "Fix stream parser test"
        assertEquals(4, m.pins.size)
        assertTrue(m.isPinned("s2"))
        m.pin(m.sessions[1])                   // idempotent — no duplicate pin
        assertEquals(4, m.pins.size)
        m.movePin(3, 0)
        assertEquals("s2", m.pins[0].sessionId)
        m.unpin(m.pins[0])
        assertEquals(3, m.pins.size)
        assertTrue(!m.isPinned("s2"))
    }












    @Test
    fun jumpMachineSwitchesTheActiveBinding() {
        val m = SeedDesktopModel()
        assertEquals("acct-mbp", m.activeComputer?.accountId)
        m.jumpMachine(1)
        assertEquals("acct-studio", m.activeComputer?.accountId)
        m.jumpMachine(0)
        assertEquals("acct-mbp", m.activeComputer?.accountId)
    }






    @Test
    fun commandPaletteListsAndFilters() = runComposeUiTest {
        // render the palette alone so the only nodes are its own rows (the shell's sidebar would otherwise
        // also carry session titles and make a global text query meaningless)
        setContent { PocketTheme { CommandPalette(SeedDesktopModel()) {} } }
        waitForIdle()
        assertPresent(str(Res.string.palette_placeholder))                // placeholder
        assertPresent(str(Res.string.palette_switch_to, "mac-studio"))    // machine verbs lead the blank-query list
        assertPresent("pairlet")                           // a project row
        // sessions sit below the lazy viewport on a blank query (machine verbs push them down) —
        // filtering brings one into view, which is also the real usage path
        onAllNodes(hasSetTextAction()).onFirst().performTextInput("parser")
        waitForIdle()
        assertPresent("Fix stream parser test")              // label matches "parser"
        assertPresent(str(Res.string.tag_session))           // per-row type tag (machine rows carry ⌘n keycaps instead)
        assertTrue(!present("Tidy CI workflow"), "non-matching session filtered out")
        assertTrue(!present("dotfiles"), "non-matching project filtered out")
    }

    @Test
    fun commandPaletteCarriesMachineVerbs() = runComposeUiTest {
        setContent { PocketTheme { CommandPalette(SeedDesktopModel()) {} } }
        waitForIdle()
        assertPresent(str(Res.string.palette_switch_to, "mac-studio"))         // machine verb + ⌘n hint
        assertPresent("⌘0 2") // switcher chord: ⌘0 opens it, the digit picks the machine
        assertPresent(str(Res.string.palette_new_on, "Studio-MacBook"))      // machine-scoped action
        assertPresent(str(Res.string.palette_approve_on, "mac-studio"))        // the "needs you" verb from the attention queue
        assertPresent(str(Res.string.this_machine))                            // local machine detail
    }



    @Test
    fun appearanceControlSwitchesThemeMode() = runComposeUiTest {
        // desktop Appearance control (issue #63): a pick must reach model.themeMode — the live RepoDesktopModel
        // persists it and Main.kt feeds it to PocketTheme, so wiring the click through is the whole feature
        val model = SeedDesktopModel()
        setContent { PocketTheme { SettingsModal(model) {} } } // opens on the General tab; Appearance sits at its top
        assertPresent(str(Res.string.settings_appearance))
        onAllNodes(hasText(str(Res.string.appearance_light))).onFirst().performClick()
        waitForIdle()
        assertEquals(ThemeMode.LIGHT, model.themeMode)
        onAllNodes(hasText(str(Res.string.appearance_dark))).onFirst().performClick()
        waitForIdle()
        assertEquals(ThemeMode.DARK, model.themeMode)
    }

    @Test
    fun defaultModelOptionsFollowTheSelectedAgent() = runComposeUiTest {
        val model = SeedDesktopModel().apply {
            setDefaultModelFor(AgentKind.CLAUDE, "opus")
        }
        setContent { PocketTheme { SettingsModal(model) {} } }

        assertPresent("Fable")
        // by tag, not hasText("Codex"): the Appearance ▸ Accent color picker now also carries a "Codex"
        // option (issue #204), so the bare text is ambiguous — target the agent card explicitly
        onNodeWithTag("agent-card-CODEX").performScrollTo().performClick()
        waitForIdle()
        assertPresent("gpt-5.6-sol")
        assertTrue(!present("Fable"), "Codex must not show Claude model choices")
        onAllNodes(hasText("gpt-5.6-sol")).onFirst().performScrollTo().performClick()
        waitForIdle()

        assertEquals("gpt-5.6-sol", model.defaultModelFor(AgentKind.CODEX))
        assertEquals("opus", model.defaultModelFor(AgentKind.CLAUDE), "each agent keeps its own default")
    }

    @Test
    fun trayPopoverShowsRealApprovalsAndSessions() = runComposeUiTest {
        // was a static mockup showing the developer's own machine names (issue #111) — now driven by the
        // live-shaped SeedDesktopModel, so every row is real fleet state
        val model = SeedDesktopModel()
        setContent { PocketTheme { TrayPopover(model) } }
        assertPresent(str(Res.string.tray_needs_you).uppercase())  // menubar-presence handoff section grammar (#151)
        assertPresent(str(Res.string.running).uppercase())
        assertPresent("rm -rf ./build && ./gradlew clean") // a REAL fleet approval preview (mac-studio's Bash)
        assertPresent("mac-studio")                          // the owning machine chip, not a hardcoded name
        assertPresent("api-server")                          // a REAL running project on another machine
        // header derived from live fleet state — plural forms via the same resources the popover reads
        assertPresent(str(Res.string.tray_computers_many, 3) + " · " + str(Res.string.tray_sessions_many, 3))
        assertPresent(str(Res.string.tray_open_app))
        // (elapsed labels ride the process-wide TrayRunningSince clock — value coverage lives in
        // MenuBarStateTest, since "now" vs "1m" here would depend on suite timing)
        assertTrue(!present("⌘⏎"), "the keycap hint hides where the shortcut isn't wired (in-window overlay)")
    }

    @Test
    fun trayKeyHintShowsOnlyInTheMenuBarWindow() = runComposeUiTest {
        // the OS popover wires ⌘⏎ in its key handler and passes keyHint = true — only then is the cap honest
        setContent { PocketTheme { TrayPopover(SeedDesktopModel(), keyHint = true) } }
        assertPresent("⌘⏎")
    }

    @Test
    fun trayApprovalAllowRidesRealResolvePath() = runComposeUiTest {
        // Allow/Deny must go through model.resolveAttention — the same repo verdict the inline card and the
        // phone use — not a dead click. Resolving one leaves the fleet attention queue.
        val model = SeedDesktopModel()
        setContent { PocketTheme { TrayPopover(model) } }
        assertEquals(2, model.attention.size)
        passArrivalGuard() // the double-tap guard: a card that just appeared takes no decision yet
        onAllNodes(hasText(str(Res.string.allow))).onFirst().performClick() // rows compose in queue order — first Allow = first row
        waitForIdle()
        assertEquals(1, model.attention.size)
    }

    @Test
    fun trayOpenMainDismissesThePopover() = runComposeUiTest {
        val model = SeedDesktopModel().apply { showTray = true }
        setContent { PocketTheme { TrayPopover(model) } }
        onAllNodes(hasText(str(Res.string.tray_open_app))).onFirst().performClick()
        waitForIdle()
        assertTrue(!model.showTray, "Open cc-pocket dismisses the tray popover")
    }

    @Test
    fun trayExitIsExplicitAndCallsTheApplicationExitPath() = runComposeUiTest {
        val model = SeedDesktopModel().apply { showTray = true }
        var exited = false
        setContent { PocketTheme { TrayPopover(model, onExitApp = { exited = true }) } }

        onAllNodes(hasText(str(Res.string.tray_exit_app))).onFirst().performClick()
        waitForIdle()
        assertTrue(exited, "Exit cc-pocket must call the application-level exit callback")
        assertTrue(!model.showTray, "the in-window tray state is cleared before exiting")
    }

    @Test
    fun traySettingsGearOpensSettings() = runComposeUiTest {
        val model = SeedDesktopModel()
        var raised = false
        setContent { PocketTheme { TrayPopover(model, onOpenMain = { raised = true }) } }
        assertTrue(!model.showSettings)
        onAllNodes(hasContentDescription(str(Res.string.settings_title))).onFirst().performClick()
        waitForIdle()
        assertTrue(model.showSettings, "the gear opens Settings (was a dead clickable)")
        // Settings lives in the main window — from the menu-bar popover the gear must surface it too,
        // or the modal opens under whatever covers the buried window and reads as a dead click
        assertTrue(raised, "the gear also raises the main window")
    }

    @Test
    fun settingsMenuBarToggleFlipsTheModel() = runComposeUiTest {
        // issue #151: the menu-bar presence opt-out — General pane, same ToggleRow idiom as phone push
        val model = SeedDesktopModel()
        setContent { PocketTheme { SettingsModal(model) {} } }
        assertTrue(model.menuBarEnabled, "menu-bar presence defaults on")
        // the group sits below the General pane's first viewport — scroll it in before clicking
        onAllNodes(hasText(str(Res.string.settings_menu_bar_toggle))).onFirst().performScrollTo().performClick()
        waitForIdle()
        assertTrue(!model.menuBarEnabled)
        onAllNodes(hasText(str(Res.string.settings_menu_bar_toggle))).onFirst().performClick()
        waitForIdle()
        assertTrue(model.menuBarEnabled)
    }

    @Test
    fun trayHeaderCountsAggregateAcrossTheFleet() {
        val m = SeedDesktopModel()
        val (computers, sessions) = trayHeaderCounts(m)
        assertEquals(3, computers)             // three online computers (win-desktop is offline)
        assertEquals(3, sessions)              // three running projects across the whole fleet
        assertEquals(m.running.size, sessions) // the header count matches the un-deduped list the tray renders
    }

    @Test
    fun trayStatsLabelPluralizes() = runComposeUiTest {
        // singular counts flow through the *_one resources (the plural path is pinned by
        // trayPopoverShowsRealApprovalsAndSessions above) — assert through real composition, since
        // the label now resolves compose-resources and no longer exists as a pure function.
        val base = SeedDesktopModel()
        val model = object : DesktopModel by base {
            override val machines = base.machines.filter { it.computer.online }.take(1)
            override val running = base.running.take(1)
        }
        setContent { PocketTheme { TrayPopover(model) } }
        waitForIdle()
        assertPresent(str(Res.string.tray_computers_one, 1) + " · " + str(Res.string.tray_sessions_one, 1))
    }

    @Test
    fun trayVisibleCapsAndCountsOverflow() {
        assertEquals(listOf(1, 2, 3) to 2, trayVisible(listOf(1, 2, 3, 4, 5), 3)) // caps to max, 2 hidden
        assertEquals(listOf(1, 2) to 0, trayVisible(listOf(1, 2), 3))             // under the cap, none hidden
        assertEquals(emptyList<Int>() to 0, trayVisible(emptyList(), 3))
        // the seed fleet fits both section caps without overflow
        val m = SeedDesktopModel()
        assertTrue(m.attention.size <= TRAY_MAX_APPROVALS && m.running.size <= TRAY_MAX_RUNNING)
    }

    @Test
    fun trayQuestionAskRoutesToSessionInsteadOfBareAllow() = runComposeUiTest {
        // an AskUserQuestion's answer must ride the ALLOW as an answers map — a bare ALLOW reads "did not
        // answer" to the CLI — so question rows swap Deny/Allow for an "Answer in session" jump
        val q = DkAttention(
            "ask-q", "acct-studio", "mac-studio", DkOs.MAC, "AskUserQuestion", "Which approach should I take?",
            seconds = null, live = true, question = true,
        )
        val model = object : DesktopModel by SeedDesktopModel() {
            override val attention = listOf(q)
        }
        setContent { PocketTheme { TrayPopover(model) } }
        assertPresent(str(Res.string.tray_answer_in_session))
        assertTrue(!present(str(Res.string.deny)), "question rows must not offer a bare Deny/Allow")
    }

    @Test
    fun rememberCheckboxTogglesAndRidesAllow() = runComposeUiTest {
        // regression: the checkbox used to be a dead decoration — unclickable, remember always false
        val ask = PermissionAsk(convoId = "c", askId = "a", tool = "Bash", inputPreview = "npm test", title = "Run command", rule = "Bash(npm test:*)")
        var allowedRemember: Boolean? = null
        setContent {
            PocketTheme {
                InlinePermCard(ask, AgentKind.CLAUDE, "~/code", null, onAllow = { allowedRemember = it }, onDeny = {})
            }
        }
        assertPresent(str(Res.string.perm_remember_session))
        onAllNodes(hasText(str(Res.string.perm_remember_session))).onLast().performClick()
        waitForIdle()
        onAllNodes(hasText(str(Res.string.allow))).onLast().performClick()
        waitForIdle()
        assertEquals(true, allowedRemember)
    }

    @Test
    fun rememberCheckboxHiddenWithoutRule() = runComposeUiTest {
        // no rule to remember → the checkbox would be a lie; plan decisions are one-off too (issue #10)
        val ask = PermissionAsk(convoId = "c", askId = "a", tool = "ExitPlanMode", inputPreview = "plan", title = "Approve plan", rule = "Plan(x)")
        setContent {
            PocketTheme {
                InlinePermCard(ask, AgentKind.CLAUDE, "~/code", null, onAllow = {}, onDeny = {})
            }
        }
        assertTrue(!present(str(Res.string.perm_remember_session)), "plan approvals must not offer remember")
    }

    // ── model logic (no composition) ─────────────────────────────────────────

    @Test
    fun seedModelSelectionTracksSession() {
        val m = SeedDesktopModel()
        assertEquals("s1", m.selectedSessionId)
        assertEquals("Refactor auth module", m.chatTitle)
        assertEquals(AgentKind.CLAUDE, m.chatAgent)
        assertEquals(null, m.ask) // Claude session, not pending
        m.selectSession(m.sessions[2])              // the Codex pending session
        assertEquals("s3", m.selectedSessionId)
        assertEquals(AgentKind.CODEX, m.chatAgent)
        assertTrue(m.ask?.diff != null, "Codex pending session surfaces a diff approval")
        m.resolve(allow = true, remember = false)
        assertEquals(null, m.ask, "resolving clears the ask")
    }

    @Test
    fun seedSettingsDefaultsAreMutable() {
        val m = SeedDesktopModel()
        assertEquals(AgentKind.CLAUDE, m.defaultAgent)
        m.defaultAgent = AgentKind.CODEX
        assertEquals(AgentKind.CODEX, m.defaultAgent)
        assertTrue(m.appVersion.isNotBlank()) // don't pin the literal — the seed tracks each release's version
    }

    @Test
    fun desktopSettingsScopesDefaultEffortToTheSelectedAgent() = runComposeUiTest {
        val m = SeedDesktopModel().apply {
            defaultAgent = AgentKind.CLAUDE
            defaultEffort = "high"
            defaultAgent = AgentKind.CODEX
            settingsEffortOptions = listOf("low", "ultra")
        }
        setContent { PocketTheme { SettingsModal(m) {} } }
        waitForIdle()

        onAllNodes(hasText("ultra")).onFirst().performScrollTo().performClick()
        waitForIdle()

        assertEquals("ultra", m.defaultEffort)
        m.defaultAgent = AgentKind.CLAUDE
        assertEquals("high", m.defaultEffort, "choosing a Codex effort must not rewrite Claude")
    }

    @Test
    fun seedDataInvariants() {
        val m = SeedDesktopModel()
        assertTrue(m.sessions.isNotEmpty())
        assertEquals(1, m.sessions.count { it.pending > 0 }, "exactly one session awaits approval")
        assertTrue(m.sessions.any { it.agent == AgentKind.CODEX }, "a Codex session exists")
        assertTrue(
            m.computers.any { it.online } && m.computers.any { !it.online },
            "seed has both online and offline computers",
        )
    }
    // ── session archive (issue #202) ──────────────────────────────────────────────────────────────



}
