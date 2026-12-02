# Antigravity (`agy`) backend

V77 Remote can drive Google Antigravity CLI (`agy`) as an agent, next to Claude, Codex and the others. The daemon
starts `agy acp` (Agent Client Protocol v1, JSON-RPC over stdio) per session, in the working directory you pick.

## The human-only rule (Google policy)

Google allows Antigravity to run only on prompts a person typed. So the agy backend **never sends a prompt a human
did not type**, once, at the moment they send it:

| Path that exists for other agents | What agy does instead |
|---|---|
| Re-injecting unconsumed prompts into a restarted process | Disabled. The lost prompt is dropped and the chat says "NOT re-sent". |
| Queueing a message while a turn runs | Refused with `turn_busy` (Conversation) and dropped by the ACP client (never parked). |
| App resends the same prompt id after a stall or crash | Not re-run: the id is already known and the ledger is empty. |
| Scheduled / repeated / auto-continue prompts | `ScheduleCreate` for agy is refused. |
| Bridge, shared or remote-execution opens | `OpenSession` for agy with an origin is refused (`share_forbidden`). |
| Heal-and-resend after a session-lock death | Disabled for agy. |
| Retry / keep-alive / "continue" injections | None exist in the agy code. |

Implementation: `AgentPromptDelivery.HUMAN_ONLY` (Conversation `deliverLocked`, `launchStarted`, death path,
`healSessionLock`), `AcpClient.Config.allowQueueing = false`, `SchedulerService.validate`, `RequestRouter.OpenSession`.
Tests: `AgyHumanOnlyTest` (real Conversation + pump, with a contrast test showing a normal backend does re-inject),
`AgyBackendTest`, `AgySchedulerRefusalTest`.

`agy` is launched as `agy acp --disable-telemetry`. Never `--dangerously-skip-permissions` (every tool permission
goes to the phone) and never `--login` (log in yourself in a terminal).

## What works (MVP)

- Start a session in a folder, send a message, streamed text and thinking, tool cards, token/context bar.
- Permission requests appear as approval cards on the phone; Allow / Deny answers agy.
- Cancel (`session/cancel`).
- Model picker: the list printed by `agy models`, parsed at runtime and cached 5 minutes. Each id already contains
  its thinking level (`gemini-4-neon-high`), so the model picker is also the effort choice. It is applied with
  `session/set_model` before the first message and on a mid-session switch (no restart).
- Permission mode: Default, Accept edits, Plan (agy's own `default`, `accept-edits`, `plan`). No bypass rung.
- Detection: the daemon looks for `agy` (`--agy-bin`, `V77_AGY_BIN`, PATH, `~/.local/bin`). A missing binary or a
  failed login produces a message telling you to run `agy` once in a terminal. Login is never automated.

## What does not work yet

- No session list, history replay or resume of old agy sessions (listSessions is empty). A respawn after a crash
  tries `session/resume`; if agy refuses, the open fails with a clear message.
- No separate effort picker (see above). No usage/quota strip. No file-change preview.
- Images are accepted when agy's `initialize` advertises them (it does, probe 1.5.19).
- Tool-call and permission request shapes follow the ACP spec but were not captured against a real prompt turn;
  they need the human test below.

## Human test (the owner, on a machine where agy is logged in)

1. Run `agy` once in a terminal and finish the Google login. Check `agy models` prints a list.
2. Start the daemon with the agy build, pair the phone, open a new session, choose **Antigravity**, pick a model.
3. Type "list the files in this folder". Expect streamed text and a permission card for the shell tool; tap Allow.
4. While a reply is streaming, send a second message: expect a "one message at a time" refusal.
5. Kill the `agy acp` process during a turn: expect the "NOT re-sent" notice, and no new prompt appearing by itself.
6. Switch model in the chip, send a message, confirm the header shows the new model.
