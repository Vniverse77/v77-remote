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
