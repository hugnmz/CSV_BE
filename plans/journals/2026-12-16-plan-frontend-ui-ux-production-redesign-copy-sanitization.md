---
title: "Plan Frontend UI/UX Production Redesign & Copy Sanitization"
date: 2026-12-16
summary: "Created 5-phase frontend redesign plan using Warm Orange + Slate tokens, minimal Radix/shadcn primitives, responsive mobile/tablet parity, and zero system-leak copy."
---

# Plan Frontend UI/UX Production Redesign & Copy Sanitization

## What happened
Audited `frontend/src` across layout, feed, listing detail, forms, upload, profile, login, and chat/call surfaces. Identified alignment drift (asymmetric 3-column flex layout, mixed container widths/radii, excessive ALL-CAPS), missing mobile/tablet controls (search bar, category filter, community directory), and system-leaking user-facing copy (upload quarantine/confirm stages, WebRTC/P2P/Relay/IndexedDB status text, `Sprint 5` alert stub, fake login form).

## Decision
Scaffolded and validated a 5-phase plan at `plans/261216-1520-frontend-ui-ux-production-redesign/plan.md`:
1. Design tokens (Warm Orange + Slate) + minimal Radix/shadcn primitives (`Dialog`, `Sheet`, `DropdownMenu`, `Tabs`, `Button`, `Input`).
2. Unified responsive App Shell (`Header` with mobile search & avatar menu, reusable `CategoryTree` & `CommunityDirectory`, clean `Footer`).
3. Symmetric CSS Grid on `HomePage`, standardized `ListingCard` hierarchy, `PostComposer`, and `ListingDetailPage`.
4. Radix `Dialog` modals, `ProfilePage` tabs, clean Google-only `LoginPage`, and neutral upload/auth copy.
5. Responsive Chat/Call UI with 100% network/P2P copy sanitization + grep/lint/build verification gates.

## Next steps
Wait for user approval to execute via `/ak-cook plans/261216-1520-frontend-ui-ux-production-redesign/plan.md`.

> Historical work record — not durable authority. Prefer docs/specs/ADRs for current decisions.
