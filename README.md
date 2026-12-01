# Smart Mail Digest

Smart Mail Digest is an AI-assisted mail intelligence platform built with Java 21, Spring Boot, PostgreSQL, and React. It ingests office mail through Zimbra IMAP or Gmail OAuth2, classifies and prioritizes messages, extracts deployment notifications, and generates a concise dashboard and daily digest.

## Features

- Zimbra IMAP inbox and sent-folder ingestion
- Gmail OAuth2 connection and incremental inbox fetching
- AI summaries using an OpenAI-compatible API
- Deterministic fallback summaries when no LLM key is configured
- Deployment and priority classification
- React dashboard with search, metrics, integrations, and digest trigger
- AES-256-GCM encryption for stored mailbox credentials and OAuth tokens
- Daily scheduled and manually triggered HTML digests
- Flyway-managed PostgreSQL schema migrations with per-user message uniqueness
- Retry-safe incremental mailbox scans with idempotent saves and a 24-hour overlap
- Bounded per-message retries with a user-scoped dead-letter queue and manual requeue
- Liveness/readiness health probes and authenticated application metrics

## Architecture

```text
React dashboard
      |
Spring REST API
      |
Email / OAuth / summarization services
      |
PostgreSQL
```

Mail providers write normalized `EmailMessage` records. REST endpoints and the digest pipeline consume that same model, keeping provider integration independent from dashboard and summary logic.

Mailbox checkpoints advance only after every candidate message in both folders has been saved, confirmed as already present, or moved to the dead-letter queue. Retryable failures leave the prior checkpoint in place; the next scan retries with a 24-hour overlap, while the per-user message key makes reprocessing safe. After five attempts by default, a persistently failing message is dead-lettered so it cannot block later mail. Dead letters retain only the exception class, not message content, and can be requeued from the API.

## Local setup

### Docker Compose

Docker Compose runs PostgreSQL, the Spring Boot API, and the React dashboard:

```bash
test -f .env || cp .env.example .env
# Keep an existing .env; add any missing variables without replacing its secrets.
# Replace example placeholders with your own credentials and keys.
docker compose up --build
```

Open `http://localhost:5173`; the API is available at `http://localhost:8080`. The database is only reachable by the Compose services, and its data persists in the `postgres-data` volume. Stop the stack with `docker compose down`; this keeps the database volume. `docker compose down -v` deletes the database data.

The Compose stack creates a separate PostgreSQL database; it does not import data from an existing host database. Stop any locally running app using ports 8080 or 5173 before starting the stack. Configure the Google OAuth redirect URI to match the backend URL if you change `APP_PORT`.

### Backend

1. Create an empty PostgreSQL database and credentials. Existing installations are baselined at schema version 1 and upgraded by the next migration.
2. Copy `.env.example` to `.env` and replace its placeholder values with your private environment values.
3. Run the application:

```bash
mvn spring-boot:run
```

The backend starts at `http://localhost:8080`.

### Dashboard

```bash
cd frontend
npm install
npm run dev
```

The dashboard starts at `http://localhost:5173` and proxies `/api` requests to Spring Boot.

## Configuration

Required database and mail values:

```dotenv
DB_URL=jdbc:postgresql://localhost:5432/smart_mail_digest
DB_USERNAME=maildigest_user
DB_PASSWORD=change-me
MAIL_USERNAME=digest@company.com
MAIL_PASSWORD=smtp-password
ENCRYPTION_KEY=base64-encoded-32-byte-key
AUTH_TOKEN_SECRET=at-least-32-random-characters
AUTH_REGISTRATION_KEY=private-invitation-secret
```

Generate an encryption key:

```bash
openssl rand -base64 32
```

Generate a separate signing secret and invitation key. Registration is disabled unless `AUTH_REGISTRATION_KEY` is configured. Existing database users can be enrolled using this key; new accounts need an administrator to share the invitation key. Access tokens expire after 12 hours. Configure the same stable `AUTH_TOKEN_SECRET` on every application instance; if omitted, a random process-local key is used and all tokens are invalidated at restart.

Generate both values using `openssl rand -hex 32` and keep them private.

Optional retry limit (defaults to five attempts):

```dotenv
MAIL_PROCESSING_MAX_ATTEMPTS=5
```

Create/enroll a user using `./scripts/add_user.sh`. The script requires the application to be running and prompts for the mailbox password and a 12-character-minimum application login password.

Optional Gmail OAuth2 values:

```dotenv
GOOGLE_CLIENT_ID=your-google-client-id
GOOGLE_CLIENT_SECRET=your-google-client-secret
GOOGLE_REDIRECT_URI=http://localhost:8080/api/oauth/google/callback
```

In Google Cloud Console, add `http://localhost:8080/api/oauth/google/callback` as an authorized redirect URI.

Optional OpenAI-compatible summarization:

```dotenv
LLM_BASE_URL=https://api.openai.com
LLM_API_KEY=your-api-key
LLM_MODEL=gpt-4o-mini
```

When `LLM_API_KEY` is absent, the service returns a deterministic operational summary.

## API overview

| Method | Endpoint | Purpose |
| --- | --- | --- |
| `GET` | `/api/summary` | Counts and category summary |
| `GET` | `/api/summary/ai` | AI or fallback summary |
| `GET` | `/api/emails?page=0&limit=50` | Paginated, filtered email list |
| `GET` | `/api/emails/search?q=&page=0&limit=50` | Paginated subject and body search |
| `GET` | `/api/deployments/latest` | Latest deployment per service |
| `POST` | `/api/auth/register` | Register/enroll with the invitation key |
| `POST` | `/api/auth/login` | Sign in and receive a bearer token |
| `GET` | `/api/summary` | Counts and category summary for the authenticated account |
| `GET` | `/api/summary/ai` | AI or fallback summary for the authenticated account |
| `GET` | `/api/emails` | Authenticated account's filtered email list |
| `GET` | `/api/emails/search?q=` | Search the authenticated account's mail |
| `GET` | `/api/deployments/latest` | Authenticated account's latest deployments |
| `POST` | `/api/digest/trigger` | Run the authenticated account's digest |
| `GET` | `/api/oauth/google/authorize` | Start Gmail OAuth for the authenticated account |
| `POST` | `/api/oauth/google/fetch` | Fetch recent Gmail messages for the authenticated account |
| `GET` | `/api/mailbox/failures` | List up to 100 recent processing failures for the authenticated account |
| `POST` | `/api/mailbox/failures/{failureId}/retry` | Requeue a dead-lettered message for the next mailbox sync |

Except for authentication and the Google OAuth callback, API routes require `Authorization: Bearer <token>`. Mailbox ownership is derived from the verified token; callers cannot select another account using a `userEmail` query parameter.

The retry endpoint returns `202 Accepted` when queued, `404 Not Found` when the failure is not owned by the account, and `409 Conflict` when the failure is not dead-lettered or has no usable message date.

Email list and search endpoints accept zero-based `page` and `limit` parameters (`limit` is capped at 200). Results are filtered, ordered, and paginated in PostgreSQL; responses retain their existing result arrays and include `total`, `page`, `pageSize`, `totalPages`, and `hasNext`.

## Database migrations

Flyway owns schema changes; Hibernate validates mappings at startup. Never edit an applied migration. Add the next numbered SQL file under `src/main/resources/db/migration` for future schema changes.

The migration replaces global message-ID uniqueness with `(user_email, message_id)`, preserving stored messages while allowing the same provider message to belong to multiple users. A composite `(user_email, received_date, id)` index supports tenant-scoped timeline queries. Existing databases are automatically baselined at version 1; new databases run the complete migration chain.

## Operations

`/actuator/health` exposes only an aggregate status for platform probes. The readiness group includes PostgreSQL; liveness remains independent of database health. Actuator metrics and info endpoints require bearer authentication, and health details are never exposed.

## Verification

```bash
mvn test
npm ci --prefix frontend
npm run lint --prefix frontend
npm run build --prefix frontend
```

GitHub Actions runs the backend verification and frontend lint/build checks on pushes and pull requests. The checks do not require production credentials or external mail services.

## Resume positioning

Built a multi-tenant Java 21/Spring Boot mail platform with IMAP and Gmail OAuth, encrypted credentials, PostgreSQL-backed pagination and checkpoints, bounded retries with dead-letter recovery, AI-assisted summaries, and a React dashboard. GitHub Actions verifies backend tests and frontend quality checks on every push and pull request.
