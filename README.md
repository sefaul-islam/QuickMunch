# 🍔 QuickMunch

> A cloud-native food delivery microservices platform built with **Java 21, Spring Boot 4, Spring Cloud Gateway, React 19, PostgreSQL (RDS + Flyway), Redis, RabbitMQ, Keycloak 26, AWS (EC2, S3, CloudFront, SSM), Terraform, k3s, Argo CD, and GitHub Actions**.

QuickMunch is an end-to-end distributed food delivery platform covering customer ordering, restaurant onboarding and menu management, direct-to-S3 media uploads, asynchronous order notifications, OIDC/RBAC authentication, and a full GitOps cloud deployment pipeline.

---

## 📦 Multi-Repository Ecosystem

QuickMunch separates application source code, cloud infrastructure, and Kubernetes GitOps state into three repositories for clear blast-radius and CI security boundaries:

| Repository | Purpose |
| :--- | :--- |
| **[QuickMunch](https://github.com/sefaul-islam/QuickMunch)** *(this repo)* | Spring Boot backend microservices, React 19 SPA (`quickmunch-client`), multi-stage Dockerfiles, Flyway migrations, and GitHub Actions CI/CD workflows. |
| **[QuickMunch_Infrastructure](https://github.com/sefaul-islam/QuickMunch_Infrastructure)** | Terraform IaC provisioning AWS VPC, Security Groups, EC2 (`k3s` + Helm + ESO + `cert-manager` + Argo CD bootstrap), RDS PostgreSQL 17, private S3 buckets + CloudFront OAC, IAM roles/GitHub OIDC, and SSM Parameter Store placeholders. |
| **[QuickMunch-GitOps](https://github.com/sefaul-islam/QuickMunch-GitOps)** | Kustomize manifests and Argo CD App-of-Apps definitions managing namespaces, TLS issuers, `ExternalSecret`s, Redis, RabbitMQ, Keycloak 26 + `keycloak-config-cli`, and all backend microservices. |

---

## 📌 Table of Contents

* [System Architecture](#-system-architecture)
* [Services & Frontend](#-services--frontend)
* [Service Communication & Events](#-service-communication--events)
* [Authentication, Authorization & Secrets](#-authentication-authorization--secrets)
* [Database Persistence & Flyway Migrations](#-database-persistence--flyway-migrations)
* [Cloud Infrastructure & GitOps](#-cloud-infrastructure--gitops)
* [CI/CD Pipelines](#-cicd-pipelines)
* [Technology Stack](#-technology-stack)
* [Repository Structure](#-repository-structure)
* [Local Development & Testing](#-local-development--testing)
* [Roadmap](#-roadmap)
* [Documentation](#-documentation)
* [License](#-license)

---

## 🏗️ System Architecture

```text
                                  Users / Browsers (HTTPS)
                                             │
            ┌────────────────────────────────┼────────────────────────────────┐
            ▼                                ▼                                ▼
  CloudFront + Private S3          CloudFront + Private S3          Traefik Ingress (k3s on EC2)
  (React 19 SPA + OAC +            (Media CDN + OAC for             + cert-manager (Let's Encrypt)
   SPA Rewrite Function)           restaurant/food images)                    │
            │                                ▲                    ┌───────────┴───────────┐
            │ Browser PUT (Presigned URL)    │                    ▼                       ▼
            └────────────────────────────────┘            api-gateway (:8090)     keycloak (:8080)
                                                                  │              (start mode, RDS)
                                  ┌───────────────────────────────┼──────────────────┐
                                  ▼                               ▼                  ▼
                          user-service (:8081)       restaurant-service (:8082)   order-service (:8083)
                                  │                        │       │      │          │        │
                                  │                        │       │      │          │        │
                                  │         ┌──────────────┘       │      └────┐     │        │
                                  │         ▼                      ▼           ▼     │        ▼
                                  │    Redis (:6379)          AWS S3        RabbitMQ (:5672)  │
                                  │   (Menu/Shop Cache)     (Presigned)     (order/restaurant │
                                  │                                             exchanges)    │
                                  │                                                │          │
                                  ▼                                                ▼          │
                      ┌─────────────────────────────────────────┐    notification-service (:8084)
                      │       AWS RDS PostgreSQL 17             │                  │
                      │  quickmunchdb | quickmunch_restaurants  │                  ▼
                      │  quickmunch_orders | keycloakdb         │             SMTP Provider
                      └─────────────────────────────────────────┘

  Deployment & Secrets Control Plane:
  GitHub Actions ──(OIDC)──► Frontend S3 + CloudFront
  GitHub Actions ──► Docker Hub ──► QuickMunch-GitOps ◄── Argo CD (k3s)
  AWS SSM Parameter Store (SecureString) ◄── External Secrets Operator ──► Kubernetes Secrets
```

### Core Architectural Decisions

* **Single Entry Point for APIs:** `api-gateway` (Spring Cloud Gateway Server WebMVC) handles external API routing and centralized CORS; downstream microservices remain strictly internal (`ClusterIP`).
* **Static SPA Offloaded to S3 + CloudFront:** `quickmunch-client` is deployed directly to a private S3 bucket fronted by CloudFront OAC (instead of running Nginx inside Kubernetes), freeing cluster RAM/CPU and providing global edge caching.
* **Separate Media Storage & Direct Uploads:** `restaurant_service` generates 5-minute AWS S3 presigned `PUT` URLs (`restaurants/*`, `restaurant-applications/*`); browsers upload directly to S3 and read images through a dedicated CloudFront media distribution.
* **Database-per-Service on Shared RDS:** A single private AWS RDS PostgreSQL 17 instance hosts 4 isolated logical databases (`quickmunchdb`, `quickmunch_restaurants`, `quickmunch_orders`, `keycloakdb`), each owned by a dedicated database user with Flyway-managed schemas (Liquibase-managed for Keycloak).
* **Zero Plaintext Secrets in Git:** Production credentials live in AWS SSM Parameter Store (`SecureString`), synced into Kubernetes `Secret`s by External Secrets Operator (ESO). CI authenticates to AWS via GitHub OIDC rather than static IAM keys.

---

## 🧩 Services & Frontend

| Component | Directory | Port | Database / Storage | Status |
| :--- | :--- | :--- | :--- | :--- |
| **Frontend SPA** | [`quickmunch-client/`](quickmunch-client) | Static (S3 + CloudFront) | Browser memory tokens + TanStack Query | Implemented & Deployed |
| **API Gateway** | [`api-gateway/`](api-gateway) | `8090` | Stateless | Implemented & Deployed |
| **User Service** | [`user_service/`](user_service) | `8081` | PostgreSQL (`quickmunchdb`, Flyway) | Implemented & Deployed |
| **Restaurant Service** | [`restaurant_service/`](restaurant_service) | `8082` | PostgreSQL (`quickmunch_restaurants`, Flyway), Redis, RabbitMQ, AWS S3 | Implemented & Deployed |
| **Order Service** | [`order_service/`](order_service) | `8083` | PostgreSQL (`quickmunch_orders`, Flyway), RabbitMQ | Implemented & Deployed |
| **Notification Service** | [`notification_service/`](notification_service) | `8084` | RabbitMQ + SMTP (`JavaMailSender`) | Implemented & Deployed |
| **Payment Service** | [`payment_service/`](payment_service) | `8080` *(planned)* | Planned (`SSLCommerz`) | Scaffold Only (excluded from prod deploy) |

### Service Responsibilities

* **`api-gateway`** — Routes `/api/users/**`, `/api/restaurants/**`, `/api/restaurant-applications/**`, `/api/admin/restaurant-applications/**`, and `/api/orders/**` to cluster-internal services, validates JWTs against Keycloak, and enforces configurable CORS (`CORS_ORIGINS`).
* **`user_service`** — Just-in-time user provisioning from Keycloak JWT `sub`/email claims (`UserSyncService`), user profiles, role records, and delivery address management.
* **`restaurant_service`** — Restaurant, menu category, and food item CRUD; Redis read caching (`15m–30m` TTLs); S3 presigned upload URL generation (`S3Service`); restaurant-owner application workflow with admin review, transactional outbox (`OutboxEventService`), and automated Keycloak role assignment (`KeycloakAdminClient`).
* **`order_service`** — Shopping cart management, order creation and lifecycle state transitions (`PENDING` → `CONFIRMED` → `PREPARING` → `READY` → `OUT_FOR_DELIVERY` → `DELIVERED` / `CANCELLED`), OAuth2 `client_credentials` calls to `user_service` and `restaurant_service`, and RabbitMQ order event publishing.
* **`notification_service`** — Consumes `order.exchange` queues and sends order confirmation emails via configurable SMTP (`MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`).
* **`quickmunch-client`** — React 19 + TypeScript + Vite 8 + Tailwind CSS v4 SPA with `keycloak-js` PKCE `S256` authentication, role-based dashboards (`CUSTOMER`, `RESTAURANT_OWNER`, `DELIVERY_MAN`, `ADMIN`), centralized Axios Bearer interceptor, and direct S3 presigned image upload modal.
* **`payment_service` (Planned)** — Dedicated SSLCommerz integration with server-to-server transaction validation, idempotency keys, IPN handling, and transactional outbox events.

---

## 🔄 Service Communication & Events

### Synchronous HTTP (Cluster-Internal REST)

* `quickmunch-client` → `api-gateway` (public HTTPS via Traefik) → downstream services (`ClusterIP` DNS).
* `order_service` → `user_service` (`GET /api/users/validate`) and `restaurant_service` (`GET /api/restaurants/{id}`, `/foods`), authenticated using Spring Security OAuth2 `client_credentials` (`RestClientConfig`).
* `restaurant_service` → Keycloak Admin REST API (`KeycloakAdminClient`) using `client_credentials` to grant `RESTAURANT_OWNER` upon application approval.

### Asynchronous Messaging (RabbitMQ)

| Exchange | Routing Keys | Queues | Producer | Consumer |
| :--- | :--- | :--- | :--- | :--- |
| `order.exchange` | `order.created`, `order.status.updated`, `order.cancelled` | `order-created`, `order-status-updated`, `order-cancelled` | `order_service` | `notification_service` |
| `restaurant.exchange` | `restaurant.application.submitted`, `restaurant.application.approved`, `restaurant.application.rejected` | `restaurant-application-submitted`, `restaurant-application-approved`, `restaurant-application-rejected` | `restaurant_service` *(transactional outbox)* | Planned |

---

## 🔐 Authentication, Authorization & Secrets

### Keycloak 26 Identity & RBAC

* **Realm:** `quickmunch` (self-registration enabled, default role `CUSTOMER`).
* **Realm Roles:** `CUSTOMER`, `RESTAURANT_OWNER`, `ADMIN`, `DELIVERY_MAN` — mapped from JWT `realm_access.roles` to Spring Security `ROLE_*` authorities via `KeycloakJwtAuthenticationConverter`.
* **OIDC Clients:**
  * `quickmunch-client` — Public SPA client (`Standard Flow`, PKCE `S256`, `Direct Access Grants` disabled, memory-only tokens in browser).
  * `order-service` — Confidential service-account client (`client_credentials`).
  * `restaurant-service` — Confidential service-account client with `realm-management` roles (`manage-users`, `view-users`, `query-users`, `view-realm`).
* **Automated Configuration:** Keycloak runs in production `start` mode behind Traefik HTTPS (`KC_PROXY_HEADERS=xforwarded`, health probes on management port `9000`). A **`keycloak-config-cli`** Kubernetes `Job` (Argo CD `PostSync` hook) idempotently reconciles `quickmunch-realm.json` from a sanitized `ConfigMap`, injecting real client secrets at runtime via `$(env:...)` substitution.
* **Issuer vs. Internal JWKS:** Services validate JWT `iss` against the public HTTPS issuer (`KEYCLOAK_ISSUER_URI`) while fetching signing keys and tokens over fast cluster-internal DNS (`KEYCLOAK_JWK_SET_URI`, `KEYCLOAK_TOKEN_URI`, `KEYCLOAK_SERVER_URL`).

### Secrets Management

* **Local Development:** Untracked `.env` files (`.env` is gitignored; `quickmunch-client/.env.example` documents frontend variables).
* **Cloud Runtime (k3s):** Terraform creates `SecureString` parameter placeholders under `/quickmunch/<env>/*` in **AWS SSM Parameter Store** (`lifecycle { ignore_changes = [value] }`). Real values are populated out-of-band via AWS CLI. **External Secrets Operator (ESO)** authenticates via the EC2 IAM Instance Profile (`ClusterSecretStore`) and syncs per-service Kubernetes `Secret`s (`external-secrets.io/v1`) into the `quickmunch` namespace.
* **CI/CD:** Frontend deployments use **AWS IAM GitHub OIDC** (`id-token: write`, pinned to `sefaul-islam/QuickMunch` on `main`); backend CI uses scoped Docker Hub tokens and a fine-grained GitHub PAT restricted solely to `QuickMunch-GitOps`.

---

## 🗄️ Database Persistence & Flyway Migrations

* **Production Database:** Private AWS RDS PostgreSQL 17 instance (`publicly_accessible = false`, encrypted `gp3` storage, Security Group permitting port `5432` exclusively from the k3s EC2 node, TLS enforced via `?sslmode=require`).
* **Schema Management:** `user_service`, `restaurant_service`, and `order_service` bundle **Flyway** (`spring-boot-starter-flyway` + `flyway-database-postgresql`) with versioned `src/main/resources/db/migration/V1__init.sql` scripts executed automatically before Hibernate `spring.jpa.hibernate.ddl-auto: validate`.
  * Configurable via `FLYWAY_ENABLED` (default `true`) and `FLYWAY_BASELINE_ON_MIGRATE` (default `false`).
  * Keycloak manages `keycloakdb` automatically via its embedded Liquibase engine.

---

## ☁️ Cloud Infrastructure & GitOps

### Terraform (`QuickMunch_Infrastructure`)
Provisioned with remote encrypted S3 state (`use_lockfile = true`) and modular architecture:
* **`networking`** — VPC (`10.0.0.0/16`), public subnet (k3s EC2), and dual-AZ private subnets (RDS).
* **`storage`** — Two private S3 buckets (`frontend` and `media`) with `BlockPublicAccess`, SSE-AES256, and `BucketOwnerEnforced`.
* **`cdn`** — Two CloudFront distributions with Origin Access Control (OAC), a `cloudfront-js-2.0` `spa_rewrite` Function for React `BrowserRouter` paths, and S3 CORS rules on the media bucket for browser presigned `PUT` uploads.
* **`security`** — EC2/RDS Security Groups (HTTP/HTTPS only on EC2; zero open SSH port `22`, accessed via AWS SSM Session Manager), least-privilege EC2 IAM Instance Profile (SSM Parameter Store read + media S3 prefix access), GitHub OIDC deploy role, and SSM `SecureString` skeletons.
* **`database`** — Private RDS PostgreSQL 17 instance with automated backups.
* **`compute`** — Ubuntu 24.04 EC2 instance (`t3a.large`, encrypted 40 GB `gp3`, Elastic IP, IMDSv2 enforced) with `user_data` bootstrapping **k3s**, **Helm 3**, **External Secrets Operator**, **cert-manager**, **Argo CD**, and the root `quickmunch-root` Argo CD `Application`.

### GitOps (`QuickMunch-GitOps`)
Argo CD reconciles the cluster declaratively using the **App-of-Apps** pattern with ordered Sync Waves:
1. **Wave `-3` (`platform/`):** `quickmunch` Namespace, `cert-manager` Let's Encrypt `ClusterIssuer` (Traefik HTTP-01), ESO `ClusterSecretStore`.
2. **Wave `-2` (`secrets/`):** 7 least-privilege `ExternalSecret` manifests syncing AWS SSM parameters into Kubernetes `Secret`s.
3. **Wave `-1` (`data-services/`):** Redis (`Deployment`, `128mb` cap), RabbitMQ (`StatefulSet` + PVC + TCP `5672` probe), Keycloak 26 (`Deployment` + HTTPS Ingress + `keycloak-config-cli` `PostSync` Job).
4. **Wave `0` (`apps/overlays/prod/`):** Kustomize overlay bundling all 5 Spring Boot services (with `/actuator/health/liveness` & `readiness` probes, container-aware `JAVA_OPTS`, and `configMapGenerator`), `api-gateway` HTTPS Ingress, and CI-managed immutable image tags.

---

## 🔁 CI/CD Pipelines

Two independent GitHub Actions workflows live in [`.github/workflows/`](.github/workflows):

### 1. Frontend CI/CD ([`frontend-ci.yml`](.github/workflows/frontend-ci.yml))
* **Triggers:** PRs/pushes to `main` touching `quickmunch-client/**`, or manual `workflow_dispatch`.
* **Stages:** `npm ci` → `npm run lint` → `npm test` (Vitest) → `npm run build` (Vite) → on `main`, assumes AWS IAM role via GitHub OIDC → syncs `dist/assets/` (`immutable`, 1-year cache), root static files, and `dist/index.html` (`no-cache`) to S3 → invalidates CloudFront (`/index.html`, `/`).

### 2. Backend CI/CD ([`backend-ci.yml`](.github/workflows/backend-ci.yml))
* **Triggers:** PRs/pushes to `main` touching any backend service directory, or manual `workflow_dispatch` with service selector (`all` or individual service).
* **Stages:**
  1. `dorny/paths-filter` detects changed microservices and generates a parallel matrix.
  2. Runs `./mvnw test -B` on Java 21 (Temurin) for every changed service.
  3. On `main`, builds multi-stage layered `jlink` Docker images (`alpine:3.21`, non-root `app` user) with Buildx GHA caching and pushes `<dockerhub-user>/quickmunch-<service>:sha-<7char>` to Docker Hub.
  4. Checks out `QuickMunch-GitOps`, updates `apps/overlays/prod/kustomization.yaml` image tags atomically, and pushes to `main` so Argo CD rolls out the new pods.

### Required GitHub Actions Configuration (`QuickMunch` Repo)

| Type | Name | Purpose |
| :--- | :--- | :--- |
| **Secret** | `AWS_FRONTEND_DEPLOY_ROLE_ARN` | Terraform OIDC IAM role ARN for S3 + CloudFront deploy |
| **Secret** | `DOCKERHUB_USERNAME`, `DOCKERHUB_TOKEN` | Docker Hub registry authentication |
| **Secret** | `GITOPS_PAT` | Fine-grained PAT (`Contents: Read & Write`) scoped only to `QuickMunch-GitOps` |
| **Variable** | `AWS_REGION` | AWS region (e.g., `ap-south-1`) |
| **Variable** | `FRONTEND_S3_BUCKET`, `CLOUDFRONT_DISTRIBUTION_ID` | Terraform outputs for frontend S3 sync & CDN invalidation |
| **Variable** | `VITE_API_BASE_URL`, `VITE_KEYCLOAK_URL`, `VITE_MEDIA_BASE_URL` | Production HTTPS URLs baked into Vite bundle |

---

## 🛠️ Technology Stack

| Category | Technologies |
| :--- | :--- |
| **Backend** | Java 21, Spring Boot 4.1.1 / 4.2.0, Spring Cloud Gateway Server WebMVC, Spring Data JPA / Hibernate, Spring Security OAuth2, Spring Actuator |
| **Frontend** | React 19, TypeScript, Vite 8, Tailwind CSS v4, TanStack Query v5, Axios, `keycloak-js` 26 |
| **Identity & Auth** | Keycloak 26, OIDC Authorization Code + PKCE (`S256`), OAuth2 `client_credentials`, `keycloak-config-cli` |
| **Databases & Messaging** | PostgreSQL 17 (AWS RDS), Flyway 12, Redis 7, RabbitMQ 4 |
| **AWS Services** | EC2, VPC, RDS, S3 (OAC + Presigned URLs), CloudFront, IAM / GitHub OIDC, SSM Parameter Store & Session Manager |
| **Containers & Orchestration** | Docker (multi-stage `jlink` custom JRE on Alpine 3.21), Docker Compose, Kubernetes (`k3s`), Traefik, `cert-manager`, External Secrets Operator, Kustomize |
| **IaC & CI/CD** | Terraform (`>= 1.10`), GitHub Actions, Docker Hub, Argo CD (GitOps) |
| **Testing** | JUnit 5, Spring Boot Test, H2 (`MODE=PostgreSQL` Flyway validation tests), Vitest, Testing Library |

---

## 📁 Repository Structure

```text
QuickMunch/
├── .github/workflows/
│   ├── backend-ci.yml            # Path-filtered Maven tests, Docker Hub push, GitOps tag bump
│   └── frontend-ci.yml           # ESLint, Vitest, Vite build, OIDC S3 + CloudFront deploy
├── api-gateway/                  # Spring Cloud Gateway WebMVC (:8090) + CORS & JWT config
├── user_service/                 # User profiles, JIT Keycloak sync, addresses, Flyway (:8081)
├── restaurant_service/           # Restaurants, menus, applications, Redis, S3, Outbox, Flyway (:8082)
├── order_service/                # Cart, orders, OAuth2 RestClient, RabbitMQ producer, Flyway (:8083)
├── notification_service/         # RabbitMQ order consumer + SMTP email delivery (:8084)
├── payment_service/              # Spring Boot scaffold (SSLCommerz planned)
├── quickmunch-client/            # React 19 + Vite SPA (deployed to S3 + CloudFront)
├── docs/
│   ├── API_ARCHITECTURE.md       # Frontend API pipeline & TanStack Query architecture
│   └── AUTHENTICATION.md         # Frontend Keycloak PKCE integration guide
├── docker-compose.yml            # Local infrastructure & core backend Compose stack
├── init-databases.sql            # Local PostgreSQL database initialization script
├── AGENTS.md                     # Architectural and engineering guidelines
└── README.md
```

---

## 🚀 Local Development & Testing

### Prerequisites
* Java 21 (or Docker Engine + Docker Compose)
* Node.js 22+ & npm (for `quickmunch-client`)
* Maven Wrapper (`./mvnw` is included in every backend service)

### 1. Start Local Infrastructure
```bash
docker compose up -d postgres redis rabbitmq keycloak
```
*(Note: [`docker-compose.yml`](docker-compose.yml) spins up PostgreSQL 17 with [`init-databases.sql`](init-databases.sql), Redis 7, RabbitMQ 4, Keycloak 26 on port `8180`, and core backend services. `api-gateway` and `quickmunch-client` are typically run directly during local development.)*

### 2. Run Backend Services & Tests
Run any service's full test suite (including `FlywaySchemaMigrationTest` and `ActuatorProbesTest` where applicable):
```bash
./api-gateway/mvnw -f api-gateway/pom.xml test
./user_service/mvnw -f user_service/pom.xml test
./restaurant_service/mvnw -f restaurant_service/pom.xml test
./order_service/mvnw -f order_service/pom.xml test
./notification_service/mvnw -f notification_service/pom.xml test
```

### 3. Run the Frontend Locally
```bash
cd quickmunch-client
cp .env.example .env   # Configure local VITE_API_BASE_URL, VITE_KEYCLOAK_URL, VITE_MEDIA_BASE_URL
npm ci
npm run lint
npm test
npm run dev
```

---

## 🗺️ Roadmap

### Completed Milestones
* [x] Core microservices (`api-gateway`, `user_service`, `restaurant_service`, `order_service`, `notification_service`)
* [x] React 19 SPA (`quickmunch-client`) with Keycloak PKCE `S256`, role dashboards, cart, and order flows
* [x] Redis caching, S3 presigned media uploads, and transactional outbox (`restaurant_service`)
* [x] Flyway database migrations (`V1__init.sql`) + Hibernate `ddl-auto: validate` across all JPA services
* [x] Multi-stage custom `jlink` Alpine Dockerfiles & Kubernetes Actuator liveness/readiness probes
* [x] Terraform AWS infrastructure (`QuickMunch_Infrastructure`) with VPC, RDS, private S3 + CloudFront OAC, SSM, OIDC, and EC2 `k3s` bootstrap
* [x] GitOps deployment (`QuickMunch-GitOps`) with Argo CD App-of-Apps, External Secrets Operator, `cert-manager`, and `keycloak-config-cli`
* [x] GitHub Actions CI/CD workflows for both frontend (S3 + CloudFront) and backend (Docker Hub + GitOps)

### Upcoming Engineering Work
* [ ] Implement `payment_service` with SSLCommerz hosted checkout, server-side validation, idempotency, and transactional outbox
* [ ] Implement `delivery-service` and real-time order tracking
* [ ] Complete `order.status.updated`, `order.cancelled`, and `restaurant.exchange` email notifications + RabbitMQ retries & dead-letter queues
* [ ] Add distributed lock (`ShedLock` / `SKIP LOCKED`) for `restaurant_service` outbox relay before horizontal scaling
* [ ] Add Redis authentication, API Gateway rate limiting, and explicit `RestClient` timeouts/circuit breakers
* [ ] Add Trivy container scanning in CI and observability stack (Prometheus/Grafana + centralized logging)

---

## 📚 Documentation

* [Frontend API Architecture](docs/API_ARCHITECTURE.md)
* [Frontend Authentication & Keycloak PKCE](docs/AUTHENTICATION.md)
* [Engineering & Architecture Guidelines](AGENTS.md)

---

## 📜 License

No license has been specified yet.
