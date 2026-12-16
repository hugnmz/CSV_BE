---
phase: 3
title: "Phase 3: Home Feed Grid, ListingCard, PostComposer & Listing Detail"
status: todo
priority: P1
effort: 6h
dependencies: [1, 2]
---

# Phase 3: Home Feed Grid, ListingCard, PostComposer & Listing Detail

## Overview

Fix layout alignment on the main feed and listing detail pages: replace the off-center flex layout on `HomePage` with a symmetric CSS Grid, add mobile/tablet drawers for Categories and Community, standardize `ListingCard` and `PostComposer` visual rhythm, and polish `ListingDetailPage` and `CommentSection`.

## Files to Create / Modify

- Modify: `frontend/src/pages/HomePage.tsx`
- Modify: `frontend/src/components/feed/PostComposer.tsx`
- Modify: `frontend/src/components/feed/ListingCard.tsx`
- Modify: `frontend/src/components/feed/ListingFeed.tsx`
- Modify: `frontend/src/pages/ListingDetailPage.tsx`
- Modify: `frontend/src/components/listing/CommentSection.tsx`
- Modify: `frontend/src/components/listing/CommentNode.tsx`

## Requirements

- [x] `HomePage.tsx`: symmetric CSS Grid (`grid-cols-1 lg:grid-cols-[240px_minmax(0,1fr)] xl:grid-cols-[240px_minmax(0,1fr)_280px] gap-6`) inside `max-w-7xl mx-auto px-4 sm:px-6 lg:px-8`.
- [x] Mobile/tablet filter bar on `HomePage.tsx`: on `< lg`, show a compact horizontal bar with `Danh mục` button (opens Radix `Sheet` with `CategoryTree`), active category chip with quick clear `×`, and on `< xl`, a `Cộng đồng` button (opens Radix `Sheet` with `CommunityDirectory`).
- [x] `PostComposer.tsx`: natural prompt `"Bạn muốn đăng bán hoặc tìm gì hôm nay?"`, crisp `rounded-xl` card aligned with `ListingCard` width and padding, semantic `<button>` trigger (instead of clickable `<div>`).
- [x] `ListingCard.tsx`: consistent top-down hierarchy — Author header → Title + Price + Course/Category badges → Concise 2-line description → Media/File preview (`aspect-[16/10]` with clean object-cover) → Action & Quick Comment bar. "Cần mua" posts use the same left-aligned card structure with a clear amber `Cần mua` badge.
- [x] `ListingDetailPage.tsx`: align container to `max-w-7xl mx-auto px-4 sm:px-6 lg:px-8`, balanced `lg:grid-cols-[minmax(0,1fr)_360px] gap-6` desktop grid, clean gallery controls (≥ `44px` tap targets), concise metadata pills, and clean action buttons.
- [x] `CommentSection.tsx` & `CommentNode.tsx`: tighten nesting indentation on mobile so deep replies never crush text into narrow columns, standardize button sizes and error copy.

## Implementation Steps

1. Update `HomePage.tsx` to use the symmetric CSS Grid, remove duplicate `CreateListingModal` if already mounted or keep state cleanly scoped, and wire Radix `Sheet` drawers for Categories (`< lg`) and Community (`< xl`) plus active filter chips.
2. Refactor `PostComposer.tsx` into an accessible button-based card matching `ListingCard` geometry and natural Vietnamese copy.
3. Refactor `ListingCard.tsx` and `ListingFeed.tsx` for consistent card hierarchy, aspect-ratio media framing, clean skeleton loaders, and aligned comment input (`text-base sm:text-sm`).
4. Polish `ListingDetailPage.tsx`, `CommentSection.tsx`, and `CommentNode.tsx` for aligned grids, responsive spacing, and crisp typography.

## Todo

- [x] Convert `HomePage.tsx` to symmetric CSS Grid + mobile Category/Community `Sheet` drawers
- [x] Refactor `PostComposer.tsx` with accessible button & natural copy
- [x] Standardize `ListingCard.tsx` hierarchy & `ListingFeed.tsx` spacing/skeletons
- [x] Polish `ListingDetailPage.tsx`, `CommentSection.tsx`, and `CommentNode.tsx` responsive layout

## Verification

- `cd frontend && npm run lint && npm run build`
- Verify no horizontal overflow and clean alignment across `375px`, `768px`, `1024px`, `1440px`.

## Success Criteria

- Feed is visually centered and balanced at every breakpoint; mobile/tablet users have full access to categories and community search; cards and detail pages follow one cohesive visual hierarchy.
