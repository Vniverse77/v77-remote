package dev.ccpocket.app.ui

import dev.ccpocket.app.resources.*
import dev.ccpocket.app.resources.settings_cat_agent
import dev.ccpocket.app.resources.settings_cat_agent_sub
import dev.ccpocket.app.resources.settings_cat_connections
import dev.ccpocket.app.resources.settings_cat_connections_sub
import dev.ccpocket.app.resources.settings_cat_general
import dev.ccpocket.app.resources.settings_cat_general_sub
import dev.ccpocket.app.resources.settings_cat_security
import dev.ccpocket.app.resources.settings_cat_security_sub
import dev.ccpocket.app.resources.settings_cat_support
import dev.ccpocket.app.resources.settings_cat_support_sub
import org.jetbrains.compose.resources.StringResource

/**
 * The Settings information architecture, as pure data (Supporting Surfaces UI 2.0 · Master v1).
 *
 * Compose-free on purpose: regrouping a long scroll into five pages is exactly the kind of change that
 * silently DROPS a control, and a map a test can walk is the only cheap defence against that. [SettingsDest]
 * enumerates every control the single-scroll Settings could reach; [SettingsDest.category] says where it
 * lives now. A destination with no category is one the landing itself owns.
 */
enum class SettingsCategory { GENERAL, AGENT, CONNECTIONS, SECURITY, SUPPORT }

/**
 * Every control destination Settings owns.
 *
 * Not every entry is a page of its own — several are one row or one segmented control — but each names a
 * capability a user could reach before the regroup and must still reach after it.
 */
enum class SettingsDest {
    // ── landing utilities: destinations, not settings, so they stay one tap away ──
    USAGE,
    SCHEDULES,

    // ── general ──
    APPEARANCE,
    TEXT_SIZE,
    NOTIFICATIONS,
    VOICE_WHISPER,
    VOICE_AFTER_DICTATION, // voice input v2 — the phone apps only
    VOICE_MEMO,

    // ── agent & session defaults ──
    DEFAULT_MODE,
    DEFAULT_MODEL,
    DEFAULT_EFFORT,
    FAST_MODE,
    CONTEXT_WINDOW,
    PER_MODEL_WINDOWS,
    AGENT_FILTER,

    // ── connections & collaboration ──
    COMPUTERS,
    SHARED_FOLDERS,
    JOIN_FOLDER,

    // ── security & approvals ──
    APPROVAL_NO_AUTO_DENY,
    FULL_CONTROL_EXPIRY,
    APP_LOCK,

    // ── support & about ──
    HELP,
    MANUAL,
    TROUBLESHOOTING,
    VERSIONS,
    ABOUT,
    EXIT,
}

/** Which page holds this destination — null for the two the landing keeps for itself. */
val SettingsDest.category: SettingsCategory?
    get() = when (this) {
        SettingsDest.USAGE, SettingsDest.SCHEDULES -> null

        SettingsDest.APPEARANCE, SettingsDest.TEXT_SIZE, SettingsDest.NOTIFICATIONS, SettingsDest.VOICE_WHISPER,
        SettingsDest.VOICE_AFTER_DICTATION, SettingsDest.VOICE_MEMO ->
            SettingsCategory.GENERAL

        SettingsDest.DEFAULT_MODE, SettingsDest.DEFAULT_MODEL, SettingsDest.DEFAULT_EFFORT, SettingsDest.FAST_MODE,
        SettingsDest.CONTEXT_WINDOW, SettingsDest.PER_MODEL_WINDOWS, SettingsDest.AGENT_FILTER ->
            SettingsCategory.AGENT

        SettingsDest.COMPUTERS, SettingsDest.SHARED_FOLDERS, SettingsDest.JOIN_FOLDER ->
            SettingsCategory.CONNECTIONS

        SettingsDest.APPROVAL_NO_AUTO_DENY, SettingsDest.FULL_CONTROL_EXPIRY, SettingsDest.APP_LOCK ->
            SettingsCategory.SECURITY

        SettingsDest.HELP, SettingsDest.MANUAL, SettingsDest.TROUBLESHOOTING, SettingsDest.VERSIONS,
        SettingsDest.ABOUT, SettingsDest.EXIT ->
            SettingsCategory.SUPPORT
    }

/** What [category] holds, in declaration order — the order its page renders them in. */
fun destinationsOf(category: SettingsCategory): List<SettingsDest> =
    SettingsDest.entries.filter { it.category == category }

fun settingsCategoryTitleRes(category: SettingsCategory): StringResource = when (category) {
    SettingsCategory.GENERAL -> Res.string.settings_cat_general
    SettingsCategory.AGENT -> Res.string.settings_cat_agent
    SettingsCategory.CONNECTIONS -> Res.string.settings_cat_connections
    SettingsCategory.SECURITY -> Res.string.settings_cat_security
    SettingsCategory.SUPPORT -> Res.string.settings_cat_support
}

/** A stable descriptive subtitle. Deliberately NOT a live value: a landing summary that had to be recomputed
 *  from five sources would be the first thing to drift out of truth (design brief §6). */
fun settingsCategorySubRes(category: SettingsCategory): StringResource = when (category) {
    SettingsCategory.GENERAL -> Res.string.settings_cat_general_sub
    SettingsCategory.AGENT -> Res.string.settings_cat_agent_sub
    SettingsCategory.CONNECTIONS -> Res.string.settings_cat_connections_sub
    SettingsCategory.SECURITY -> Res.string.settings_cat_security_sub
    SettingsCategory.SUPPORT -> Res.string.settings_cat_support_sub
}

// ══ Settings 2.0 (0.4 phase 2C): grouped pages ═════════════════════════════════════════════════════
// Desktop/web shows these as a left nav; the phone as a list that drills down. The old five-category
// map above is kept as the "nothing was dropped" ledger: every [SettingsDest] still has one [SettingsPage].

enum class SettingsGroup { GENERAL, AGENTS, CODE, CONNECTIONS, APP }

enum class SettingsPage(
    val group: SettingsGroup,
    val title: StringResource,
    val desc: StringResource,
    /** True when only desktop/web has the feature (hidden on the phone). */
    val desktopOnly: Boolean = false,
) {
    NOTIFICATIONS(SettingsGroup.GENERAL, Res.string.set2_p_notifications, Res.string.set2_d_notifications),
    SIDEBAR(SettingsGroup.GENERAL, Res.string.set2_p_sidebar, Res.string.set2_d_sidebar, desktopOnly = true),
    CONFIRMATIONS(SettingsGroup.GENERAL, Res.string.set2_p_confirmations, Res.string.set2_d_confirmations),
    LANGUAGE(SettingsGroup.GENERAL, Res.string.set2_p_language, Res.string.set2_d_language),
    APPEARANCE(SettingsGroup.GENERAL, Res.string.set2_p_appearance, Res.string.set2_d_appearance),
    CHAT(SettingsGroup.GENERAL, Res.string.set2_p_chat, Res.string.set2_d_chat),
    KEYBINDINGS(SettingsGroup.GENERAL, Res.string.set2_p_keybindings, Res.string.set2_d_keybindings, desktopOnly = true),
    VOICE(SettingsGroup.GENERAL, Res.string.set2_p_voice, Res.string.set2_d_voice),

    PROVIDERS(SettingsGroup.AGENTS, Res.string.set2_p_providers, Res.string.set2_d_providers),
    SESSIONS(SettingsGroup.AGENTS, Res.string.set2_p_sessions, Res.string.set2_d_sessions),
    DEVICES(SettingsGroup.AGENTS, Res.string.set2_p_devices, Res.string.set2_d_devices),
    SCHEDULED(SettingsGroup.AGENTS, Res.string.set2_p_scheduled, Res.string.set2_d_scheduled),

    PROJECTS(SettingsGroup.CODE, Res.string.set2_p_projects, Res.string.set2_d_projects),

    COMPUTERS(SettingsGroup.CONNECTIONS, Res.string.set2_p_computers, Res.string.set2_d_computers),
    SHARING(SettingsGroup.CONNECTIONS, Res.string.set2_p_sharing, Res.string.set2_d_sharing),

    USAGE(SettingsGroup.APP, Res.string.set2_p_usage, Res.string.set2_d_usage),
    SUPPORT(SettingsGroup.APP, Res.string.set2_p_support, Res.string.set2_d_support),
}

fun settingsGroupTitleRes(g: SettingsGroup): StringResource = when (g) {
    SettingsGroup.GENERAL -> Res.string.settings_tab_general
    SettingsGroup.AGENTS -> Res.string.set2_group_agents
    SettingsGroup.CODE -> Res.string.set2_group_code
    SettingsGroup.CONNECTIONS -> Res.string.set2_group_connections
    SettingsGroup.APP -> Res.string.set2_group_app
}

/** Pages visible on this form factor, grouped in order. */
fun settingsPagesOf(group: SettingsGroup, wide: Boolean): List<SettingsPage> =
    SettingsPage.entries.filter { it.group == group && (wide || !it.desktopOnly) && it.available() }

/** Notifications has nothing to configure where the platform has no background-notification engine (desktop, web). */
internal fun SettingsPage.available(): Boolean =
    this != SettingsPage.NOTIFICATIONS || dev.ccpocket.app.push.BackgroundNotify.platform != null

/** Where each pre-2.0 destination lives now. Walked by a test so a regroup can never drop a control. */
val SettingsDest.page: SettingsPage
    get() = when (this) {
        SettingsDest.USAGE -> SettingsPage.USAGE
        SettingsDest.SCHEDULES -> SettingsPage.SCHEDULED
        SettingsDest.APPEARANCE, SettingsDest.TEXT_SIZE -> SettingsPage.APPEARANCE
        SettingsDest.NOTIFICATIONS -> SettingsPage.NOTIFICATIONS
        SettingsDest.VOICE_WHISPER, SettingsDest.VOICE_AFTER_DICTATION, SettingsDest.VOICE_MEMO -> SettingsPage.VOICE
        SettingsDest.DEFAULT_MODE, SettingsDest.DEFAULT_MODEL, SettingsDest.DEFAULT_EFFORT, SettingsDest.FAST_MODE,
        SettingsDest.CONTEXT_WINDOW, SettingsDest.PER_MODEL_WINDOWS, SettingsDest.AGENT_FILTER -> SettingsPage.CHAT
        SettingsDest.COMPUTERS, SettingsDest.SHARED_FOLDERS, SettingsDest.JOIN_FOLDER -> SettingsPage.COMPUTERS
        SettingsDest.APPROVAL_NO_AUTO_DENY, SettingsDest.FULL_CONTROL_EXPIRY, SettingsDest.APP_LOCK -> SettingsPage.CONFIRMATIONS
        SettingsDest.HELP, SettingsDest.MANUAL, SettingsDest.TROUBLESHOOTING, SettingsDest.VERSIONS,
        SettingsDest.ABOUT, SettingsDest.EXIT -> SettingsPage.SUPPORT
    }
