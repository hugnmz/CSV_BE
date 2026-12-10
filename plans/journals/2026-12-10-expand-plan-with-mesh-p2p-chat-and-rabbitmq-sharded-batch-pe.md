---
title: Expand Plan with Mesh P2P Chat and RabbitMQ Sharded Batch Persistence
date: 2026-12-10
summary: "Updated plan 261210-0830-p2p-1on1-video-call-and-chat to 7 phases: removed legacy Redis Stream/DB polling outbox/read receipts, made chat realtime pure WebRTC Mesh P2P (outbound queue + LRU 8 links), and added IndexedDB -> 4-Shard RabbitMQ Quorum Queues -> Micro-Batch JDBC PostgreSQL persistence unified with 1-1 Video Call."
---

# Expand Plan with Mesh P2P Chat and RabbitMQ Sharded Batch Persistence

Updated plan 261210-0830-p2p-1on1-video-call-and-chat to 7 phases: removed legacy Redis Stream/DB polling outbox/read receipts, made chat realtime pure WebRTC Mesh P2P (outbound queue + LRU 8 links), and added IndexedDB -> 4-Shard RabbitMQ Quorum Queues -> Micro-Batch JDBC PostgreSQL persistence unified with 1-1 Video Call.

> Historical work record — not durable authority. Prefer docs/specs/ADRs for current decisions.
