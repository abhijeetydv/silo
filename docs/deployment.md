[← Back to Silo README](../README.md)

# Deployment

Silo runs across three managed cloud services:

- **Frontend:** `https://silo-rag.vercel.app/` hosted on **Vercel** (React 19 + Vite 6 static SPA)
- **Backend:** Spring Boot 3.4.5 (Java 21) container hosted on **Render**
- **Database:** PostgreSQL 16 + `pgvector` hosted on **Neon**

## 1. Frontend (Vercel)

- **SPA Routing (`silo-frontend/vercel.json`):** Rewrites `/(.*)` to `/index.html` so direct navigation or browser refreshes on `/login` resolve through the React app.

```json
{
  "rewrites": [
    {
      "source": "/(.*)",
      "destination": "/index.html"
    }
  ]
}
```

- **Build-Time Environment Variables:** Vite inlines `VITE_*` variables into the static bundle during `npm run build`:
  - `VITE_API_URL`: Backend base URL (trailing slashes are normalized by `src/api/client.js`). Required in production builds.
  - `VITE_DEMO_PASSWORD`: Optional shared password for the 8 non-admin `@nero.dev` demo accounts displayed on `/login`.
- **Backend Warm-Up:** `HomePage.jsx` issues non-blocking `GET /actuator/health` polling with retry delays (`4s`, `8s`, `15s`; `8s` request timeout) to wake sleeping backend instances and surface readiness status.

## 2. Backend (Render)

- **Container Build (`silo-backend/Dockerfile`):** Multi-stage build using `eclipse-temurin:21-jdk-alpine` (`./mvnw package -DskipTests -B`) and `eclipse-temurin:21-jre-alpine` running as non-root `silo:silo` on `${PORT:8080}`.
- **JVM Tuning:**

```text
JAVA_OPTS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=70.0 -XX:MaxMetaspaceSize=128m -Djava.security.egd=file:/dev/./urandom"
```

- **Health Check:** `GET /actuator/health` (`management.endpoint.health.probes.enabled=true`, `show-details=never`).
- **Startup Mutable Cleanup:** Setting `SHOWCASE_CLEANUP_ENABLED=true` enables `ShowcaseCleanupService`, which deletes all `is_immutable = false` records across conversations, vectors, documents, users, role hierarchy edges, and roles before HTTP traffic is accepted.
- **Cold-Start Considerations:** Render free-tier instances sleep after inactivity, and observed cold starts have taken ~188.5 seconds (~50.7 seconds in Root `WebApplicationContext` initialization). Suspected contributors—subject to per-bean startup profiling—include CPU-throttled fat-JAR classloading, Hibernate `EntityManagerFactory` initialization, `PgVectorStore` startup checks, and tight `128m` metaspace. The frontend `HomePage.jsx` `/actuator/health` warm-up probe mitigates sleeping-instance wakeups.

## 3. Database (Neon PostgreSQL + pgvector)

- `SPRING_DATASOURCE_URL` configures HikariCP (`maximum-pool-size=5`, `minimum-idle=1`, `connection-timeout=20000`, `keepalive-time=120000`).
- `SPRING_FLYWAY_URL` defaults to `${SPRING_DATASOURCE_URL}` and can be set separately to a direct (non-pooled) Neon connection string for Flyway `V1`–`V6` migrations.

## 4. Production Environment Variables

| Variable | Scope | Required | Default | Purpose |
|---|---|---|---|---|
| `SPRING_DATASOURCE_URL` | Backend | Yes | — | JDBC URL for PostgreSQL |
| `SPRING_DATASOURCE_USERNAME` | Backend | Yes | — | Database username |
| `SPRING_DATASOURCE_PASSWORD` | Backend | Yes | — | Database password |
| `SPRING_FLYWAY_URL` | Backend | No | `${SPRING_DATASOURCE_URL}` | Direct JDBC URL for Flyway |
| `JWT_SECRET` | Backend | Yes | — | HS256 signing secret (`>= 32` bytes) |
| `JWT_EXPIRATION_MS` | Backend | No | `86400000` | JWT TTL (ms) |
| `GEMINI_API_KEY` | Backend | Yes | — | Google Gemini API key |
| `GEMINI_BASE_URL` | Backend | No | `https://generativelanguage.googleapis.com/v1beta/openai` | Gemini OpenAI-compatible endpoint |
| `GEMINI_CHAT_MODEL` | Backend | No | `gemini-2.5-flash` | Chat completion model |
| `GEMINI_EMBEDDING_MODEL` | Backend | No | `gemini-embedding-001` | Embedding model |
| `VECTOR_DIMENSIONS` | Backend | No | `768` | Embedding / `pgvector` dimensions |
| `CORS_ALLOWED_ORIGINS` | Backend | Yes (prod) | `http://localhost:5173` | Explicit comma-separated allowed origins (no `*`) |
| `PORT` | Backend | No | `8080` | HTTP server port |
| `SHOWCASE_CLEANUP_ENABLED` | Backend | No | `false` | Delete `is_immutable = false` records on startup |
| `RATE_LIMIT_ENABLED` | Backend | No | `true` | Enable Bucket4j HTTP rate limiting |
| `RATE_LIMIT_TRUSTED_PROXIES` | Backend | No | `""` | Comma-separated trusted proxy IPs for `X-Forwarded-For` |
| `RATE_LIMIT_LOGIN_CAPACITY`, `RATE_LIMIT_LOGIN_REFILL_MINUTES` | Backend | No | `10` / `1` | Login rate-limit bucket |
| `RATE_LIMIT_CHAT_CAPACITY`, `RATE_LIMIT_CHAT_REFILL_MINUTES` | Backend | No | `20` / `1` | Chat rate-limit bucket |
| `RATE_LIMIT_UPLOAD_CAPACITY`, `RATE_LIMIT_UPLOAD_REFILL_MINUTES` | Backend | No | `10` / `1` | Upload rate-limit bucket |
| `RATE_LIMIT_MAX_BUCKETS`, `RATE_LIMIT_BUCKET_TTL_MINUTES` | Backend | No | `10000` / `15` | In-memory bucket retention bounds |
| `VITE_API_URL` | Frontend | Yes (prod) | `http://localhost:8080` (dev) | Backend API base URL |
| `VITE_DEMO_PASSWORD` | Frontend | No | `""` | Shared non-admin demo password shown on `/login` |

## 5. CORS Configuration Note

Set `CORS_ALLOWED_ORIGINS` to include the Vercel origin without a trailing slash:

```properties
CORS_ALLOWED_ORIGINS=https://silo-rag.vercel.app
```

CORS is a **browser cross-origin policy**, not backend authentication or network access control—the backend API remains directly reachable over HTTPS and relies on JWT authentication, role-based authorization, and rate limiting for protection.

## 6. Deployment Verification

Verify backend health directly:

```bash
curl -sS https://<your-backend-host>/actuator/health
```

Expected response:

```json
{"status":"UP"}
```

Then open `https://silo-rag.vercel.app/`, confirm the header status indicator transitions to `Backend ready`, sign in via `/login` with a non-admin demo account, and verify streaming chat (`POST /api/chat/stream`), citations, and conversation persistence.
