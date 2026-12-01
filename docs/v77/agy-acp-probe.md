# agy ACP probe (Google Antigravity CLI)

Probed 2026-11-29 with `scripts/probe-agy-acp.py`. The installed binary reports `agy` 1.5.18 on the CLI, but
`initialize` returns `agentInfo.version` "1.5.19" (the ACP server string). The probe only does `initialize`,
`session/new`, the no-op setters and `session/close`. It never sends `session/prompt`, so it uses no quota.
Everything below is observed, not assumed. A prompt turn (tool_call shapes, request_permission, stopReason)
is NOT probed and needs a human-driven test.

## Launch
`agy acp [flags]`, stdio JSON-RPC, newline-delimited (`--stdio` is the default).
Relevant flags:
- `--process-per-session`: isolated worker process per session (internal `--worker` exists).
- `--dangerously-skip-permissions`: auto-approve all tool permissions. The backend must NOT pass it.
- `--agent <name>`, `--add-dir` (repeatable), `--disable-telemetry`, `--log-file`, `--login` (interactive Google login, then exit).
- There is NO `--model` or `--effort` on `agy acp`. Those flags exist only on the interactive/print `agy` command
  (`--effort low|medium|high|xhigh|max`, `--model`, `--mode accept-edits|auto|plan`).
- stderr stayed empty. Startup to `initialize` answer was quick, with no auth prompt.

## initialize
Request: `{"protocolVersion":1,"clientCapabilities":{"fs":{"readTextFile":false,"writeTextFile":false}}}`
(same as daemon `AcpClient`). Result:
```json
{"protocolVersion":1,
 "agentCapabilities":{"loadSession":true,"load_session":true,
   "promptCapabilities":{"image":true,"audio":false,"embeddedContext":true},
   "sessionCapabilities":{"resume":{},"close":{},"load":{},"list":{},"additionalDirectories":{}},
   "session_capabilities":{"...duplicate snake_case copy..."},
   "auth":{"logout":{}},
   "_meta":{"antigravity":{"tier":true,"systemPrompt":{"append":true}}}},
 "agentInfo":{"name":"Antigravity ACP Server","version":"1.5.19"},
 "authMethods":[{"id":"oauth-personal","name":"Log in with Google"},
   {"id":"oauth-business","name":"Log in with Gemini Enterprise"},
   {"id":"gemini-api-key","name":"Gemini API key"},
   {"id":"agent-platform","name":"Gemini Enterprise Agent Platform"}]}
```
- protocolVersion 1. Images YES (so `imagePrompts` capability true), audio NO, embeddedContext YES.
- loadSession true; sessionCapabilities has resume, close, load, list, additionalDirectories.
- Capabilities are duplicated in camelCase and snake_case; the parser must tolerate both and ignore unknown keys.
- authMethods are listed but session/new worked without an authenticate call (already logged in).
  An unauthenticated machine was not tested.

## session/new
Request `{"cwd":"<empty dir>","mcpServers":[]}`. Result keys: `sessionId`, `models`, `modes`, `configOptions`, `_meta`.
- `sessionId`: plain UUID v4 (e.g. `ae33492d-...`).
- `models` (legacy ACP unstable shape): `{"availableModels":[{"modelId","name"}...],"currentModelId":"gemini-4-neon-high"}`.
  27 entries. Each modelId is model plus effort baked in, e.g. `gemini-4-neon-{low,medium,high,xhigh}`,
  `gemini-4-carbon-{low,medium,high}`, `gemini-4-argon-{low,medium,high}`, `gemini-4-hydrogen-{low,medium,high,xhigh}`,
  `gemini-pro-orchestrator-{neon,argon}` and `gemini-pro-orchestrator` (no effort suffix), `gemini-3.8-flash-{low,medium,high}`,
  `claude-opus-5-5-{low,medium,high}`, `claude-sonnet-5-5-{low,medium,high}`, `gpt-oss-120b-medium`.
- `modes`: `currentModeId:"default"`, ids `default`, `accept-edits`, `auto`, `plan` (each has name and description).
- `configOptions` (all `type:"select"`, options are flat `{value,name[,description]}`):
  - `model` (category model), currentValue `gemini-4-neon`. Values: gemini-4-neon, gemini-4-carbon, gemini-4-argon,
    gemini-4-hydrogen, gemini-pro-orchestrator-neon, gemini-pro-orchestrator, gemini-pro-orchestrator-argon,
    gemini-3.8-flash, claude-opus-5-5, claude-sonnet-5-5, gpt-oss-120b-medium. Family only, no effort suffix.
  - `thought_level` (category thought_level, name "Thinking Level"), currentValue `high`. Values: low, medium, high, xhigh
    (xhigh is labelled "Extra"). There is NO `max` here, although the CLI `--effort` accepts `max`.
  - `mode` (category mode), currentValue `default`, values as `modes`.
- `_meta.antigravity.tier` holds the account tier object (name, id, upgrade URL). It is account-specific, do not log or persist it.

Subtlety: the same model+effort state has two views. `models.currentModelId` = `gemini-4-neon-high` (combined),
while `configOptions` = model `gemini-4-neon` + thought_level `high`. The combined id is NOT a valid `model` option value,
and the effort suffix is not always present (`gemini-pro-orchestrator*`, `gpt-oss-120b-medium`).
For those, thought_level probably does not apply; this is untested.

## Switching in-session
All of these were called with the CURRENT value, so they prove the method exists but not that a change takes effect:
- `session/set_config_option {sessionId, configId:"model"|"mode", value}` returns `{"configOptions":[...full list...]}`
  (the same read-back shape as dsh). `thought_level` was not exercised but is advertised the same way.
- `session/set_model {sessionId, modelId:"gemini-4-neon-high"}` returns `{}`.
- `session/set_mode {sessionId, modeId:"default"}` returns `{}`.
- `session/close {sessionId}` returns `{}`.
So model, effort and mode are hot-switchable via ACP, and no relaunch is needed (answers MAP open question 3).
Recommended path: `set_config_option` for `model`, `thought_level`, `mode`, then verify via the returned `configOptions`
(as `DshConfigOptions` does). Effort levels offered in the UI should come from the advertised options, not a fixed 5-list.

## Notifications
Right after `session/new` (before any prompt) one notification arrives:
`{"method":"session/update","params":{"sessionId":...,"update":{"sessionUpdate":"available_commands_update","availableCommands":[{"name":"goal","description":"..."}, ...]}}}`
13 commands: goal, compact, schedule, browser, plan, grill-me, teamwork, learn, boost, agy-customizations,
antigravity-guide, run-workflow, swarm. Some of these (`goal`, `schedule`, `swarm`, `teamwork`, `boost`, `run-workflow`)
can make the agent run autonomously, so the mobile UI should not offer them as one-tap buttons. Policy: human-driven only.
No other notifications were seen in about 6 seconds. Server-to-client requests were refused by the probe; none arrived.

## `agy models`
Prints `Fetching available models...` first (stdout, a non-TSV line to skip), then one line per model:
`<modelId>\t<display name>`, e.g. `gemini-4-neon-high\tGemini 4 Neon (High)`.
The ids are identical to `session/new` `models.availableModels` (27 lines). It needs network and a login.
The `session/new` list is a free alternative that avoids a separate process.

## Recommendation for AgyBackend
Closest template: **DshBackend** (and `DshConfigOptions`). Both are standard ACP v1 with `configOptions` selects that
have a `set_config_option` read-back, so reuse the `AcpClient`/`AcpConfigChain` path.
Differences from dsh and kimi:
- Take effort from the `thought_level` option, model from the `model` option (family), and mode from `mode`.
  Do not use `reasoning_effort`. Fall back to the legacy `models` list if `configOptions` is missing.
- No FIFO queue. Unlike kimi, never queue a second prompt: it returns `turn_busy`, and there is no redelivery or retry.
  Disable `AcpPromptFifo` and respawn replay for AGY.
- Launch `agy acp` (optionally `--disable-telemetry`), never with `--dangerously-skip-permissions`.
  `AgyModelService` can parse `agy models` TSV (skip the "Fetching" line), but session/new data is enough.
- Capabilities: images true, so `imagePrompts` = true.
- Resume: `session/resume`, `session/load` and `session/list` are all advertised, but their behavior (history replay or
  not) is untested here. Verify before relying on them. Disk layout is under `~/.gemini/antigravity-cli/` and was not read.
- Open: permission request shape and stopReason values on a prompt turn.
