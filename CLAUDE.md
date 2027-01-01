# CLAUDE.md

**moreDiv** (formerly Rijk): personal web app for tracking a stock portfolio and dividends. It includes an AI assistant that
suggests monthly dividend-stock buys and reviews margin-loan use every 3 months.
The owner is a Java developer who is new to React, so we build the app step by step.

## Stack

- **Backend:** Java 25, Spring Boot 4.1.x, Maven (wrapper), modular monolith
- **Database:** PostgreSQL 18 + Flyway migrations (Hibernate `ddl-auto=validate`; Flyway owns the schema)
- **Auth (later):** Spring Security + JWT
- **AI:** Claude via the official Anthropic Java SDK (`com.anthropic:anthropic-java`), model chosen by the user in the app header (`ai` package: Haiku 5.5, Sonnet 5.6, Opus 5.6 = default, Fable 5.2; sent as the `X-AI-Model` header).
  Key from the `ANTHROPIC_API_KEY` env var or `backend/.env` (git-ignored; template in `backend/.env.example`). Used to read imported statements (`statement` feature) and for the investment assistant
  (`advisor` feature: investor profile, goals for all portfolios or one, chat sessions; Claude calls read-only Java tools in `AdvisorTools` for every number)
- **API docs:** springdoc OpenAPI (`/swagger-ui.html`, `/v3/api-docs`)
- **Frontend:** React 19 + TypeScript + Vite, TanStack Query, Tailwind v4 + shadcn/ui, Recharts (later)
- **Mobile (later):** Capacitor wraps the web app, so the frontend must stay a **static build with no SSR**
- **Tests:** JUnit 5 + Testcontainers
- **Local dev:** docker-compose

## Rules

- Check current stable versions before adding or upgrading anything; don't rely on memory for version numbers.
- **The LLM never does financial math.** Margin calculations, dividend projections and risk limits are
  plain, unit-tested Java. The LLM only calls them as tools and explains the results.
- Backend packages by feature under `com.morediv`: `portfolio`, `dividend`, `marketdata`, `statement`, `advisor`, `auth`
  (plus `health`, and `ai` for the model choice). Each feature owns its controller, service, repository and entities.
  Keep classes package-private unless another feature needs them.
- Keep it simple: no microservices, Kafka, Redis or Kubernetes.
- Explain React concepts briefly when introducing them.
- Small commits, one per logical change.
- Money is stored as `NUMERIC` / `BigDecimal`, never as floating point.
- Never edit an applied Flyway migration; add a new `V<n>__*.sql` instead.

## Ports (chosen so they don't clash with other local services)

| Service  | Port | Override                          |
|----------|------|-----------------------------------|
| Postgres | 5433 | `RIJK_DB_PORT` (compose), `DB_URL` |
| Backend  | 8081 | `SERVER_PORT`                      |
| Frontend | 5173 | proxy target: `BACKEND_URL`        |

## Commands

```bash
# Database
docker compose up -d            # start Postgres (rijk/rijk, db "rijk"; old name kept on purpose)
docker compose down             # stop (add -v to wipe data)

# Backend (run from backend/; needs JDK 25: export JAVA_HOME=$(/usr/libexec/java_home -v 25))
./mvnw spring-boot:run          # run against docker-compose Postgres (put ANTHROPIC_API_KEY in backend/.env for Import)
./mvnw test                     # unit + integration tests (Testcontainers, needs Docker)
./mvnw spring-boot:test-run     # run app with a throwaway Testcontainers Postgres (TestMoreDivApplication)

# Frontend (run from frontend/)
npm install
npm run dev                     # http://localhost:5173, /api is proxied to :8081
npm run build                   # type-check (tsc) + static build into dist/
npm run lint                    # oxlint
npx shadcn@latest add <name>    # add a shadcn/ui component into src/components/ui
```

## Layout

- `backend/src/main/java/com/morediv/<feature>/`: feature packages
- `backend/src/main/resources/db/migration/`: Flyway migrations
- `backend/src/test/java/com/morediv/TestcontainersConfiguration.java`: shared Postgres container for tests
- `frontend/src/api/client.ts`: the only place that calls `fetch`; uses `VITE_API_BASE_URL` (empty in dev)
- `frontend/src/features/<feature>/`: pages + TanStack Query hooks per feature
- `frontend/src/components/ui/`: shadcn/ui generated components (don't hand-edit heavily; excluded from lint)
