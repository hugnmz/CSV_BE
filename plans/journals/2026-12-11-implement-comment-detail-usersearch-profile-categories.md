---
title: "Implement: 3-Level Lazy Comments, Listing Detail, User Search, Profile & 2-Level Categories"
date: 2026-12-11
plan: "plans/261211-0811-complete-comment-detail-usersearch-profile-categories/plan.md"
tags: [implementation, backend, frontend, comments, listing-detail, user-search, profile, categories]
---

# Implement: 3-Level Lazy Comments, Listing Detail, User Search, Profile & 2-Level Categories

## Summary

Completed all 6 phases of [plan.md](../261211-0811-complete-comment-detail-usersearch-profile-categories/plan.md):

- **Database (`V17`–`V19`):** Added `comments.depth`, `comments.reply_to_comment_id`, `comments.reply_to_author_id`, `media_uploads.avatar_user_id`, `unaccent` + `pg_trgm` extensions with `immutable_unaccent(text)`, concurrent indexes (`V18` + `.sql.conf`), and simplified 2-level categories (`V19`) with safe `market_posts` remapping.
- **Backend:** Extracted `CommentService`/`CommentServiceImpl` (3-level lazy-load per level, `replyToAuthor`, edit/delete with deleted-parent placeholder), fixed `ListingServiceImpl` (`HIDDEN` owner view, seller listing `status` filter, batch `commentCount` on Home feed), added PostgreSQL `unaccent+pg_trgm` user search (`GET /api/v1/users/search`, authenticated, no email), added `GET /api/v1/schools`, enriched `MyProfileResponse` stats + `schoolId`, and added `MediaAvatarBindingService` + `UploadSessionReaper.isBound()` protection.
- **Frontend:** Aligned `PageResponse<T>` (`items`/`totalItems`/`hasNext`), built 3-level lazy `CommentSection`/`CommentNode`, refined `ListingCard` (shows accurate `commentCount` + quick input displaying only the user's own newly submitted comments), upgraded `ListingDetailPage` (`EditListingModal`, mark-as-sold, `MediaLightbox`, seller's other listings), added debounced user search + school filter in `CommunitySidebar`, and upgraded `ProfilePage` (status tabs & owner stats) + `EditProfilePage` (avatar upload via `MediaUploadManager` + school selector).

## Verification

- `cd backend && ./mvnw test -B`: **15/15 tests passed** (including `CommentServiceImplTest` and `MediaAvatarBindingAndReaperTest`).
- `cd frontend && npm run lint && npm run build`: **0 errors** (oxlint + `tsc -b && vite build` passed).
- CI Flyway Expand-and-Contract guard verified clean for `V17`–`V19`.
