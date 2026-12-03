package dev.ccpocket.daemon.disk

import dev.ccpocket.protocol.AgentKind
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDate
import java.time.ZoneId
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Exercises the aggregation against a temp projects tree via the injectable roots (never the real ~/.claude|~/.codex). */
class UsageServiceTest {

    /**
     * [UsageService.aggregate] with EVERY disk seam defaulted to empty.
     *
     * The seams' production defaults read the developer's real stores , so calling `aggregate` directly makes a test's numbers depend on whoever runs it —
     * exactly how the local ZCode store started inflating the request counts here (issue #258). Tests
     * opt IN to a backend by passing its fixture; everything else stays silent.
     */
    private fun hermetic(
        days: Int,
        projectsRoot: Path,
        codexFiles: List<Path> = emptyList(),
        agent: AgentKind? = null,
    ) = UsageService.aggregate(days, projectsRoot, codexFiles, agent)

    private fun withProjects(block: (Path) -> Unit) {
        val root = Files.createTempDirectory("ccp-usage-projects")
        try {
            block(root)
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun today_buckets_by_hour_and_filters_zero_models() {
        withProjects { root ->
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            fun at(hour: Int, min: Int) = today.atTime(hour, min).atZone(zone).toInstant().toString()

            val proj = root.resolve("-Users-x-proj").also { it.createDirectories() }
            proj.resolve("s1.jsonl").writeText(
                listOf(
                    // real model, two turns in hour 3 → 150 + 150
                    """{"type":"assistant","timestamp":"${at(3, 10)}","requestId":"r1","message":{"id":"m1","model":"claude-opus-4-8","usage":{"input_tokens":100,"output_tokens":50}}}""",
                    """{"type":"assistant","timestamp":"${at(3, 40)}","requestId":"r2","message":{"id":"m2","model":"claude-opus-4-8","usage":{"input_tokens":100,"output_tokens":50}}}""",
                    // real model, one turn in hour 14 → 200
                    """{"type":"assistant","timestamp":"${at(14, 5)}","requestId":"r3","message":{"id":"m3","model":"claude-opus-4-8","usage":{"input_tokens":200,"output_tokens":0}}}""",
                    // a <synthetic> zero-token turn — must NOT surface as a by-model row
                    """{"type":"assistant","timestamp":"${at(9, 0)}","requestId":"r4","message":{"id":"m4","model":"<synthetic>","usage":{"input_tokens":0,"output_tokens":0}}}""",
                ).joinToString("\n") + "\n",
            )

            val u = hermetic(1, projectsRoot = root, codexFiles = emptyList())

            val hours = assertNotNull(u.hours, "Today range must carry 24 hourly buckets")
            assertEquals(24, hours.size)
            assertEquals(300L, hours[3].tokens)
            assertEquals(200L, hours[14].tokens)
            assertEquals(0L, hours[0].tokens)
            assertEquals("03:00", hours[3].label)
            assertEquals(500L, u.tokensToday)
            // the zero-token <synthetic> entry is filtered at the source, so exactly one model remains
            val m = u.models.single()
            assertEquals("claude-opus-4-8", m.model)
            assertEquals(500L, m.tokens)
            assertEquals(AgentKind.CLAUDE, m.agent)
        }
    }

    @Test
    fun week_range_has_no_hours_and_dates_every_day_bucket() {
        withProjects { root ->
            val today = LocalDate.now(ZoneId.systemDefault())
            val u = hermetic(7, projectsRoot = root, codexFiles = emptyList())
            assertNull(u.hours, "only the Today range fills hours")
            assertEquals(7, u.days.size)
            assertTrue(u.days.all { it.date != null }, "every day bucket carries an ISO date")
            assertEquals(today.toString(), u.days.last().date)
        }
    }

    /** One assistant turn of [tokens] input tokens at noon, [daysAgo] local days back. */
    private fun turn(daysAgo: Long, tokens: Long, id: String): String {
        val ts = LocalDate.now(ZoneId.systemDefault()).minusDays(daysAgo).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant()
        return """{"type":"assistant","timestamp":"$ts","requestId":"r-$id","message":{"id":"m-$id","model":"claude-opus-4-8","usage":{"input_tokens":$tokens,"output_tokens":0}}}"""
    }

    @Test
    fun today_range_prev_window_is_yesterday_only() {
        withProjects { root ->
            val proj = root.resolve("-Users-x-proj").also { it.createDirectories() }
            proj.resolve("s1.jsonl").writeText(
                listOf(
                    turn(0, 300, "a"),  // today → the window
                    turn(1, 500, "b"),  // yesterday → the prev window
                    turn(2, 700, "c"),  // the day before → outside both, ignored
                ).joinToString("\n") + "\n",
            )
            val u = hermetic(1, projectsRoot = root, codexFiles = emptyList())
            assertEquals(300L, u.tokensToday)
            assertEquals(500L, u.prevWindowTokens, "span 1 compares against yesterday only")
            // prev-window turns must NOT leak into the trend or the by-model bars
            assertEquals(300L, u.days.sumOf { it.tokens })
            assertEquals(300L, u.models.single().tokens)
        }
    }

    @Test
    fun week_range_prev_window_sums_the_7_days_before() {
        withProjects { root ->
            val proj = root.resolve("-Users-x-proj").also { it.createDirectories() }
            proj.resolve("s1.jsonl").writeText(
                listOf(
                    turn(0, 100, "a"),   // in the 7d window
                    turn(6, 200, "b"),   // oldest day of the 7d window
                    turn(7, 400, "c"),   // newest day of the prev window
                    turn(13, 800, "d"),  // oldest day of the prev window
                    turn(14, 1600, "e"), // outside both windows, ignored
                ).joinToString("\n") + "\n",
            )
            val u = hermetic(7, projectsRoot = root, codexFiles = emptyList())
            assertEquals(300L, u.days.sumOf { it.tokens })
            assertEquals(1200L, u.prevWindowTokens, "prev window = the 7 days right before the visible 7")
            assertEquals(300L, u.models.single().tokens, "prev-window turns never feed the model bars")
        }
    }

    /** One assistant turn [daysAgo] days back carrying [input] input, [cacheRead] cache-read tokens and a
     *  top-level [costUsd] — enough to exercise the requests/cache-hit/cost sub-metrics (issue #174). */
    private fun richTurn(daysAgo: Long, input: Long, cacheRead: Long, costUsd: Double, id: String): String {
        val ts = LocalDate.now(ZoneId.systemDefault()).minusDays(daysAgo).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant()
        return """{"type":"assistant","timestamp":"$ts","requestId":"r-$id","costUSD":$costUsd,""" +
            """"message":{"id":"m-$id","model":"claude-opus-4-8","usage":{"input_tokens":$input,"output_tokens":0,"cache_read_input_tokens":$cacheRead}}}"""
    }

    @Test
    fun window_sub_metrics_span_the_whole_window_not_just_today() {
        withProjects { root ->
            val proj = root.resolve("-Users-x-proj").also { it.createDirectories() }
            proj.resolve("s1.jsonl").writeText(
                listOf(
                    richTurn(0, 100, 100, 0.10, "a"),  // today
                    richTurn(3, 300, 100, 0.30, "b"),  // mid-window
                    richTurn(6, 200, 200, 0.20, "c"),  // oldest in-window day
                    richTurn(8, 999, 999, 9.90, "d"),  // prev window — must NOT feed either window/today set
                ).joinToString("\n") + "\n",
            )
            val u = hermetic(7, projectsRoot = root, codexFiles = emptyList())
            // the today sub-metrics stay today-only (unchanged behaviour)
            assertEquals(1L, u.requestsToday)
            assertEquals(50, u.cacheHitPct, "today cache-hit = 100 / (100 + 100)")
            assertEquals(0.10, u.costUsdToday!!, 1e-9)
            // the window sub-metrics accumulate across ALL three in-window days, never the prev-window turn
            assertEquals(3L, u.requestsWindow, "requests span the whole 7d window, not just today")
            assertEquals(40, u.cacheHitPctWindow, "window cache-hit = 400 / (600 + 400)")
            assertEquals(0.60, u.costUsdWindow!!, 1e-9, "window cost sums every in-window transcript costUSD")
        }
    }

    @Test
    fun span_1_window_sub_metrics_mirror_the_today_values() {
        withProjects { root ->
            val proj = root.resolve("-Users-x-proj").also { it.createDirectories() }
            proj.resolve("s1.jsonl").writeText(
                listOf(
                    richTurn(0, 100, 100, 0.10, "a"),  // today
                    richTurn(1, 999, 999, 9.90, "b"),  // yesterday → prev window for span 1, excluded
                ).joinToString("\n") + "\n",
            )
            val u = hermetic(1, projectsRoot = root, codexFiles = emptyList())
            // for the Today range the window IS today, so the window fields are filled and equal the today ones
            assertEquals(1L, u.requestsWindow)
            assertEquals(u.requestsToday, u.requestsWindow)
            assertEquals(u.cacheHitPct, u.cacheHitPctWindow)
            assertEquals(u.costUsdToday, u.costUsdWindow)
        }
    }

    /**
     * issue #323: the window cache-hit percentage now ships the two accumulators it was computed from.
     * The whole value of that is MACHINE-CHECKABLE traceability, so this pins the ratio against the
     * printed percentage — if the three could ever disagree, the "here is where the number came from"
     * line would itself be something the user has to take on faith, which is the bug.
     */
    @Test
    fun window_cache_hit_ships_the_numerator_and_denominator_behind_it() {
        withProjects { root ->
            val proj = root.resolve("-Users-x-proj").also { it.createDirectories() }
            proj.resolve("s1.jsonl").writeText(
                listOf(
                    richTurn(0, 100, 100, 0.10, "a"),  // today
                    richTurn(3, 300, 100, 0.30, "b"),  // mid-window
                    richTurn(6, 200, 200, 0.20, "c"),  // oldest in-window day
                    richTurn(8, 999, 999, 9.90, "d"),  // prev window — must feed neither accumulator
                ).joinToString("\n") + "\n",
            )
            val u = hermetic(7, projectsRoot = root)
            // the accumulators themselves: cache-read 400, and its base input(600) + cache-read(400)
            assertEquals(400L, u.cacheReadTokensWindow, "numerator = the window's cache-read tokens")
            assertEquals(1000L, u.cacheBaseTokensWindow, "denominator = input + cache-read over the same window")
            // …and they reproduce the percentage the card prints, under the page's own formula
            assertEquals(40, u.cacheHitPctWindow)
            assertEquals(
                u.cacheHitPctWindow,
                ((u.cacheReadTokensWindow!! * 100) / u.cacheBaseTokensWindow!!).toInt(),
                "the shipped ratio must reproduce the shipped percentage exactly",
            )
            // the denominator EXCLUDES cache-creation on purpose (writing the cache was never a hit
            // opportunity) — it is input + cache-read and nothing else
            assertEquals(600L + u.cacheReadTokensWindow!!, u.cacheBaseTokensWindow)
        }
    }

    /** No sample at all → both null, never a tidy-looking 0. Same "unknown vs measured zero" distinction
     *  cacheHitPctWindow has always drawn: 0/0 rendered as "0 / 0 tokens" would read as a real measurement
     *  of a cache that never got asked anything. */
    @Test
    fun window_cache_raw_tokens_are_null_without_a_sample() {
        withProjects { root ->
            val u = hermetic(7, projectsRoot = root)
            assertNull(u.cacheHitPctWindow, "an empty window is unknown, not 0%")
            assertNull(u.cacheReadTokensWindow)
            assertNull(u.cacheBaseTokensWindow)
        }
    }

    @Test
    fun window_cost_is_null_when_no_transcript_records_a_cost() {
        withProjects { root ->
            val proj = root.resolve("-Users-x-proj").also { it.createDirectories() }
            // a subscription-shaped transcript: usage tokens but NO top-level costUSD on any turn
            proj.resolve("s1.jsonl").writeText(
                listOf(turn(0, 200, "a"), turn(2, 400, "b")).joinToString("\n") + "\n",
            )
            val u = hermetic(7, projectsRoot = root, codexFiles = emptyList())
            assertNull(u.costUsdToday, "no costUSD recorded → today cost stays null")
            assertNull(u.costUsdWindow, "no costUSD recorded → window cost stays null too")
            assertEquals(2L, u.requestsWindow, "requests still count even when cost is unknown")
        }
    }

    // ── issue #323: sub-agent transcripts live two levels deeper and were never scanned ─────────

    /** A sidechain assistant turn as the CLI writes it into `<sessionId>/subagents/agent-*.jsonl`:
     *  same shape as a top-level turn plus the sidechain markers, and no `costUSD`. */
    private fun subagentTurn(daysAgo: Long, tokens: Long, id: String): String {
        val ts = LocalDate.now(ZoneId.systemDefault()).minusDays(daysAgo).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant()
        return """{"parentUuid":"p-$id","isSidechain":true,"agentId":"a1","type":"assistant","timestamp":"$ts",""" +
            """"requestId":"r-$id","message":{"id":"m-$id","model":"claude-opus-5","type":"message","role":"assistant",""" +
            """"usage":{"input_tokens":$tokens,"output_tokens":0}}}"""
    }

    /**
     * The whole bug: `~/.claude/projects/<dirKey>/<sessionId>/subagents/agent-*.jsonl` is two levels below
     * the top-level transcript, and the old two-level enumeration stopped one level short — so on a
     * Task-heavy machine a quarter of the tokens never reached this aggregation, which is why the total
     * never reconciled with the recursive glob ccusage walks.
     */
    @Test
    fun subagent_transcripts_two_levels_deep_are_counted_too() {
        withProjects { root ->
            val proj = root.resolve("-Users-x-proj").also { it.createDirectories() }
            proj.resolve("s1.jsonl").writeText(turn(0, 300, "top") + "\n")
            val subagents = proj.resolve("s1").resolve("subagents").also { it.createDirectories() }
            subagents.resolve("agent-aaa111.jsonl").writeText(subagentTurn(0, 500, "sub1") + "\n")
            subagents.resolve("agent-bbb222.jsonl").writeText(subagentTurn(0, 200, "sub2") + "\n")

            val u = hermetic(1, projectsRoot = root)
            assertEquals(1000L, u.tokensToday, "the session's own 300 plus both sub-agents' 500 + 200")
            assertEquals(3L, u.requestsToday, "each sub-agent turn is a request too")
            assertEquals(1000L, u.days.last().tokens)
            // the sub-agents ran on a different model, so they surface as their own by-model bar
            assertEquals(700L, u.models.single { it.model == "claude-opus-5" }.tokens)
            assertEquals(AgentKind.CLAUDE, u.models.single { it.model == "claude-opus-5" }.agent)
        }
    }

    /**
     * Double-count guard. Nothing stops a CLI version from writing the same sidechain turn into BOTH the
     * session transcript and the sub-agent file — adding a second enumeration depth would then inflate the
     * total instead of fixing it. The existing `message.id:requestId` dedup has to absorb that, and the
     * PARENT copy has to be the one kept, since it is the copy that may carry `costUSD`.
     */
    @Test
    fun a_turn_present_in_both_the_session_and_its_subagent_file_counts_once() {
        withProjects { root ->
            val proj = root.resolve("-Users-x-proj").also { it.createDirectories() }
            // the parent carries the cost stamp; the sub-agent copy of the very same turn does not
            proj.resolve("s1.jsonl").writeText(richTurn(0, 400, 0, 0.25, "shared") + "\n")
            val subagents = proj.resolve("s1").resolve("subagents").also { it.createDirectories() }
            subagents.resolve("agent-aaa111.jsonl").writeText(
                listOf(
                    subagentTurn(0, 400, "shared"), // same message id + requestId as the parent's turn
                    subagentTurn(0, 100, "own"),    // genuinely new, must still land
                ).joinToString("\n") + "\n",
            )

            val u = hermetic(1, projectsRoot = root)
            assertEquals(500L, u.tokensToday, "the duplicated turn counts once (400), plus the sub-agent's own 100")
            assertEquals(2L, u.requestsToday)
            assertEquals(0.25, u.costUsdToday!!, 1e-9, "first-wins dedup keeps the parent copy, so its costUSD survives")
        }
    }

    /** The added depth must be inert where it doesn't apply: no `subagents/` dir, an empty one, a session
     *  dir holding something else entirely, and non-jsonl noise inside `subagents/` all read as before. */
    @Test
    fun missing_empty_and_non_jsonl_subagent_dirs_change_nothing() {
        withProjects { root ->
            val proj = root.resolve("-Users-x-proj").also { it.createDirectories() }
            proj.resolve("s1.jsonl").writeText(turn(0, 300, "top") + "\n")
            // s1 has no subagents dir at all; s2 has an empty one
            proj.resolve("s2").resolve("subagents").createDirectories()
            // s3's subagents dir holds only non-jsonl noise, and s3 itself holds a stray unrelated dir
            val s3sub = proj.resolve("s3").resolve("subagents").also { it.createDirectories() }
            s3sub.resolve("agent-aaa111.jsonl.tmp").writeText(subagentTurn(0, 999, "tmp") + "\n")
            s3sub.resolve("notes.txt").writeText(subagentTurn(0, 999, "txt") + "\n")
            s3sub.resolve("nested").createDirectories()
            proj.resolve("s3").resolve("checkpoints").createDirectories()
            // a .jsonl one level too shallow (directly under the session dir) is NOT a transcript location
            proj.resolve("s3").resolve("stray.jsonl").writeText(subagentTurn(0, 999, "stray") + "\n")

            val u = hermetic(1, projectsRoot = root)
            assertEquals(300L, u.tokensToday, "only the session's own transcript counts — none of the noise does")
            assertEquals(1L, u.requestsToday)
            assertEquals(1, u.models.size)
        }
    }

    // The by-agent view (issue #258): a filtered aggregate reports ONLY that backend.
    @Test
    fun agent_filter_scopes_the_whole_aggregation_to_one_backend() {
        withProjects { root ->
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            val proj = root.resolve("-Users-x-proj").also { it.createDirectories() }
            proj.resolve("s1.jsonl").writeText(
                """{"type":"assistant","timestamp":"${today.atTime(7, 0).atZone(zone).toInstant()}","requestId":"r1","message":{"id":"m1","model":"claude-opus-4-8","usage":{"input_tokens":500,"output_tokens":0}}}""" + "\n",
            )
            assertEquals(500L, hermetic(1, projectsRoot = root, agent = null).tokensToday)
            assertEquals(500L, hermetic(1, projectsRoot = root, agent = AgentKind.CLAUDE).tokensToday)
            assertEquals(0L, hermetic(1, projectsRoot = root, agent = AgentKind.CODEX).tokensToday, "a backend with no records reads as empty, not as everything")
        }
    }
}
