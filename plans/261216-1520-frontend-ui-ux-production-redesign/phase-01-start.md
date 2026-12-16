---
phase: 1
title: "Phase 1: Design Tokens, Typography & shadcn/ui Radix Primitives"
status: todo
priority: P1
effort: 4h
dependencies: []
---

# Phase 1: Design Tokens, Typography & shadcn/ui Radix Primitives

## Overview

Establish the visual foundation for the redesign: install minimal Radix UI + class-merging dependencies, define semantic Warm Orange + Slate design tokens in `frontend/src/index.css`, and build reusable accessible UI primitives under `frontend/src/components/ui/`.

## Files to Create / Modify

- Modify: `frontend/package.json` (add `@radix-ui/react-dialog`, `@radix-ui/react-dropdown-menu`, `@radix-ui/react-tabs`, `clsx`, `tailwind-merge`)
- Create: `frontend/src/lib/utils.ts` (`cn` class-name helper)
- Modify: `frontend/src/index.css` (semantic color tokens, radius/spacing rhythm, focus-visible defaults, `prefers-reduced-motion`)
- Create: `frontend/src/components/ui/button.tsx`
- Create: `frontend/src/components/ui/dialog.tsx`
- Create: `frontend/src/components/ui/sheet.tsx`
- Create: `frontend/src/components/ui/dropdown-menu.tsx`
- Create: `frontend/src/components/ui/tabs.tsx`
- Create: `frontend/src/components/ui/input.tsx`
- Modify: `frontend/src/components/ui/index.tsx` (align `Avatar`, `StatusBadge`, `VerifiedBadge`, `ReputationScore`, `Skeleton`, `EmptyState`, `Price` to new tokens and re-export primitives)

## Requirements

- [x] Install only essential UI primitives (`@radix-ui/react-dialog`, `@radix-ui/react-dropdown-menu`, `@radix-ui/react-tabs`, `clsx`, `tailwind-merge`) with zero extraneous bloat.
- [x] Define Warm Orange + Slate semantic CSS tokens in `frontend/src/index.css` with WCAG AA text contrast (≥ 4.5:1) and `@media (prefers-reduced-motion: reduce)` handling.
- [x] Enforce 3-tier border radius (`rounded-lg` controls, `rounded-xl` cards, `rounded-2xl` modals/sheets) and readable typography floor (`text-xs` = 12px minimum for labels, `text-sm` = 14px body, `text-base sm:text-sm` for mobile inputs to prevent iOS Safari zoom).
- [x] All interactive primitives (`Button`, `Dialog`, `Sheet`, `DropdownMenu`, `Tabs`) support keyboard navigation, visible focus rings, `cursor-pointer`, and ≥ `44px` touch target height on mobile (`min-h-11 sm:min-h-9`).
- [x] Replace unicode star/check characters in `ui/index.tsx` (`VerifiedBadge`, `ReputationScore`) with crisp Lucide vector icons (`CheckCircle2`, `Star`) with `aria-hidden="true"`.

## Implementation Steps

1. Run `npm install @radix-ui/react-dialog @radix-ui/react-dropdown-menu @radix-ui/react-tabs clsx tailwind-merge` inside `frontend/`.
2. Create `frontend/src/lib/utils.ts` exporting `cn(...inputs: ClassValue[])`.
3. Update `frontend/src/index.css`: define `@theme` and `:root` semantic variables (`--surface`, `--surface-subtle`, `--border`, `--text-primary`, `--text-secondary`, `--brand`, `--brand-hover`, `--brand-soft`, `--success`, `--danger`), clean scrollbar, base focus-visible styling, and `prefers-reduced-motion` rules; remove unused floating/blob keyframes.
4. Implement `button.tsx`, `input.tsx`, `dialog.tsx`, `sheet.tsx`, `dropdown-menu.tsx`, and `tabs.tsx` in `frontend/src/components/ui/` following shadcn/ui + Tailwind v4 conventions.
5. Refactor `frontend/src/components/ui/index.tsx` to use the new tokens, Lucide icons, and Title Case badges (removing excessive `uppercase tracking-wider`), and re-export all new primitives.

## Todo

- [x] Install minimal Radix UI & class-merge dependencies in `frontend/`
- [x] Create `frontend/src/lib/utils.ts` (`cn` utility)
- [x] Define Warm Orange + Slate semantic tokens & reduced-motion rules in `frontend/src/index.css`
- [x] Create `button.tsx`, `input.tsx`, `dialog.tsx`, `sheet.tsx`, `dropdown-menu.tsx`, `tabs.tsx`
- [x] Refactor and re-export shared primitives in `frontend/src/components/ui/index.tsx`

## Verification

- `cd frontend && npm run lint && npm run build`

## Success Criteria

- Clean build and lint pass with semantic tokens in `index.css` and tested Radix UI primitives ready for Phase 2–5 consumers.
