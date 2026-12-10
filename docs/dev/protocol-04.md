# Protocol 0.4: agent launch contract

Code: `protocol/src/commonMain/kotlin/dev/ccpocket/protocol/AgentLaunch.kt`. Tests: `AgentLaunchWireCompatTest`.

## Capability
`DaemonInfo.agentLaunchVersion: Int` (0 = absent/old daemon). The daemon sets it to `AGENT_LAUNCH_VERSION` (1).
The app shows the new-session / catalog / history UI only when it is >= 1, and never sends these frames otherwise
(an old daemon silently drops unknown frame types, so a request would just time out).
All fields are trailing and defaulted; agent ids are plain strings (`claude`, `codex`, `agy`, `grok`, ...).

## Frames
| Frame (`t`) | Dir | Reply |
|---|---|---|
| `AgentCatalogGet` (`pocket/agents.catalogGet`) | app->daemon | `AgentCatalog` (`pocket/agents.catalog`) |
| `ProjectHistoryGet(limit=50)` (`pocket/projects.historyGet`) | app->daemon | `ProjectHistory` (`pocket/projects.history`) |
| `SessionStart` (`pocket/session.start`) | app->daemon | `SessionStartResult` (`pocket/session.startResult`) |
| `SessionSetModel` (`pocket/session.setModel`) | app->daemon | `SessionSetModelResult` (`pocket/session.setModelResult`) |

## Fields and daemon behaviour
**AgentCatalog.agents: AgentInfo**: one row per KNOWN agent, installed or not (so the app can show install hints).
`installed` = CLI found on PATH. `version` = CLI version string or null. `loggedIn` null = cannot be checked.
`account` = human label ("Claude Pro subscription", "Google account"), never a token or secret. `models` = ids the
picker offers, `defaultModel` one of them or null. `installHint` set only when not installed. Must be a cheap local
check: reply within 3 s (cache the result; run slow probes in background and report null/unknown meanwhile).

**ProjectHistory.projects: ProjectEntry**: merged from `~/.claude/projects`, `~/.codex/sessions` and agy
conversations, grouped by directory, newest first (`lastUsedEpochMs`), at most `limit` rows (clamp to 1..200).
`name` = last path segment. `agents` = ids having history there. `threadCount` null = unknown. Paths that no longer
exist may be dropped. Empty list is a valid answer. Reply within 5 s.

**SessionStart**: `requestId` is client-generated and echoed verbatim. `agent` must be an installed agent id,
`dir` an existing directory (daemon-validated; never trust it as a shell fragment). `name` optional display/tmux
name. `model` null = agent default. `resume` = conversation id to resume (agent-specific), null = new.
`keepAlive` true (default) = host in a long-lived tmux session like claude-rc/agy-rc; false = ordinary one-off.
Always answer exactly one `SessionStartResult`: `ok=true` with `sessionRef` = the `TmuxSession.id`
(`<socket>:<session>`) the same session has in `TmuxSessions`, so the app opens it from the existing list (refresh
with `ListTmuxSessions`); `ok=false` with a short `error` ("agent not installed", "not logged in", "dir not found",
"model not supported", "launch failed"). Timeout: answer within 20 s, else `ok=false, error="timeout"`.
Owner credential only; a restricted credential gets no reply.

**SessionSetModel**: `sessionRef` as above. `model` required. `agent` null = same agent; non-null switches agent
(Phase 3; a daemon without it answers `ok=false, error="agent switch unsupported"`). Always answers one
`SessionSetModelResult`; there is no request id, so the app allows one in flight per session. Errors: "no such
session", "busy", "model not supported". Answer within 10 s.

## Phase 3A: git flow per session (contract version 2)
`AGENT_LAUNCH_VERSION` is now 2; `AGENT_LAUNCH_MIN_VERSION` = 1 gates the old catalog/history/start UI, and
`GIT_FLOW_MIN_VERSION` = 2 gates everything below (the app hides it and never sends it to a v1 daemon, which would
ignore the unknown key and start in the main checkout).

**SessionStart.newWorktree** (default false). The daemon runs `git worktree add -b v77/<session>
<repo>/../.v77-worktrees/<repo>-<session>` from the repo containing `dir` (session = the agent name; names pass
`RcAgents.validName`, branch passes the git ref rules, the target stays under home and `safeDir`). The session then
runs in the new folder. `SessionStartResult.dir` / `.branch` report it. Any later failure or timeout removes the
worktree and branch again (same rollback as the agent unit). Errors: "not a git repository", "dir not under home",
"worktree would be outside home", "worktree folder already exists", "branch v77/x already exists", "worktree failed".

**GitFlowRequest** (`pocket/gitflow.request`, owner only, no reply to other credentials) -> **GitFlowResult**.
Addressed by `dir` (canonical, under home), not by convoId. Every reply carries the fresh state (branch, upstream,
ahead/behind, changed files, `worktree`), even when the step failed.
| `op` | Behaviour |
|---|---|
| `summary` | state only; `isRepo=false` (ok) for a plain folder |
| `commit` | `message` required. `paths` empty = `add -A` + commit; else `add -- paths` + `commit -- paths` (only those files). Paths: relative, no `..`, max 500 |
| `push` | current branch; first push sets upstream (`push --set-upstream origin <branch>`, the only remote used is `origin`, else the first). Never force |
| `pr` | needs `gh` installed ("gh is not installed on the computer") and `gh auth status` ok ("gh is not signed in ..."), branch pushed ("push the branch first"); `gh pr create --fill`, `prUrl` returned |
| `removeWorktree` | refuses the main checkout; refuses uncommitted changes unless `force` ("uncommitted changes, ..."); the branch is kept |
All processes are argv-only (no shell), no stdin, `GIT_TERMINAL_PROMPT=0`, `GIT_LITERAL_PATHSPECS=1`, bounded output,
30 s local / 120 s network timeout, 150 s overall, at most 2 in flight (`GitFlowService`).

## Phase 3D: Tailscale step in the first-run wizard
`DaemonInfo.supportsTailscaleWizard` (default false, absent on an older daemon). The app hides the step and does not
send `TailscaleStatusGet` unless the flag is true.

**TailscaleStatusGet** (`pocket/tailscale.statusGet`, owner only, no reply otherwise) -> **TailscaleStatus**
(`pocket/tailscale.status`). The daemon runs `tailscale status --json` with a 2.5 s timeout, no shell, no `sudo`,
and never `tailscale up` or an installer. `state` is `missing` (not on PATH), `logged_out` (installed, not a
running tailnet) or `ready`. `os` is `linux` | `mac` | `windows` so the app can show the install command. `tailnet`
and `ip` are set only when `ready`. Login URLs and account names are not on the frame. The app shows the command
or a desktop QR to https://tailscale.com/download and never runs it.
