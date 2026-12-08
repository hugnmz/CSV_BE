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

CI (`.github/workflows/ci-cd.yml`, on push to main) runs backend `./mvnw test`, then frontend `npm ci && npm run lint && npm run build`, then pushes images to GHCR.

## Architecture

### Backend layering

Packages under `com.chosinhvien.backend` are organized by domain: `auth`, `account`, `listing`, `messaging`, `media`, `moderation`, `admin`, `common`. Each domain follows `controller → service → repository (JPA) → PostgreSQL` and has its own `dto`, `mapper` (MapStruct), and `entity`. Controllers contain no SQL. Upload, scan, and storage I/O must not run while a DB transaction is held.

### Schema and Flyway

Hibernate is set to `ddl-auto: validate`, so every schema change needs a new `V{n}__*.sql` in `backend/src/main/resources/db/migration`. Never edit a migration that is already versioned. Migrations that create indexes concurrently need a sibling `.sql.conf` containing `executeInTransaction=false` (see V7 and V8).

### Feature flags & external Coturn

Feature flags default to off and live in `application.yaml` under `app.chat.*` and `app.media.*`:

- `CHAT_DURABLE_ENABLED`, `CHAT_PEER_ENABLED`, `CHAT_DIRECT_ENABLED`, `CHAT_ATTACHMENTS_ENABLED`
- `MEDIA_UPLOAD_ENABLED`, `MEDIA_WORKER_ENABLED`

For WebRTC P2P relay via external Coturn (e.g. on AWS), backend issues standard TURN REST HMAC-SHA1 credentials (`TurnCredentialService`):
- `CHAT_PEER_ENABLED=true`
- `CHAT_TURN_URLS=turn:<host>:3478?transport=udp,turn:<host>:3478?transport=tcp` (or `turns:<host>:5349?transport=tcp`)
- `CHAT_TURN_SHARED_SECRET=<same static-auth-secret as coturn>`
- `CHAT_TURN_CONTROL_ENABLED=false` (Coturn uses short-lived credentials rather than Mini TURN's revocation endpoint)

### Media pipeline

The browser uploads directly to a private MinIO quarantine bucket → Postgres outbox → RabbitMQ → worker (ClamAV scan + processing) → public bucket (listings) or private bucket (chat). Code lives in backend `media` and `frontend/src/service/media/`.

## Environments and compose files

| File | Purpose |
|---|---|
| `docker-compose.dev.yml` | Infrastructure only, for running the backend from IDE or `mvnw` |
| `docker-compose.chat-lab.yml` | Full isolated localhost/LAN stack (`name: csv-chat-lab`) with Caddy HTTPS on :8443 and Spring profile `chat-lab` |
| `docker-compose.tunnel.yml` | Overlay applied **after** `docker-compose.chat-lab.yml` to expose via Cloudflare Tunnel |
| `docker-compose.prod.yml` + `deploy.sh` | Homelab production pulling GHCR images with `.env.prod` and `proxy_net` |

Never run `docker compose ... down -v` on the lab (holds lab data). Secret files (`.env*`, `ops/chat-lab/lab.env`, `ops/cloudflare/tunnel-token.secret`) are git-ignored.
