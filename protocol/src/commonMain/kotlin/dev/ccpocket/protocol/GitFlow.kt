package dev.ccpocket.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// ── per-session git flow (V77 Remote 0.4 phase 3A) ───────────────────────────────────────────────────
//
// "Review the diff, commit, push, open a PR" for a session's directory, from the phone or desktop, plus the
// "new worktree" option on SessionStart. Contract: docs/dev/protocol-04.md (section "Git flow").
// Gated by DaemonInfo.agentLaunchVersion >= [GIT_FLOW_MIN_VERSION]. Owner credential only. Every client
// string is data: the daemon builds each argv itself (ProcessBuilder, no shell), paths go after `--`.
// Unlike the pocket/git.* family this is addressed by directory (`dir`), not by a chat convoId, so it also
// serves tmux-hosted sessions that have no daemon conversation.

/** Daemon contract version that first answers [GitFlowRequest] and honours [SessionStart.newWorktree]. */
const val GIT_FLOW_MIN_VERSION: Int = 2

const val GIT_FLOW_SUMMARY = "summary"
const val GIT_FLOW_COMMIT = "commit"
const val GIT_FLOW_PUSH = "push"
const val GIT_FLOW_PR = "pr"
const val GIT_FLOW_REMOVE_WORKTREE = "removeWorktree"

/** Closed verb set; an unknown op is answered with an error by name, never defaulted. */
val GIT_FLOW_OPS: Set<String> = setOf(GIT_FLOW_SUMMARY, GIT_FLOW_COMMIT, GIT_FLOW_PUSH, GIT_FLOW_PR, GIT_FLOW_REMOVE_WORKTREE)

/**
 * phone -> daemon: one git-flow step in [dir]. [message] is for `commit` (required, non-blank). [paths] is for
 * `commit`: empty = every change (`add -A`), otherwise ONLY these repo-relative files. [force] is for
 * `removeWorktree`: without it a worktree with uncommitted changes is refused. Reply: one [GitFlowResult].
 */
@Serializable
@SerialName("pocket/gitflow.request")
data class GitFlowRequest(
    val requestId: String,
    val dir: String,
    val op: String = GIT_FLOW_SUMMARY,
    val message: String? = null,
    val paths: List<String> = emptyList(),
    val force: Boolean = false,
) : ToDaemon

/** One changed file. [code] is the porcelain letter (`M`, `A`, `D`, `R`, `?`, `U`). */
@Serializable
data class GitFlowFile(val path: String, val code: String = "M", val staged: Boolean = false)

/**
 * daemon -> phone: reply to [GitFlowRequest]. Always carries the fresh state (branch, upstream, ahead/behind,
 * changed files) when [isRepo], even after a failed action, so the UI can redraw without a second round trip.
 * [prUrl] is set after a successful `pr`. [error] is a short English message; the app maps known ones.
 */
@Serializable
@SerialName("pocket/gitflow.result")
data class GitFlowResult(
    val requestId: String,
    val op: String = GIT_FLOW_SUMMARY,
    val ok: Boolean,
    val error: String? = null,
    val isRepo: Boolean = true,
    val branch: String? = null,
    val upstream: String? = null,
    val ahead: Int = 0,
    val behind: Int = 0,
    /** True when [GitFlowRequest.dir] is a linked worktree (so "remove worktree" applies). */
    val worktree: Boolean = false,
    val files: List<GitFlowFile> = emptyList(),
    val prUrl: String? = null,
    val output: String? = null,
) : ToPhone
