---
title: "Frontend UI/UX Production Redesign & Copy Sanitization"
description: "Redesign Chợ Sinh Viên frontend to production standards using Warm Orange + Slate design tokens, minimal shadcn/ui Radix primitives, symmetric responsive layouts (375px–1440px+), and zero system-leaking user-facing copy."
status: pending
priority: P1
effort: 3d
tags: [frontend, ui-ux, responsive, shadcn, tailwind, security, copy]
blockedBy: []
blocks: []
created: 2026-12-16
---

# Frontend UI/UX Production Redesign & Copy Sanitization

## Overview

End-to-end UI/UX overhaul of `frontend/` to eliminate alignment/layout drift, missing mobile features, verbose UI text, and security-sensitive system jargon while preserving all backend API contracts, Direct-to-S3 media upload flows, and WebRTC/IndexedDB chat engines:

- **Design System & Primitives (Phase 1):** Semantic Warm Orange + Slate tokens in `frontend/src/index.css` (4/8px rhythm, 3-tier radius scale, contrast ≥ 4.5:1, `prefers-reduced-motion`) plus minimal accessible Radix/shadcn primitives (`Dialog`, `Sheet`, `DropdownMenu`, `Tabs`, `Button`, `Input`).
- **Responsive App Shell (Phase 2):** Unified `max-w-7xl` container, Title Case navigation, mobile expandable search bar, mobile Category/Account `Sheet` drawer, tablet/mobile Community search access, and removal of the `Sprint 5` `alert()` stub.
- **Feed & Listing Detail (Phase 3):** Symmetric CSS Grid on `HomePage`, standardized `ListingCard` hierarchy (author → content → media → actions), natural `PostComposer`, and balanced 2-column `ListingDetailPage`.
- **Forms, Upload, Profile & Login (Phase 4):** Radix `Dialog` modals, `Tabs` on `ProfilePage`, clean Google-only `LoginPage` (removing fake password form & floating emojis), and neutral non-leaking upload/auth microcopy.
- **Chat/Call UI & Verification (Phase 5):** Responsive `ChatWindow` & Radix `Sheet` `ConversationDrawer`, removal of all P2P/WebRTC/Relay/IndexedDB status leaks, grep audit, and `npm run lint && npm run build`.

## Goals

| # | Goal | Priority |
|---|---|---|
| 1 | Establish consistent Warm Orange + Slate design tokens, typography scale, and minimal Radix/shadcn primitives | P1 |
| 2 | Fix alignment drift and deliver full feature parity across 375px, 768px, 1024px, and 1440px viewports | P1 |
| 3 | Eliminate verbose UI text and sanitize 100% of user-facing copy so zero internal steps or architecture leak | P1 |

## Phases

| # | Phase | Status |
|---|---|---|
| 1 | [Phase 1: Design Tokens, Typography & shadcn/ui Radix Primitives](./phase-01-start.md) | Pending |
| 2 | [Phase 2: Responsive App Shell, Header, Mobile Search/Drawer & Sidebars](./phase-02-responsive-app-shell.md) | Pending |
| 3 | [Phase 3: Home Feed Grid, ListingCard, PostComposer & Listing Detail](./phase-03-feed-and-listing-detail.md) | Pending |
| 4 | [Phase 4: Forms, Upload Copy Sanitization, Profile & Login Redesign](./phase-04-forms-upload-profile-login.md) | Pending |
| 5 | [Phase 5: Chat/Call UI, Zero System-Leak Copy & Responsive Verification](./phase-05-chat-call-ui-and-verification.md) | Pending |

## Success Criteria

- [ ] Design tokens in `frontend/src/index.css` govern colors, spacing, radius, focus rings, and `prefers-reduced-motion`; minimal Radix primitives power modals, sheets, dropdowns, and tabs.
- [ ] `375px`, `768px`, `1024px`, and `1440px` layouts align cleanly with zero horizontal overflow; mobile users can search listings, filter categories, search students, post, chat, and log out; mobile inputs ≥ `16px` and touch targets ≥ `44px`.
- [ ] Grep audit confirms zero leaked internal/system terms (`máy chủ`, `backend`, `kiểm dịch`, `tối ưu hóa`, `xác nhận tệp`, `P2P`, `WebRTC`, `Relay`, `IndexedDB`, `Sprint`, `alert(`) in user-facing UI strings.
- [ ] No emojis used as structural icons; no fake forms or dead footer links.
- [ ] `cd frontend && npm run lint && npm run build` passes with zero errors.

<!-- slug: frontend-ui-ux-production-redesign -->
