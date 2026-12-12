---
title: Refactor repository layer for DIP and Spring Data JPA
date: 2026-12-12
summary: "Extracted raw SQL and JdbcTemplate out of ChatBatchPersistenceServiceImpl into MessageBatchRepository/ConversationBatchRepository Spring Data JPA fragments, added JPQL findExistingClientMessageIds, and removed unused UserRepository/UserMapper from AuthController. All 15 backend tests pass."
---

# Refactor repository layer for DIP and Spring Data JPA

Extracted raw SQL and JdbcTemplate out of ChatBatchPersistenceServiceImpl into MessageBatchRepository/ConversationBatchRepository Spring Data JPA fragments, added JPQL findExistingClientMessageIds, and removed unused UserRepository/UserMapper from AuthController. All 15 backend tests pass.

> Historical work record — not durable authority. Prefer docs/specs/ADRs for current decisions.
