---
document_id: DOC-001
title: Nexora Technologies Engineering Knowledge Base
version: 1.0
last_updated: 2026-12-24
owner: Engineering Management
classification: INTERNAL
allowed_roles:
  - INTERN
  - BACKEND
  - ADMIN
tenant_id: nexora
document_type: index
status: active
---

# Nexora Technologies Engineering Knowledge Base

Welcome to the Nexora Cloud engineering knowledge base. This repository is the single source of truth for internal engineering documentation, APIs, architecture, onboarding, troubleshooting, security, deployment procedures, and operational runbooks.

It serves as the knowledge source for **Runbook AI — Role-Aware Engineering Knowledge Assistant**, an enterprise-grade Retrieval-Augmented Generation (RAG) application that allows employees to ask questions about internal engineering documentation with metadata-based authorization.

## Company Overview

Nexora Technologies is a B2B SaaS company with approximately 120 employees, of whom about 35 are in the engineering department. Our flagship product, **Nexora Cloud**, is a multi-tenant cloud-based business management platform that helps small and medium-sized businesses centrally manage users, orders, subscriptions, billing, and payments.

## Repository Structure

| Directory | Purpose | Access Level |
|-----------|---------|--------------|
| `company/` | Company overview, engineering organization, processes, knowledge index | INTERN, BACKEND, ADMIN |
| `onboarding/` | Getting started, local development, coding guidelines, pull request guidelines | INTERN, BACKEND, ADMIN |
| `architecture/` | System overview, microservices, service dependencies, authentication, event-driven architecture | INTERN, BACKEND, ADMIN |
| `api/` | API conventions and per-service API contracts | INTERN, BACKEND, ADMIN |
| `database/` | Database architecture, schema, migration guidelines | BACKEND, ADMIN |
| `security/` | Security overview, JWT security, RBAC, secrets management | BACKEND, ADMIN |
| `troubleshooting/` | Authentication, database, Redis, Kafka troubleshooting | BACKEND, ADMIN |
| `devops/` | Development environment, CI/CD pipeline, deployment, rollback procedures | BACKEND, ADMIN |
| `incidents/` | Incident response, production runbook, escalation policy | ADMIN |
| `testing/` | Testing strategy, integration testing | BACKEND, ADMIN |
| `evaluation/` | Evaluation dataset and expected access-control results | ADMIN |

## Document Metadata Standard

Every document in this repository includes YAML frontmatter with the following fields:

| Field | Description | Example |
|-------|-------------|---------|
| `document_id` | Unique document identifier | DOC-001 |
| `title` | Human-readable document title | Getting Started with Nexora Cloud |
| `version` | Document version | 1.0 |
| `last_updated` | Last modification date (ISO 8601) | 2026-12-24 |
| `owner` | Owning team | Backend Engineering |
| `classification` | Access classification | INTERNAL, CONFIDENTIAL, RESTRICTED |
| `allowed_roles` | Roles permitted to read | [INTERN, BACKEND, ADMIN] |
| `tenant_id` | Owning tenant | nexora |
| `document_type` | Category of document | onboarding, architecture, api, ... |
| `status` | Document lifecycle status | active, deprecated, draft |

The Runbook AI RAG system parses this frontmatter and propagates the relevant fields into vector-store metadata for metadata-based authorization before vector similarity retrieval.

## Role-Based Access Control

Three primary roles are defined:

| Role | Can Access | Cannot Access |
|------|------------|---------------|
| **INTERN** | Company overview, getting started, local development, basic architecture, public API docs, development troubleshooting | Production incident procedures, production deployment instructions, restricted security procedures, administrative access-control docs |
| **BACKEND** | All INTERN documents + detailed backend architecture, API docs, database architecture, JWT implementation, Redis/Kafka troubleshooting, deployment procedures available to backend engineers | Restricted administrative security procedures, production secrets, highly restricted infrastructure administration |
| **ADMIN** | All documentation, including production runbooks, administrative security procedures, incident escalation, infrastructure operations | None (but ADMIN access does not mean access to actual secrets) |

## Technology Stack

| Layer | Technology | Version |
|-------|------------|---------|
| Backend Language | Java | 21 |
| Backend Framework | Spring Boot | 3.4.x |
| Security Framework | Spring Security | 6.x |
| Data Access | Spring Data JPA / Hibernate | - |
| Build Tool | Maven | - |
| Validation | Hibernate Validator | - |
| Primary Database | PostgreSQL | 16 |
| Cache / Message Broker | Redis | 7 |
| Database Migrations | Flyway | - |
| Event Streaming | Apache Kafka | 3.x |
| Frontend | React + TypeScript + Vite | - |
| Containerization | Docker | - |
| Orchestration | Kubernetes | - |
| Cloud Provider | AWS | - |
| Object Storage | Amazon S3 | - |
| Managed Database | Amazon RDS for PostgreSQL | - |
| Load Balancing | Application Load Balancer | - |
| Monitoring | Amazon CloudWatch | - |
| CI/CD | GitHub Actions | - |
| Logging | Structured JSON logging | - |
| Metrics | Prometheus | - |
| Dashboards | Grafana | - |
| Tracing | OpenTelemetry | - |

## Services

| Service | Owner | Responsibility |
|---------|-------|----------------|
| API Gateway | Platform / Infrastructure Engineering | Single public entry point, routing, rate limiting, correlation IDs |
| Authentication Service | Security Engineering | User auth, JWT issuance, refresh tokens, password hashing |
| User Service | Backend Engineering | User profiles, org membership, invitations, roles |
| Order Service | Backend Engineering | Order creation, lifecycle, cancellation, history |
| Payment Service | Backend Engineering | Payment initiation, status, provider integration, refunds |
| Subscription Service | Backend Engineering | Subscription creation, plan management, renewals, cancellations |
| Notification Service | Backend Engineering | Email, in-app notifications, event-driven processing |
| Analytics Service | Backend Engineering | Aggregated reporting, business metrics, tenant dashboards |

## How to Use This Knowledge Base

1. **Browse by directory** — documents are organized by functional area.
2. **Use the knowledge index** — see `company/knowledge-index.md` for a complete cross-reference of services, APIs, database tables, Kafka topics, and documents.
3. **Check document metadata** — YAML frontmatter on every document indicates who can read it and its classification.
4. **Follow cross-references** — documents link to related documents using relative paths (e.g., `../architecture/microservices-architecture.md`).
5. **Consult the evaluation dataset** — see `evaluation/evaluation-dataset.md` for example questions and expected answers used to validate the RAG system.

## Security Notice

This documentation contains internal engineering information. No actual production credentials, private keys, passwords, or secrets are stored in this repository. All configuration examples use clearly fictional values.

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-12-24 | Engineering Management | Initial release of the engineering knowledge base |