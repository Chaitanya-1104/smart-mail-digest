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

## Local setup

### Backend

1. Create PostgreSQL database and credentials.
2. Copy your environment values into `.env`.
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
```

Generate an encryption key:

```bash
openssl rand -base64 32
```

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
| `GET` | `/api/emails` | Filtered email list |
| `GET` | `/api/emails/search?q=` | Subject and body search |
| `GET` | `/api/deployments/latest` | Latest deployment per service |
| `POST` | `/api/digest/trigger` | Run all active digest pipelines |
| `GET` | `/api/oauth/google/authorize?userEmail=` | Start Gmail OAuth |
| `GET` | `/api/oauth/google/fetch?userEmail=` | Fetch recent Gmail messages |

## Verification

```bash
mvn test
cd frontend && npm run build
```

## Resume positioning

Java 21 Spring Boot mail ingestion platform combining IMAP and Gmail OAuth, encrypted credential management, provider-independent classification, PostgreSQL persistence, OpenAI-compatible summarization, scheduled HTML digests, and a React analytics dashboard.
