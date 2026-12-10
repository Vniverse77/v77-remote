package dev.ccpocket.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import dev.ccpocket.app.assertPresent
import dev.ccpocket.app.present
import dev.ccpocket.app.theme.PocketTheme
import dev.ccpocket.app.theme.Tok
import dev.ccpocket.protocol.CLAUDE_QUOTA_KIND_SESSION
import dev.ccpocket.protocol.CLAUDE_QUOTA_KIND_WEEKLY_ALL
import dev.ccpocket.protocol.ClaudeQuota
import dev.ccpocket.protocol.ClaudeQuotaLimit
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class UsageSheetTest {
    private val now = 1_900_000_000_000L
    private val h = 3_600_000L
    private fun quota(sessionPct: Int, sessionLeftH: Long) = ClaudeQuota(
        limits = listOf(
            ClaudeQuotaLimit(kind = CLAUDE_QUOTA_KIND_SESSION, group = "session", percent = sessionPct, resetsAt = now + sessionLeftH * h),
            ClaudeQuotaLimit(kind = CLAUDE_QUOTA_KIND_WEEKLY_ALL, group = "weekly", percent = 31, resetsAt = now + 60 * h),
            ClaudeQuotaLimit(kind = "weekly_scoped", group = "weekly", percent = 12, resetsAt = now + 60 * h, modelDisplayName = "Opus"),
        ),
        fetchedAt = now,
    )

    @Test fun tokensFormat() {
        assertEquals("179.6k", usageTokens(179_600)); assertEquals("400k", usageTokens(400_000)); assertEquals("1M", usageTokens(1_000_000))
    }

    @Test fun paceOnlyWhenProjectionRunsOutBeforeReset() {
        // 80% used with 4h of 5h left -> burning 80% per 1h -> runs out in 15 min, before reset
        val hot = usageSheetData(quota(80, 4), 1, 2, now)
        assertNotNull(usagePace(hot))
        // 10% used with 1h left (4h elapsed) -> projected 12.5% at reset: fine
        assertNull(usagePace(usageSheetData(quota(10, 1), 1, 2, now).copy(weekly = emptyList())))
        // nothing used / no data
        assertNull(usagePace(usageSheetData(null, 1, 2, now)))
        assertNull(usagePace(usageSheetData(quota(0, 4), 1, 2, now).copy(weekly = emptyList())))
    }

    @Test fun noPlanDataHidesPlanSections() = runComposeUiTest {
        setContent { PocketTheme(dark = true) { UsageSheetContent(usageSheetData(null, 179_600, 400_000, now), {}, {}) } }
        waitForIdle()
        assertPresent("44% used"); assertPresent("179.6k of 400k tokens")
        assertFalse(present("Plan usage")); assertFalse(present("Weekly limits")); assertFalse(present("Current session"))
        assertFalse(present("Heads up", substring = true))
    }

    @Test fun planDataShowsSections() = runComposeUiTest {
        setContent { PocketTheme(dark = true) { UsageSheetContent(usageSheetData(quota(80, 4), 179_600, 400_000, now), {}, {}) } }
        waitForIdle()
        assertPresent("Plan usage".uppercase()); assertPresent("Current session"); assertPresent("80% used")
        assertPresent("Weekly limits".uppercase()); assertPresent("All models"); assertPresent("Opus")
        assertPresent("Heads up", substring = true)
    }

    /** Opt-in (V77_043_SHOTS=/abs/dir): renders the sheet in the real dark theme at 390dp phone and 1280px desktop. */
    @Test fun renderScreenshots() {
        val out = System.getenv("V77_043_SHOTS") ?: return
        val dir = File(out).apply { mkdirs() }
        val variants = listOf("plan" to usageSheetData(quota(34, 2), 179_600, 400_000, now), "pace" to usageSheetData(quota(80, 4), 179_600, 400_000, now), "context-only" to usageSheetData(null, 179_600, 400_000, now))
        for ((tag, data) in variants) for ((name, w, hh, wide) in listOf(Dev("phone-390", 390, 780, false), Dev("desktop-1280", 1280, 800, true))) {
            val scale = 2f
            val scene = ImageComposeScene((w * scale).toInt(), (hh * scale).toInt(), Density(scale)) {
                PocketTheme(dark = true) {
                    WideLayoutScope(Modifier.fillMaxSize(), policy = WideLayoutPolicy(if (wide) LayoutDeviceClass.LARGE_SCREEN else LayoutDeviceClass.PHONE)) {
                        Box(Modifier.fillMaxSize().background(Tok.base)) { UsageSheet(data, {}, {}, onDetails = {}) }
                    }
                }
            }
            try {
                Snapshot.sendApplyNotifications(); scene.render(0L); Snapshot.sendApplyNotifications()
                val img = scene.render(16_000_000L)
                File(dir, "usage-$tag-$name.png").writeBytes(img.encodeToData(EncodedImageFormat.PNG)!!.bytes)
            } finally { scene.close() }
        }
    }
    private data class Dev(val name: String, val w: Int, val h: Int, val wide: Boolean)
}
