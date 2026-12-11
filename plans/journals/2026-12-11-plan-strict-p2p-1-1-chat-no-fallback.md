---
title: Plan strict P2P 1-1 chat no fallback
date: 2026-12-11
summary: "Scoped 4-phase plan to remove HTTP outbox fallback, outboundQueues, and FALLBACK peer state so 1-1 chat and file sends strictly require a CONNECTED WebRTC DataChannel while /ws stays signaling-only."
---

# Plan strict P2P 1-1 chat no fallback

Scoped 4-phase plan to remove HTTP outbox fallback, outboundQueues, and FALLBACK peer state so 1-1 chat and file sends strictly require a CONNECTED WebRTC DataChannel while /ws stays signaling-only.

> Historical work record — not durable authority. Prefer docs/specs/ADRs for current decisions.
