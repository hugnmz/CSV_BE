---
title: Implement simplified upload limits and 15 media per listing
date: 2026-12-12
summary: "Removed per-user upload quotas (dailyBytes, perMinute, activeUploads, chat dailyBytes/dailyFiles, FE 2-concurrent chat upload cap), raised listing media limit from 5 to 15 across BE and FE. All 15 backend tests, Maven compile, frontend oxlint, and Vite build pass."
---

# Implement simplified upload limits and 15 media per listing

Removed per-user upload quotas (dailyBytes, perMinute, activeUploads, chat dailyBytes/dailyFiles, FE 2-concurrent chat upload cap), raised listing media limit from 5 to 15 across BE and FE. All 15 backend tests, Maven compile, frontend oxlint, and Vite build pass.

> Historical work record — not durable authority. Prefer docs/specs/ADRs for current decisions.
