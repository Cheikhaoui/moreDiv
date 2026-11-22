# moreDiv

A personal web app to track a stock portfolio and dividends. It will include an AI assistant
that suggests monthly dividend-stock buys and reviews margin-loan use every quarter.

| Part      | Tech                                                                 |
|-----------|----------------------------------------------------------------------|
| backend   | Java 25, Spring Boot 4.1, Maven, PostgreSQL 18, Flyway, springdoc     |
| frontend  | React 19, TypeScript, Vite, TanStack Query, Tailwind v4, shadcn/ui    |
| local dev | docker-compose (PostgreSQL)                                          |

## Prerequisites

- JDK 25 (`/usr/libexec/java_home -v 25` on macOS)
- Node.js 22+ and npm
- Docker (for the local database and for Testcontainers in tests)

Maven isn't needed; use the wrapper (`./mvnw`).

## Run locally

```bash
# 1. Database (Postgres on host port 5433)
docker compose up -d

# 2. Backend on http://localhost:8081
cd backend && ./mvnw spring-boot:run

# 3. Frontend on http://localhost:5173 (proxies /api to the backend)
cd frontend && npm install && npm run dev
```

Useful URLs:

- App: http://localhost:5173
- Health API: http://localhost:8081/api/health
- Swagger UI: http://localhost:8081/swagger-ui.html
- Actuator: http://localhost:8081/actuator/health

## Test

```bash
cd backend && ./mvnw test          # JUnit 5 + Testcontainers (Docker must be running)
cd frontend && npm run build && npm run lint
```

## Naming

The project started as *Rijk*. The local database (`rijk` db/user, `rijk-postgres` container,
`rijk-pgdata` volume) and the dev user's email keep that name, so existing local data survives the rename.

## Layout

```
backend/    Spring Boot modular monolith (packages by feature)
frontend/   React SPA, built as static files (Capacitor-ready later)
docker-compose.yml
CLAUDE.md   Project rules and commands for AI-assisted development
```
