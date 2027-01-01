<img src="silo-frontend/public/favicon.svg" alt="Silo logo" width="44" height="44" />

# Silo

Access-aware engineering documentation assistant.

Silo retrieves engineering knowledge from authorized documentation using role-based access control and retrieval-augmented generation.

**Live Demo:** https://silo-rag.vercel.app/

---

## What is Silo?

Engineering teams store architecture specs, API guides, security policies, and operational runbooks across distinct privilege boundaries. Standard RAG assistants index every document into a shared vector store and pass retrieved chunks straight to an LLM, risking cross-role data leakage.

Silo enforces a **directed acyclic role hierarchy** at vector-retrieval time. Each ingested Markdown document resolves to a single active `access_role` (from YAML frontmatter or upload fallback), which is stamped as `role` metadata on all of its vector chunks. Every query filters `pgvector` using the caller's transitive role closure before any context reaches Gemini, and Silo abstains when authorized documentation lacks sufficient evidence.

## Key Features

- **Role-aware document retrieval:** Filters `vector_store` chunks in PostgreSQL/`pgvector` by the caller's effective role set prior to prompt assembly.
- **Dynamic role hierarchy & inherited access:** Database-managed roles and DAG edges (`ADMIN -> ENGINEERING -> BACKEND`, etc.) with cycle prevention and closure caching.
- **Retrieval-augmented generation:** Markdown section-aware chunking (`500` tokens), `768`-dimensional `gemini-embedding-001` embeddings, and `Gemini 3.5 Flash Lite` synthesis.
- **Citation-aware answers:** Verifies returned `chunkId` values against the retrieved chunk set and links each claim to its source document, section, and snippet.
- **Conversation history & streaming responses:** Progressive Markdown streaming over SSE (`POST /api/chat/stream`) with PostgreSQL conversation persistence.
- **Administrative governance:** Admin-only user lifecycle (16-character temporary passwords, forced password change, `tokenVersion` revocation), role/DAG management, and document uploads.
- **Insufficient-information abstention:** Returns `INSUFFICIENT_INFORMATION` when no authorized chunks meet the similarity threshold or support the question.

## Architecture

```mermaid
flowchart TD
    UI["React 19 + Vite Frontend (Vercel)"] -->|"HTTPS + Bearer JWT / SSE"| API["Spring Boot 3.4.5 Backend (Render)"]
    API -->|"JwtAuthFilter + RoleHierarchyService"| PG[("PostgreSQL 16 + pgvector (Neon)")]
    API -->|"Authorized Vector Retrieval (role IN closure)"| PG
    API -->|"Sanitized History + Authorized Chunks"| AI["Gemini 3.5 Flash Lite / Embedding 001"]
```

## Technology Stack

| Layer | Technologies |
|---|---|
| **Frontend** | React 19, Vite 6, Axios, `react-markdown` (`remark-gfm`) |
| **Backend** | Java 21, Spring Boot 3.4.5 (Web, Data JPA, Security, Validation, Actuator), Bucket4j, JJWT |
| **AI & Vector Search** | Spring AI 1.0.0, Google Gemini (`Gemini 3.5 Flash Lite`, `gemini-embedding-001`), `pgvector` (HNSW cosine) |
| **Database** | PostgreSQL 16, Flyway (`V1`–`V6`) |
| **Hosting** | Vercel (Frontend), Render (Backend Docker), Neon (PostgreSQL + `pgvector`) |

## Demo Environment

The live demo (`https://silo-rag.vercel.app/`) runs against the **Nero** fictional engineering organization (`102` Markdown documents across 12 engineering domains and a 9-role, 13-edge DAG). Eight non-admin role accounts are available on `/login` to compare role-scoped retrieval and citations side by side:

- `intern@nero.dev` (`INTERN`), `product@nero.dev` (`PRODUCT`), `support@nero.dev` (`SUPPORT`), `frontend@nero.dev` (`FRONTEND`)
- `devops@nero.dev` (`DEVOPS`), `security@nero.dev` (`SECURITY`), `backend@nero.dev` (`BACKEND`), `engineering@nero.dev` (`ENGINEERING`)

## Screenshots

### Landing Page
![Silo Landing Page](docs/images/landing-page.png)

### Login Interface
![Silo Login Interface](docs/images/login-interface.png)

### Chat Interface
![Silo Chat Interface](docs/images/chat-interface.png)

### Role-Based Retrieval
![Silo Role-Based Retrieval](docs/images/role-based-retrieval.png)

### Admin Panel
![Silo Admin Panel](docs/images/admin-panel.png)

## Quick Start

1. Start PostgreSQL with `pgvector`:

```bash
docker compose up -d
```

2. Configure `.env` in the repository root with database credentials, `JWT_SECRET`, and `GEMINI_API_KEY` (see [Local Development](docs/local-development.md)).

3. Start the Spring Boot backend:

```bash
cd silo-backend
./mvnw spring-boot:run
```

4. Start the React frontend:

```bash
cd silo-frontend
npm install
npm run dev
```

## Documentation

| Guide | Description |
|---|---|
| [Architecture](docs/architecture.md) | System layers, component responsibilities, and request lifecycle |
| [RAG Pipeline](docs/rag-pipeline.md) | Ingestion, Markdown chunking, embeddings, retrieval filtering, and citation verification |
| [Security & Access Control](docs/security-and-access-control.md) | JWT lifecycle, role DAG, pre-LLM authorization, immutability, and rate limiting |
| [Database Design](docs/database.md) | Schema, ER diagram, Flyway migrations (`V1`–`V6`), and `pgvector` storage |
| [Local Development](docs/local-development.md) | Prerequisites, `.env` setup, Docker Postgres, provisioning, and troubleshooting |
| [API Reference](docs/api-reference.md) | REST/SSE endpoints, request/response payloads, and authorization rules |
| [Deployment](docs/deployment.md) | Vercel, Render, Neon, environment variables, cold-start notes, and health warm-up |
| [Testing](docs/testing.md) | Isolated `silo_test_db` setup, backend test suites, and frontend build checks |

## Deployment

Silo is deployed with **Vercel** serving the React SPA (`https://silo-rag.vercel.app/`), **Render** running the containerized Spring Boot API, and **Neon** hosting PostgreSQL 16 with `pgvector`. See [Deployment](docs/deployment.md) for environment configuration and operational details.

## License

No `LICENSE` file is currently present in this repository. All rights remain reserved by the repository owner unless a license is explicitly added.
