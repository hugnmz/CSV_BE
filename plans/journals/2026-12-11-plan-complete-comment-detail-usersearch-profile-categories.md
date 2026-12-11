---
title: "Plan: Complete Comment, Listing Detail, User Search, Profile & 2-Level Categories"
date: 2026-12-11
plan: "plans/261211-0811-complete-comment-detail-usersearch-profile-categories/plan.md"
tags: [plan, comments, listing-detail, user-search, profile, categories, media]
---

# Plan: Complete Comment, Listing Detail, User Search, Profile & 2-Level Categories

## Summary

Created a 6-phase implementation plan under [plan.md](../261211-0811-complete-comment-detail-usersearch-profile-categories/plan.md) covering 5 modules and key bug fixes discovered during codebase scouting:

1. **Phase 1 — DB Migrations, 2-Level Categories & Contract Fixes:** Expand-only migrations `V17`–`V19` (`reply_to_comment_id`, `reply_to_author_id`, `media_uploads.avatar_user_id`, `immutable_unaccent` + `pg_trgm` GIN index `CONCURRENTLY`, safe category remap to 2 levels), plus fixing `PageResponse.items` mismatch in FE and inverted `hasNext` in BE.
2. **Phase 2 — Backend Comments, Listing Detail & User Search:** 2-level nested comments with explicit `replyToAuthor` and edit/delete, owner access to `HIDDEN` listings, seller listing status filter, and PostgreSQL `unaccent`+`pg_trgm` user search (`GET /api/v1/users/search`, authenticated, no email).
3. **Phase 3 — Backend Profile & Avatar Media Binding:** `MyProfileResponse` stats + `schoolId`, `MediaAvatarBindingService` reusing `purpose = LISTING` media pipeline, and `UploadSessionReaper.isBound()` protection so avatars are not purged.
4. **Phase 4 — Frontend Comments & Listing Detail:** 2-level threaded `CommentSection`, `EditListingModal` (Optimistic Locking `version`), mark-as-sold, `MediaLightbox`, and seller's other listings.
5. **Phase 5 — Frontend User Search & Profile:** User search integrated in `CommunitySidebar`, `ProfilePage` status tabs & owner stats, and `EditProfilePage` avatar upload + school selector.
6. **Phase 6 — Verification & CI Readiness:** Unit tests, Flyway dry-run, Expand-and-Contract CI check, and E2E verification.
