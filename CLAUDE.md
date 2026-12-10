# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project

"Chợ Sinh Viên" is a second-hand marketplace for students. It has two deployable units:

- `backend/`: Spring Boot 3.4 on Java 21 (Maven). Uses PostgreSQL with Flyway, Redis, MinIO, Elasticsearch, RabbitMQ, Google OAuth with JWT, and STOMP WebSocket.
- `frontend/`: React 19, TypeScript, and Vite 8. Uses Tailwind 4, React Query, Zustand, React Router 7, and STOMP/SockJS. Lint runs through oxlint.

The repository root is **not** a git repo; `backend/` has its own `.git`. Most code comments are in Vietnamese.

## Commands

### Frontend (run from `frontend/`)

```bash
npm run dev        # Vite on :3000, proxies /api and /ws to CHAT_TEST_BACKEND_URL (default http://localhost:8089)
npm run build      # tsc -b && vite build
npm run lint       # oxlint
```

### Backend

```bash
cd backend && ./mvnw spring-boot:run   # profile "dev" by default, port 8089
cd backend && ./mvnw compile           # compile check
```

`spring-dotenv` reads `backend/.env` from the working directory, so run the backend from `backend/`. Dev infrastructure (Postgres, Redis, MinIO, Elasticsearch) comes from `docker compose -f docker-compose.dev.yml up -d`.

CI (`.github/workflows/ci.yml` on push/PR to `main`) runs changed-path checks (`./mvnw compile -B` + Flyway Expand-and-Contract guard for backend, `npm run lint && npm run build` for frontend, shell/YAML lint for `deploy/`), plus Gitleaks secret scan. Deployment runs through `.github/workflows/deploy-prod.yml` (`v*.*.*` or manual dispatch with `production` approval).

## Architecture

### Backend layering

Packages under `com.chosinhvien.backend` are organized by domain: `auth`, `account`, `listing`, `messaging`, `media`, `moderation`, `admin`, `common`. Each domain follows `controller → service → repository (JPA) → PostgreSQL` and has its own `dto`, `mapper` (MapStruct), and `entity`. Controllers contain no SQL. Upload, scan, and storage I/O must not run while a DB transaction is held.

### Schema and Flyway

Hibernate is set to `ddl-auto: validate`, so every schema change needs a new `V{n}__*.sql` in `backend/src/main/resources/db/migration`. Never edit a migration that is already versioned. Migrations that create indexes concurrently need a sibling `.sql.conf` containing `executeInTransaction=false` (see V7 and V8). Follow Expand-and-Contract so migrations stay backward-compatible with the previous image during rollback (`DROP`/`RENAME`/`ALTER TYPE` are blocked in CI unless explicitly opted in with `-- allow-breaking-migration`).

### Feature flags, RabbitMQ Chat & Coturn

Chat realtime uses pure WebRTC Mesh P2P (`RTCDataChannel` for chat/files, dedicated `RTCPeerConnection` for 1-1 Video/Audio Call) with Persistent STOMP `/ws` strictly for signaling (`/user/queue/webrtc-signals`, `/user/queue/call-signals`). Message persistence runs asynchronously via Browser IndexedDB → `POST /api/v1/chat/messages/batch` → 4 Sharded RabbitMQ Quorum Queues (`chat.persist.q0..q3`, `x-single-active-consumer`) → JDBC micro-batch worker (`100` msgs / `500ms`) → PostgreSQL.

Feature flags live in `application.yaml` under `app.chat.*` and `app.media.*`:

- `CHAT_RABBIT_ENABLED`, `CHAT_RABBIT_SHARDS`, `CHAT_PEER_ENABLED`, `CHAT_DIRECT_ENABLED`, `CHAT_CALL_ENABLED`, `CHAT_CALL_DIRECT_DEFAULT`, `CHAT_ATTACHMENTS_ENABLED`
- `MEDIA_UPLOAD_ENABLED`, `MEDIA_WORKER_ENABLED`

For WebRTC P2P relay via Coturn (local `coturn-dev` in `docker-compose.dev.yml` or external AWS Coturn), backend issues standard TURN REST HMAC-SHA1 credentials (`TurnCredentialService`):
- `CHAT_PEER_ENABLED=true`, `CHAT_DIRECT_ENABLED=true`, `CHAT_CALL_ENABLED=true`
- `CHAT_TURN_URLS=turn:<host>:3478?transport=udp,turn:<host>:3478?transport=tcp` (or `turns:<host>:5349?transport=tcp`)
- `CHAT_TURN_SHARED_SECRET=<same static-auth-secret as coturn, >= 32 chars>`
- `CHAT_TURN_CONTROL_ENABLED=false`

### Media pipeline

The browser uploads directly to a private MinIO quarantine bucket → Postgres outbox → RabbitMQ → worker (ClamAV scan + processing) → public bucket (listings) or private bucket (chat). Code lives in backend `media` and `frontend/src/service/media/`.

## Environments and compose files

| File | Purpose |
|---|---|
| `docker-compose.dev.yml` | Infrastructure only (Postgres, Redis, RabbitMQ, Coturn, MinIO, Elasticsearch), for running the backend from IDE or `mvnw` |
| `deploy/docker-compose.aws.yml` | Production stack on EC2 (planned, see `plans/261208-0933-aws-prod-cicd-pipeline/`) |

`V16__enable_unified_chat_cutover.sql` turns on `chat_rollout` automatically via Flyway. Secret files (`.env*`) are git-ignored.
