# RC agents: always-on agents for the phone app

The daemon shows the agents that already run inside tmux. Most people do not run their agents in tmux, a
reboot kills the session, and `claude --continue` can reopen the wrong conversation. `v77-remote setup`
fixes all three. (Linux only for now; on macOS the commands print "Linux only for now".)

## What an RC agent is

One agent (`claude`, `codex`, `agy` or `grok`) per **systemd user unit** `v77-rc-<name>.service`:

- it starts a tmux session on its **own socket** (`tmux -L <socket> attach -t <name>` to look at it). The
  daemon lists every tmux socket of your user, so the session appears in the app without more setup.
  Agents named `claude` / `agy` use the sockets `claude` / `agy` (the app labels them "Claude RC" /
  "Antigravity RC"); any other name uses `v77-<name>`;
- it **pins one conversation** and resumes exactly that one after every restart or reboot;
- `Restart=always` brings it back after a crash; three quick failures in a row drop the pinned conversation
  and start a new one (the old id is kept in `<name>.old`);
- files live in `~/.config/v77-remote/agents/<name>.{json,sh,log}` and `~/.config/systemd/user/`.

## Commands

```
v77-remote setup [--agents claude,agy] [--dir PATH] [--yes] [--dry-run]
v77-remote agent list
v77-remote agent add <claude|codex|agy|grok> [--dir PATH] [--name NAME] [--no-systemd] [--dry-run]
v77-remote agent remove <name>
v77-remote agent status          # running/stopped, and a warning when a dialog waits on the screen
```

`setup` checks Tailscale, lists installed agents (missing ones are greyed out with an install hint), asks
the working folder per agent (default: your home), creates and starts the units, makes sure the daemon
service runs, explains linger and finally shows the pairing code. `--dry-run` prints every unit and command
and changes nothing. `agent status` without an argument is this host view; `agent status <run-id>` is the
older remote-task status.

## Start at boot without logging in

User units only start at boot if linger is on. `setup` checks `loginctl show-user $USER -p Linger` and, if it
is off, prints this for you to run (it is never run for you):

```
loginctl enable-linger $USER
```

## How each agent resumes (what is pinned)

| Agent | First start | Every later start | Status |
|---|---|---|---|
| claude | `claude --session-id <uuid> --remote-control <name>` | `claude --resume <uuid> --remote-control <name>` | same method as the author's claude-rc |
| codex | `codex` (id is learned afterwards from `~/.codex/sessions`, matched by working folder) | `codex resume <id>`; if no id was learned: `codex resume --last` (scoped to the folder) | id flags checked with `--help` |
| agy | `agy` (id learned afterwards from the newest `~/.gemini/antigravity-cli/conversations/*.db`) | `agy --conversation <id>`; fallback `agy --continue` (newest conversation, not folder-scoped) | id flags checked with `--help` |
| grok | `grok --session-id <uuid>` | `grok --resume <uuid>` | flags checked with `--help` only, not run; the daemon does not yet recognise grok panes as an agent, so the app shows it as a plain tmux session |

The id is stored in `<name>.json` (`sessionId`). For codex and agy it is learned about 20 seconds after the
first start, so open only one new conversation there in the meantime. Starting a second conversation by hand
in the same folder does not change the pinned one.

## Docker

In the default attach mode the container reads the host's tmux sockets, so run `v77-remote setup` on the
**host** first; see [docker.md](docker.md).

## Troubleshooting

- `v77-remote agent status` shows a dialog warning: answer it from the app or `tmux -L <socket> attach -t <name>`.
- Logs: `~/.config/v77-remote/agents/<name>.log` and `journalctl --user -u v77-rc-<name>`.
- Remove everything for one agent: `v77-remote agent remove <name>` (the agent's own history stays).
