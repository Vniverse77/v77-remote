# Third-party logos

Used to identify the integrated product; trademarks belong to their owners. Marks are not redrawn or altered
(path data converted 1:1 to Android vector XML in `mobile/composeApp/src/commonMain/composeResources/drawable/agent_logo_*.xml`;
tinted at runtime by `AgentLogo`).

| Logo | Source | License | Brand color |
|---|---|---|---|
| Claude | https://github.com/simple-icons/simple-icons/blob/develop/icons/claude.svg | CC0-1.0 (Simple Icons) | #D97757 |
| OpenAI (Codex) | https://github.com/simple-icons/simple-icons/blob/13.0.0/icons/openai.svg (removed from later releases, pinned tag) | CC0-1.0 (Simple Icons) | #000000 (shown light on dark theme) |
| Antigravity | https://unpkg.com/@lobehub/icons-static-svg/icons/antigravity.svg (monochrome mark; Lobe Icons) | MIT (Lobe Icons packaging; mark is Google's trademark) | #3186FF (blue of the official multi-color mark) |
| Grok (xAI) | https://unpkg.com/@lobehub/icons-static-svg/icons/grok.svg (Lobe Icons) | MIT (Lobe Icons packaging; mark is xAI's trademark) | #000000 (shown light on dark theme) |
| GitHub | https://github.com/simple-icons/simple-icons/blob/develop/icons/github.svg | CC0-1.0 (Simple Icons) | #181717 (shown light on dark theme) |
| Generic fallback | own simple terminal-prompt glyph | n/a | neutral |

Notes:
- Antigravity: Simple Icons has no entry, and Google publishes no downloadable asset we found. The official mark is a
  gradient with blur filters that cannot be expressed as a plain vector, so we use the identical silhouette in its single
  blue. Replace with Google's official asset if one is published.
- Grok and Antigravity come via Lobe Icons rather than the vendors' press pages (Simple Icons lacks them).
