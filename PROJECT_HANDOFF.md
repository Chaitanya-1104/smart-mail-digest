# Smart Mail Digest - Project Handoff

This document is a technical handoff for continuing work on another machine or in a fresh assistant session. It describes the repository state as of 2026-12-01. It intentionally contains no passwords, tokens, private keys, or mailbox data.

## Project purpose

Smart Mail Digest is a multi-user email intelligence application intended as a backend-focused portfolio project. It ingests office mail through IMAP and Gmail OAuth2, classifies and prioritizes messages, stores normalized records in PostgreSQL, and serves summaries through a Spring REST API and a React dashboard.

## Technology

- Java 21 and Spring Boot 3.4.5
- Spring Web, Spring Security, Spring Data JPA, Spring Boot Actuator
- PostgreSQL 16 and Flyway migrations
- React 19, TypeScript, Vite, and Nginx
- Maven, npm, Docker, Docker Compose, GitHub Actions
- IMAP, Gmail OAuth2, SMTP, optional OpenAI-compatible summarization

## Current architecture

```text
Browser
  -> React dashboard served by Nginx
  -> /api requests proxied to Spring Boot
  -> PostgreSQL for users, messages, checkpoints, and processing failures

Spring Boot
  -> IMAP / Gmail OAuth2 mail ingestion
  -> classification, digest, and optional LLM summary services
```

The current deployment is a single Spring Boot application with a React/Nginx frontend and PostgreSQL. There is no message broker or evidence of horizontal-scale/load testing yet. Do not describe it as a distributed or production-scale system.

## Implemented capabilities

### Accounts and tenant boundaries

- Registration/enrollment and login use application credentials; mailbox credentials are separate.
- Password hashes use BCrypt; API access uses signed, expiring bearer tokens.
- Mailbox passwords and OAuth tokens are encrypted before persistence.
- API controllers derive the tenant identity from the authenticated principal. Repository access is generally scoped to that user.
- Registration requires a private invitation key.

Relevant files: `src/main/java/com/company/maildigest/service/AuthService.java`, `src/main/java/com/company/maildigest/security/`, and `src/main/java/com/company/maildigest/config/SecurityConfig.java`.

### Email ingestion reliability

- IMAP ingestion handles inbox and sent mail.
- Checkpoint scans overlap the previous successful watermark by 24 hours; per-user message identity makes rescans idempotent.
- Retryable message failures prevent checkpoint advancement, avoiding silent loss.
- Processing failures are tracked per user/message. The default limit is five attempts, configurable with `MAIL_PROCESSING_MAX_ATTEMPTS`.
- Dead-letter records store the exception class rather than exception message/body.
- Authenticated users can list their failures and requeue eligible dead letters. Requeue rewinds the user's checkpoint so a later sync includes the message.

Main implementation: `src/main/java/com/company/maildigest/service/EmailFetchService.java` and `EmailFailureTrackingService.java`.

### Database and API

- Flyway owns schema changes; Hibernate runs in validation mode.
- Email uniqueness is scoped to `(user_email, message_id)`.
- Email list/search endpoints perform filtering, sorting, and pagination in PostgreSQL. Page size is capped at 200, and responses include pagination metadata.
- Migration V4 adds an index for user-scoped timeline ordering.
- Actuator exposes aggregate health to platform probes; readiness includes PostgreSQL. Metrics and info require authentication; health details are hidden.

Migrations live in `src/main/resources/db/migration/`.

### Frontend, containers, and CI

- React dashboard supports login, mailbox summaries, email search, Gmail actions, digest trigger, and loading additional email pages.
- Docker Compose defines PostgreSQL, backend, and frontend services. PostgreSQL uses a persistent named volume; backend waits for DB health, and frontend waits for backend readiness.
- Backend image uses a non-root runtime user; frontend is served by Nginx, which proxies `/api`.
- GitHub Actions workflow runs backend verification, frontend lint/build, and container builds on pushes and pull requests.

## Repository state and verification

- Active branch at handoff: `database-integration`.
- Worktree contains many modified and untracked files from the overall development sequence. Changes have not been committed or pushed.
- Preserve existing local edits. Review the complete diff before staging or committing; do not assume the latest Docker work is the only uncommitted work.
- Latest successful verification:
  - `mvn --batch-mode verify` — 17 backend tests passed.
  - `npm run lint --prefix frontend` — passed.
  - `npm run build --prefix frontend` — passed.
  - `docker compose config --quiet` — passed.
  - `docker compose build` — backend and frontend images built.
  - Backend image was checked to run as UID 100 and has a writable logs directory and `wget` for the healthcheck.
  - Nginx configuration syntax check passed.
  - `git diff --check` passed.
- Docker Compose was **not started** during validation. No containerized application or database is running because of this handoff work.
- CI has not yet run on GitHub because the changes have not been pushed.

## Database caveats

- The local PostgreSQL service was running, but attempting to connect as the default `developer` role failed because that role does not exist. Migration V4 has therefore not been confirmed against the original local database.
- Docker Compose creates a separate, fresh PostgreSQL database and does not import data from an existing host database. Its first startup runs Flyway migrations against that new volume.
- Docker-created database state persists in the `postgres-data` volume. `docker compose down` preserves it. `docker compose down -v` deletes it; do not use `-v` unless intentionally deleting that database.
- Do not truncate existing user/message tables to set up or validate the Docker deployment.

## Moving to another laptop

1. Transfer or clone the full Git repository, including uncommitted changes if those are needed. A clone alone contains only committed/pushed work.
2. Transfer `.env` through a secure private method if needed; it is ignored by Git and must never be committed. Do not put its contents into this document, chat, shell history, or screenshots.
3. Check `docker --version` and `docker compose version`, then review `.env.example`.
4. On a new machine without an existing `.env`, copy `.env.example` to `.env` and replace every placeholder. Generate valid secrets locally; `ENCRYPTION_KEY` must be a Base64-encoded 32-byte key. Configure real mail settings only if exercising those integrations.
5. To start the isolated container stack, ensure local ports 8080 and 5173 are unused, then run:

   ```bash
   docker compose up --build
   ```

6. Open `http://localhost:5173`. Readiness is available at `http://localhost:8080/actuator/health/readiness`. Stop with `docker compose down` to preserve the database.
7. Existing host-database users and messages are not migrated to Docker automatically. If data migration is desired, plan and verify a deliberate PostgreSQL backup/restore separately.

For local development without Docker, use Java 21, Maven, Node 22, and PostgreSQL. Configure `.env` for the local DB and run the backend with `mvn spring-boot:run`; run `npm ci` and `npm run dev` from `frontend/`.

## Security reminder

During prior manual testing, credentials were entered as command-line arguments and in chat. Treat any credential that may have been exposed as compromised: rotate mailbox/application passwords and associated keys, then update the private `.env` on the laptop. Never copy old exposed values into a new environment. The actual values are deliberately not recorded here.

## Suggested next steps

1. **Safely start and smoke-test Docker Compose** using a private `.env`; check migration startup, health readiness, login, and API routing. Do not destroy the existing local database.
2. **Add PostgreSQL integration tests** using a disposable test database/Testcontainers for Flyway migration correctness, repository tenant scoping, and pagination queries.
3. **Improve operational observability** with structured logs and a small set of business metrics (ingestion successes/failures, retry/dead-letter counts, and duration). Avoid email content, tokens, or user-sensitive labels in metrics/logs.
4. **Review and refactor `EmailFetchService`** into smaller ingestion, checkpoint, and processing components, preserving the existing retry/checkpoint behavior.
5. **Add measured performance evidence** with a reproducible dataset and load test before claiming throughput or scale.
6. **Review the full diff, commit, push, and confirm GitHub Actions succeeds** before listing the workflow as active.

## Resume positioning (only claim what is implemented)

> Built a multi-tenant Spring Boot email platform integrating IMAP and Gmail OAuth2, with encrypted mailbox credentials, tenant-scoped APIs, PostgreSQL/Flyway persistence, checkpointed idempotent ingestion, bounded retries and dead-letter recovery, and a React dashboard. Added server-side pagination, health/readiness probes, Docker Compose deployment, and automated CI checks.

Do not claim measured scale, production deployment, or performance improvements until those have been demonstrated.
