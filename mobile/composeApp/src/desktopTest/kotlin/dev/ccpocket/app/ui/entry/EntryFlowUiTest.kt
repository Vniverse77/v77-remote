package dev.ccpocket.app.ui.entry

import dev.ccpocket.app.advanceFrameAndWait

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import dev.ccpocket.app.data.PocketRepository
import dev.ccpocket.app.pairing.PairedDaemon
import dev.ccpocket.app.present
import dev.ccpocket.app.resources.Res
import dev.ccpocket.app.resources.set2_p_notifications
import dev.ccpocket.app.resources.cancel
import dev.ccpocket.app.resources.cfg_mode_default
import dev.ccpocket.app.resources.cfg_mode_full
import dev.ccpocket.app.resources.cfg_mode_plan
import dev.ccpocket.app.resources.cfg_model_none
import dev.ccpocket.app.resources.cfg_start
import dev.ccpocket.app.resources.cfm_cta
import dev.ccpocket.app.resources.cfm_once
import dev.ccpocket.app.resources.cfm_title
import dev.ccpocket.app.resources.cfm_workdir
import dev.ccpocket.app.resources.codex_preset_autonomous
import dev.ccpocket.app.resources.codex_preset_balanced
import dev.ccpocket.app.resources.codex_preset_cautious
import dev.ccpocket.app.resources.dir_picker_options
import dev.ccpocket.app.resources.dir_picker_use_here
import dev.ccpocket.app.resources.label_mode
import dev.ccpocket.app.resources.pair_code_label
import dev.ccpocket.app.resources.pair_cta
import dev.ccpocket.app.resources.pair_helper_incomplete
import dev.ccpocket.app.resources.pair_route_scan
import dev.ccpocket.app.resources.home_add_computer
import dev.ccpocket.app.resources.proj_settings
import dev.ccpocket.app.resources.sb_section_settled
import dev.ccpocket.app.resources.sb_section_working
import dev.ccpocket.app.resources.settings_cat_connections
import dev.ccpocket.app.resources.scan_kept_many
import dev.ccpocket.app.resources.scan_without_camera
import dev.ccpocket.app.resources.scan_use_code
import dev.ccpocket.app.str
import dev.ccpocket.app.theme.PocketTheme
import dev.ccpocket.app.ui.DirectoryPickerSheet
import dev.ccpocket.app.ui.PairScanRoute
import dev.ccpocket.app.ui.PairingScreen
import dev.ccpocket.app.ui.tmux.SessionsHomeScreen
import dev.ccpocket.protocol.AgentKind
import dev.ccpocket.protocol.AgentModePreset
import dev.ccpocket.protocol.PermissionMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The entry flow as it actually reaches the screen, at the release baseline (iPhone 17, 402 × 874 pt).
 *
 * `EntryUiTest` pins the rules; this file pins the CONSEQUENCES: that the camera is never mounted by
 * default, that Projects creates work through exactly one control (the #260 FAB) and no longer carries a
 * standalone open-folder row, that `Options` and a mode row start nothing, and that `Start` starts exactly
 * once. Every one of those is a behaviour a visual pass can silently invert.
 */
@OptIn(ExperimentalTestApi::class)
class EntryFlowUiTest {

    private val W = 402
    private val H = 874
    private val dir = "/Users/alex/code/cc-pocket"

    private fun account() = PairedDaemon(
        relay = "wss://test.invalid", accountId = "acct-entry", daemonPub = "pub",
        deviceId = "dev", credential = "cred", hostName = "alex-macbook",
    )

    /** Compose [content] against a repository in a real 402 × 874 scene at [fontScale]. */
    private fun baseline(
        fontScale: Float = 1f,
        dark: Boolean = true,
        seed: PocketRepository.() -> Unit = {},
        content: @Composable (PocketRepository) -> Unit,
        assertions: SkikoComposeUiTest.() -> Unit,
    ) = runDesktopComposeUiTest(W, H) {
        mainClock.autoAdvance = false
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) {
                val scope = rememberCoroutineScope()
                val repo = remember { PocketRepository(scope, account()).apply(seed) }
                PocketTheme(dark = dark) { Box(Modifier.fillMaxSize()) { content(repo) } }
            }
        }
        advanceFrameAndWait()
        assertions()
    }

    /** Nothing consequential may spill past the 402 pt viewport. */
    private fun SkikoComposeUiTest.assertWithinViewport(text: String) {
        val b = onAllNodes(hasText(text, substring = true)).onFirst().getUnclippedBoundsInRoot()
        assertTrue(b.left.value >= -0.5f, "\"$text\" starts off-screen at ${b.left}")
        assertTrue(b.right.value <= W + 0.5f, "\"$text\" overflows the ${W}pt viewport, ending at ${b.right}")
    }

    // ══ pairing ════════════════════════════════════════════════════════════════════════════════════

    @Test
    fun pairingIsCodeFirstAndNeverOpensTheCameraByDefault() = baseline(
        content = { PairingScreen(it) },
    ) {
        // the six-digit field and its canonical action own the hierarchy…
        assertTrue(
            onAllNodes(hasContentDescription(str(Res.string.pair_code_label))).fetchSemanticsNodes().isNotEmpty(),
            "the six-digit field is on the first frame and is announced",
        )
        assertTrue(present(str(Res.string.pair_cta)), "Pair computer is the canonical action")
        assertTrue(present(str(Res.string.pair_helper_incomplete)), "…and it says what the field is waiting for")
        // …while scanning is an explicit ROUTE, not the page itself: the scanner surface is not mounted
        assertTrue(present(str(Res.string.pair_route_scan)), "Scan QR code stays reachable as a secondary route")
        // judged by copy only the scanner shows: its title is, by design, the same words as the route's label
        assertFalse(present(str(Res.string.scan_without_camera)), "the scanner surface must not be on the default frame")
        assertFalse(present(str(Res.string.scan_use_code)), "…nor any of its camera-free fallbacks")

        val codeBottom = onAllNodes(hasContentDescription(str(Res.string.pair_code_label))).onFirst()
            .getUnclippedBoundsInRoot().bottom
        val scanTop = onAllNodes(hasText(str(Res.string.pair_route_scan))).onFirst().getUnclippedBoundsInRoot().top
        assertTrue(scanTop > codeBottom, "the scan route sits BELOW the code field, never above it")
        assertWithinViewport(str(Res.string.pair_cta))
    }

    @Test
    fun openingScanRoutesToTheScannerAndBackWithoutLosingTheDigits() = baseline(
        content = { PairingScreen(it) },
    ) {
        // type two digits, then take the explicit scan route
        onAllNodes(hasContentDescription(str(Res.string.pair_code_label))).onFirst().performTextInput("42")
        advanceFrameAndWait()
        onAllNodes(hasText(str(Res.string.pair_route_scan))).onFirst().performClick()
        advanceFrameAndWait()
        onAllNodes(hasText(str(Res.string.scan_without_camera), ignoreCase = true)).onFirst().assertExists()
        // …and the scanner is not a dead end: it states that the digits survived and repeats both routes
        assertTrue(present(str(Res.string.scan_kept_many, 2)), "the entered digits are preserved and said so")
        assertTrue(present(str(Res.string.scan_use_code)), "the code route is repeated here, not linked away")

        onAllNodes(hasText(str(Res.string.scan_use_code))).onFirst().performClick()
        advanceFrameAndWait()
        assertTrue(present(str(Res.string.pair_cta)), "back on the pairing surface")
        assertTrue(present("4") && present("2"), "the digits are still in the field")
    }

    @Test
    fun anUnusableCameraKeepsBothPairingRoutes() = runDesktopComposeUiTest(W, H) {
        var usedCode = 0
        var pasted = 0
        setContent {
            PocketTheme {
                // 3 digits already typed; the route reports what survived regardless of the camera
                PairScanRoute(digitsEntered = 3, onBack = {}, onScanned = {}, onUseCode = { usedCode++ }, onPasteLink = { pasted++ })
            }
        }
        advanceFrameAndWait()
        assertTrue(present(str(Res.string.scan_kept_many, 3)))
        onAllNodes(hasText(str(Res.string.scan_use_code))).onFirst().performClick()
        assertEquals(1, usedCode, "the code route completes pairing on its own")
    }

    // ══ Projects ═══════════════════════════════════════════════════════════════════════════════════

    /** The unclipped bounds of a control identified by its localized content description. */
    private fun SkikoComposeUiTest.target(description: String) =
        onAllNodes(hasContentDescription(description)).onFirst().getUnclippedBoundsInRoot()

    @Test
    fun sessionsHomeShowsMachinesAgentCardsAndAddComputer() = baseline(
        seed = { enterDemo() },
        content = { SessionsHomeScreen(it) },
    ) {
        assertTrue(present("V77"), "brand title appears")
        assertTrue(present("Studio-MacBook", substring = true), "paired online machine section appears")
        assertTrue(present("Claude RC"), "Claude RC session row appears")
        assertTrue(present("Antigravity RC"), "Antigravity RC session row appears")
        assertTrue(present(str(Res.string.sb_section_working)), "Working section appears for busy session")
        assertTrue(present(str(Res.string.sb_section_settled)), "Settled section appears for idle session")
        assertTrue(present(str(Res.string.home_add_computer)), "Add computer entry is visible")
        assertFalse(present("tmux -L", substring = true), "no raw tmux socket mono text on rows")
    }

    @Test
    fun sessionsHomeSettingsButtonOpensSettings() = baseline(
        seed = { enterDemo() },
        content = { SessionsHomeScreen(it) },
    ) {
        onAllNodes(hasContentDescription(str(Res.string.proj_settings))).onFirst().performClick()
        advanceFrameAndWait()
        // the new SettingsShell (2C) phone landing lists its grouped pages, and the home list is gone
        assertTrue(present(str(Res.string.set2_p_notifications)), "Settings button opens the SettingsShell")
        assertFalse(present(str(Res.string.home_add_computer)), "home list is replaced by Settings")
    }

    // ══ directory picker ═══════════════════════════════════════════════════════════════════════════

    @Test
    fun pickerStartsFromStartHereAndNeverFromOptions() = runDesktopComposeUiTest(W, H) {
        var options = 0
        var starts = 0
        lateinit var repo: PocketRepository
        setContent {
            val scope = rememberCoroutineScope()
            repo = remember { PocketRepository(scope).also { it.enterDemo(); it.directories.clear() } }
            PocketTheme {
                DirectoryPickerSheet(
                    repo, onDismiss = {}, onTypePath = {},
                    onOptions = { options++ }, onStart = { starts++ },
                )
            }
        }
        advanceFrameAndWait()
        // Options opens configuration and starts NOTHING
        onAllNodes(hasText(str(Res.string.dir_picker_options))).onFirst().performClick()
        advanceFrameAndWait()
        assertEquals(1, options)
        assertEquals(0, starts, "Options must not start a session")
        assertNull(repo.convoId.value)

        // Start here starts exactly once, however many times it is tapped
        val startHere = onAllNodes(hasText(str(Res.string.dir_picker_use_here), substring = true)).onFirst()
        startHere.performClick(); advanceFrameAndWait()
        startHere.performClick(); advanceFrameAndWait()
        assertEquals(1, starts, "a repeated tap on Start here must not start a second session")
    }

    // ══ configure ══════════════════════════════════════════════════════════════════════════════════

    /** The configuration sheet against a real repository, with the picked combination captured. */
    private fun configure(
        agent: AgentKind = AgentKind.CLAUDE,
        fontScale: Float = 1f,
        codexPresets: List<AgentModePreset> = emptyList(),
        fullAccessConfirmed: Boolean = false,
        onFullAccessConfirmed: () -> Unit = {},
        onPicked: (PermissionMode, AgentKind, String?, String?, String?) -> Unit = { _, _, _, _, _ -> },
        assertions: SkikoComposeUiTest.() -> Unit,
    ) = runDesktopComposeUiTest(W, H) {
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) {
                PocketTheme {
                    ConfigureSessionSheet(
                        workdir = dir, agent = agent, computer = "alex-macbook",
                        modePresetsFor = { a -> if (a == AgentKind.CODEX) codexPresets else emptyList() },
                        fullAccessConfirmed = fullAccessConfirmed,
                        onFullAccessConfirmed = onFullAccessConfirmed,
                        onPick = onPicked, onDismiss = {},
                    )
                }
            }
        }
        advanceFrameAndWait()
        assertions()
    }

    @Test
    fun selectingAnOrdinaryModeSelectsAndDoesNotStart() {
        var picks = 0
        configure(onPicked = { _, _, _, _, _ -> picks++ }) {
            onAllNodes(hasText(str(Res.string.cfg_mode_plan))).onFirst()
                .performSemanticsAction(SemanticsActions.OnClick)
            advanceFrameAndWait()
            assertEquals(0, picks, "a mode row selects — it never commits the session")
            // …and Start then commits THAT selection, exactly once
            val start = onAllNodes(hasText(str(Res.string.cfg_start), substring = true)).onFirst()
            start.performClick(); advanceFrameAndWait()
            start.performClick(); advanceFrameAndWait()
            assertEquals(1, picks, "Start commits once; a second tap has nothing left to start")
        }
    }

    /**
     * #363: the MODEL resets across a backend switch (a Claude alias is not a model Codex can run) but the
     * MODE travels as its value pair — under the backend's own name for it. "Plan" is Codex's "Cautious",
     * and resetting it instead is what silently dropped users onto a different permission rung.
     */
    @Test
    fun switchingAgentResetsTheModelAndCarriesTheModeAsAValuePair() {
        var picked: Triple<PermissionMode, AgentKind, String?>? = null
        configure(onPicked = { m, a, native, model, _ -> picked = Triple(m, a, model) }) {
            // choose a non-default Claude rung, then switch backends
            onAllNodes(hasText(str(Res.string.cfg_mode_plan))).onFirst()
                .performSemanticsAction(SemanticsActions.OnClick)
            advanceFrameAndWait()
            onAllNodes(hasText("Codex")).onFirst().performSemanticsAction(SemanticsActions.OnClick)
            advanceFrameAndWait()
            // Codex's own ladder is on screen — the same meaning, never Claude's wording
            assertTrue(present(str(Res.string.codex_preset_cautious)), "the Codex ladder replaces Claude's")
            assertFalse(present(str(Res.string.cfg_mode_plan)), "a Claude LABEL must not survive the switch")

            onAllNodes(hasText(str(Res.string.cfg_start), substring = true)).onFirst().performClick()
            advanceFrameAndWait()
            val p = picked
            assertTrue(p != null && p.second == AgentKind.CODEX)
            assertEquals(PermissionMode.PLAN, p!!.first, "the hand-picked rung travelled as its value pair")
            assertNull(p.third, "and the model reset to 'follow the computer's default'")
        }
    }

    /**
     * The new-session ladder follows the daemon's advertised vocabulary too — not just the in-chat sheet.
     *
     * This is the half of the anti-skew feature that was built and then not connected: `modePresets` reached
     * [dev.ccpocket.app.ui.ModeSheet] but no production caller ever handed one to this surface, so a daemon
     * that added, removed or reordered a Codex preset changed the mid-session sheet and left the surface that
     * STARTS the session offering rows the backend no longer has.
     */
    @Test
    fun theNewSessionLadderFollowsTheDaemonAdvertisedVocabulary() {
        // deliberately NOT the built-in order (cautious, balanced, autonomous, full), and one rung short
        val advertised = listOf(
            AgentModePreset(PermissionMode.DEFAULT, "balanced", "Balanced", recommended = true),
            AgentModePreset(PermissionMode.BYPASS_PERMISSIONS, "full", "Full access"),
            AgentModePreset(PermissionMode.PLAN, "cautious", "Cautious", danger = true),
        )
        configure(agent = AgentKind.CODEX, codexPresets = advertised) {
            fun topOf(text: String) = onAllNodes(hasText(text)).onFirst().getUnclippedBoundsInRoot().top.value
            assertFalse(
                present(str(Res.string.codex_preset_autonomous)),
                "a rung this daemon does not advertise must not be offered — it would start under a preset the backend dropped",
            )
            assertTrue(present(str(Res.string.codex_preset_balanced)), "…while the ones it does advertise are all here")
            assertTrue(present(str(Res.string.codex_preset_cautious)))
            assertTrue(present(str(Res.string.cfg_mode_full)))
            // the daemon owns the ORDER, and the App renders it verbatim rather than re-sorting to its own table
            assertTrue(
                topOf(str(Res.string.codex_preset_balanced)) < topOf(str(Res.string.cfg_mode_full)),
                "the advertised order leads with Balanced",
            )
            assertTrue(
                topOf(str(Res.string.cfg_mode_full)) < topOf(str(Res.string.codex_preset_cautious)),
                "…and puts Cautious last, where the daemon put it",
            )
        }
    }

    /**
     * …and the one thing the daemon does NOT get to own: the Full-access confirmation.
     *
     * `danger` is emphasis, and the advertisement above carries no danger flag on its bypass row. Keying the
     * gate on that flag would let a daemon (older, misconfigured or hostile) delete the single confirmation
     * standing between one tap and unrestricted filesystem access, so the gate keys on the MODE instead —
     * the same split [dev.ccpocket.app.ui.ModeSheet]'s Codex branch already makes.
     */
    @Test
    fun anAdvertisedBypassRowStillCannotSkipTheFullAccessConfirmation() {
        var picks = 0
        val advertised = listOf(
            AgentModePreset(PermissionMode.DEFAULT, "balanced", "Balanced", recommended = true),
            AgentModePreset(PermissionMode.BYPASS_PERMISSIONS, "full", "Full access"), // no danger flag
        )
        configure(agent = AgentKind.CODEX, codexPresets = advertised, onPicked = { _, _, _, _, _ -> picks++ }) {
            onAllNodes(hasText(str(Res.string.cfg_mode_full))).onFirst()
                .performSemanticsAction(SemanticsActions.OnClick)
            advanceFrameAndWait()
            onAllNodes(hasText(str(Res.string.cfg_start), substring = true)).onFirst().performClick()
            advanceFrameAndWait()
            assertTrue(present(str(Res.string.cfm_title)), "Full access confirms first, whatever the wire said about danger")
            assertEquals(0, picks, "…and nothing has started yet")
        }
    }





    @Test
    fun fullAccessConfirmsFirstAndCancelStartsNothing() {
        var picks = 0
        configure(onPicked = { _, _, _, _, _ -> picks++ }) {
            onAllNodes(hasText(str(Res.string.cfg_mode_full))).onFirst()
                .performSemanticsAction(SemanticsActions.OnClick)
            advanceFrameAndWait()
            assertEquals(0, picks)
            onAllNodes(hasText(str(Res.string.cfg_start), substring = true)).onFirst().performClick()
            advanceFrameAndWait()
            // the confirmation names the agent, the workdir and the computer — all real
            assertTrue(present(str(Res.string.cfm_title)), "Start on Full access opens the confirmation")
            onAllNodes(hasText(str(Res.string.cfm_workdir), ignoreCase = true)).onFirst().assertExists()
            assertTrue(present("alex-macbook", substring = true), "…and names the computer it reaches")
            assertEquals(0, picks, "the confirmation has not started anything yet")

            onAllNodes(hasText(str(Res.string.cancel))).onFirst().performClick()
            advanceFrameAndWait()
            assertEquals(0, picks, "Cancel starts nothing")
            assertTrue(present(str(Res.string.cfg_mode_full)), "…and returns to configuration")
            // the selection survived: Start opens the SAME confirmation again
            onAllNodes(hasText(str(Res.string.cfg_start), substring = true)).onFirst().performClick()
            advanceFrameAndWait()
            assertTrue(present(str(Res.string.cfm_title)), "Full access is still the selected mode")
            onAllNodes(hasText(str(Res.string.cfm_cta))).onFirst().performClick()
            advanceFrameAndWait()
            assertEquals(1, picks, "confirming starts exactly one session")
        }
    }

    /** The confirmation is shown until it is accepted once: accepting reports it, Cancel does not. */
    @Test
    fun acceptingTheFullAccessConfirmationIsReportedAndCancelIsNot() {
        var picks = 0
        var accepted = 0
        configure(onPicked = { _, _, _, _, _ -> picks++ }, onFullAccessConfirmed = { accepted++ }) {
            onAllNodes(hasText(str(Res.string.cfg_mode_full))).onFirst()
                .performSemanticsAction(SemanticsActions.OnClick)
            advanceFrameAndWait()
            onAllNodes(hasText(str(Res.string.cfg_start), substring = true)).onFirst().performClick()
            advanceFrameAndWait()
            assertTrue(present(str(Res.string.cfm_once)), "the confirmation says it is only asked once")
            onAllNodes(hasText(str(Res.string.cancel))).onFirst().performClick()
            advanceFrameAndWait()
            assertEquals(0, accepted, "Cancel is not an acceptance")

            onAllNodes(hasText(str(Res.string.cfg_start), substring = true)).onFirst().performClick()
            advanceFrameAndWait()
            onAllNodes(hasText(str(Res.string.cfm_cta))).onFirst().performClick()
            advanceFrameAndWait()
            assertEquals(1, accepted, "confirming is reported so the host can remember it")
            assertEquals(1, picks, "…and starts exactly one session")
        }
    }

    /** Once accepted, Start on Full access starts directly — the confirmation does not come back. */
    @Test
    fun anAcceptedFullAccessConfirmationIsNotShownAgain() {
        var picked: PermissionMode? = null
        var accepted = 0
        configure(
            fullAccessConfirmed = true,
            onFullAccessConfirmed = { accepted++ },
            onPicked = { m, _, _, _, _ -> picked = m },
        ) {
            onAllNodes(hasText(str(Res.string.cfg_mode_full))).onFirst()
                .performSemanticsAction(SemanticsActions.OnClick)
            advanceFrameAndWait()
            onAllNodes(hasText(str(Res.string.cfg_start), substring = true)).onFirst().performClick()
            advanceFrameAndWait()
            assertFalse(present(str(Res.string.cfm_title)), "no confirmation once it was accepted")
            assertEquals(PermissionMode.BYPASS_PERMISSIONS, picked, "Start commits Full access directly")
            assertEquals(0, accepted, "nothing new was accepted")
        }
    }

    @Test
    fun at200PercentTypeTheContextAndTheStartControlStayReachable() = configure(fontScale = 2f) {
        // the pinned zones survive the body growing: the workdir is still readable and Start is on screen
        assertTrue(present("cc-pocket", substring = true), "the workdir context stays pinned at the top")
        val start = onAllNodes(hasText(str(Res.string.cfg_start), substring = true)).onFirst()
            .getUnclippedBoundsInRoot()
        assertTrue(start.bottom.value <= H + 0.5f, "the final decision must stay on screen at 200% type")
        assertTrue(start.right.value <= W + 0.5f, "…and inside the 402pt viewport")
        assertTrue(present(str(Res.string.cfg_mode_default)), "the ladder is still legible, just scrollable")
    }
}
