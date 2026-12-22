# Aionn Promotion Service

Promotions, vouchers, flash sales, and banner microservice for the Aionn platform, built with Java 21 and Spring Boot 4.1.2. It owns promotion campaigns, vouchers, user voucher wallets/reservations, shop vouchers, promotion banners, and flash-sale registrations/allocations. It does not own orders, pricing totals, merchant profiles, products, or payments; those stay behind shared contract ports and integration events.

## Architecture

The service exposes REST APIs under `/api/v1/promotions/**` on port `8087` and internal contract RPC endpoints under `/internal/rpc/promotion/**` for other services. State lives in PostgreSQL (`aionn_promotion`) and a Kafka outbox topic; Cloudinary provides signed banner upload parameters.

```mermaid
flowchart LR
    Client["Clients via gateway"] --> API["aionn-promotion-service :8087"]
    Other["Other services"] -->|"/internal/rpc/promotion/**"| API

    API --> App["Application services / schedulers"]

    App --> PG[("PostgreSQL · aionn_promotion")]
    App --> Kafka["Kafka · outbox integration events"]
    App --> Cloudinary["Cloudinary"]
    App --> Catalog["aionn-catalog-service"]
    App --> Shipping["ShipmentDelivered event"]
```

Service map:

- `aionn-promotion-service` (`SERVER_PORT`, default `8087`): REST API for campaigns/vouchers/flash sales/banners plus internal contract RPC.
- PostgreSQL database `aionn_promotion` (Flyway `V8.0`): promotion_campaigns, vouchers, user_vouchers, promotion_banners, flash_sale_registrations, flash_sale_allocations.
- Kafka: publishes `MerchantFollowerNotificationIntegrationEvent` through the transactional outbox when a shop voucher is issued or a flash sale is approved; consumes `ShipmentDeliveredIntegrationEvent` from shipping for late-delivery compensation.
- Inbound contract ports exposed through internal RPC: `FlashSaleQueryPort`, `UserVoucherWalletQueryPort`, `VoucherApplyPort` (reserve/apply/release voucher for ordering checkout).
- Outbound contract calls: catalog (`MerchantDirectoryQueryPort`, `MerchantQueryPort`, `PricingQueryPort`, `ProductDirectoryQueryPort`).
- External provider: Cloudinary signed upload parameters for promotion banners (`PROMOTION_MEDIA_PROVIDER=cloudinary`).

## What it does

- **Promotion campaigns:** create campaign, configure conditions, activate, end, cancel, issue campaign vouchers, list campaigns/vouchers, and get campaign details (`SYSTEM_ADMIN`). A scheduler processes scheduled campaign status transitions.
- **Vouchers:** public available-voucher summary by scope/type, claim voucher, reserve voucher for an order, apply voucher to a paid order, release reservation, list/get my vouchers. Reservations expire after the configured TTL and are auto-released; admin can grant a voucher to a user (used for late-delivery compensation).
- **Shop vouchers (merchant):** issue voucher for the authenticated merchant, list/activate/deactivate shop vouchers, list collectible vouchers on a public shop page, and voucher redemption analytics (`MERCHANT`).
- **Flash sales:** merchant registers a SKU for a flash-sale slot, admin approves/rejects, merchant cancels own pending registration, list mine/admin lists/detail, public active flash sales and running/upcoming slots.
- **Late-delivery compensation:** when a delivered shipment event carries `lateDelivery=true`, grants the `LATEDELIVERY15K` voucher to the buyer with idempotency key `order-<orderId>`.
- **Banners and media:** public active banners, admin create/update/delete/list, and admin banner upload signatures via Cloudinary.
- **Follower notifications:** issuing a shop voucher or approving a flash sale emits `MerchantFollowerNotificationIntegrationEvent` so storefront followers can be notified through the notification service.
- **Limits and validation:** per-user active vouchers and daily claim limits, registration/list limits, active flash-sale limits, and configuration validation (`PromotionConfigurationValidator`).

## API surface

All REST responses use the shared `ApiResponse<T>` envelope. Protected endpoints require a valid `Authorization: Bearer <access token>`; merchant/admin endpoints enforce role authorities.

| Route group | Purpose |
| --- | --- |
| `/api/v1/promotions/campaigns` | Campaign create/activate/end/cancel, conditions, issue vouchers, get/list, campaign vouchers (`SYSTEM_ADMIN`). |
| `/api/v1/promotions/vouchers` | Voucher summary, claim/reserve/apply/release, my vouchers, admin grant (authenticated; summary is public). |
| `/api/v1/promotions/shop-vouchers` | Merchant shop-voucher analytics/issue/list/status and public collectible vouchers (`MERCHANT` for merchant actions). |
| `/api/v1/promotions/flash-sales` | Merchant registration/cancel/mine, admin approve/reject/list/detail, public active/slots. |
| `/api/v1/promotions/banners` | Public active banners; admin CRUD/list (`SYSTEM_ADMIN` or `CS_ADMIN`). |
| `/api/v1/promotions/media/upload-signatures` | Signed Cloudinary upload parameters for banners (`SYSTEM_ADMIN` or `CS_ADMIN`). |
| `/internal/rpc/promotion/**` | Internal contract RPC for ordering/other services; blocked from outside by the gateway. |

## Data and messaging

Flyway `V8.0__init_promotion_schema.sql` creates `promotion_campaigns`, `vouchers`, `user_vouchers`, `promotion_banners`, `flash_sale_registrations`, and `flash_sale_allocations`.

Outbound integration event: `MerchantFollowerNotificationIntegrationEvent` (shop voucher issued, flash sale approved). Inbound integration event: `ShipmentDeliveredIntegrationEvent` (late-delivery voucher compensation). Voucher reservation state is stored in `user_vouchers` and released by the scheduler or explicit release calls from ordering.

## Background jobs

Scheduled jobs use ShedLock so only one instance runs each task:

| Job | Schedule | Purpose |
| --- | --- | --- |
| Campaign status scheduler | Fixed delay, default `30000ms`, batch `100` | Apply scheduled campaign transitions (activation/end based on campaign windows). Controlled by `PROMOTION_SCHEDULER_ENABLED`. |
| Voucher auto-release | Fixed delay, default `30000ms`, batch `100` | Release expired voucher reservations after `PROMOTION_VOUCHER_RESERVATION_TTL_SECONDS` (default 900s). Controlled by `PROMOTION_VOUCHER_AUTORELEASE_ENABLED`. |

## Configuration

Secrets are supplied through environment variables (local `envs/promotion.env`; Kubernetes `aionn-runtime` plus `aionn-db-promotion`). Never commit real values.

| Variable | Default | Purpose |
| --- | --- | --- |
| `SERVER_PORT` | `8087` | HTTP port. |
| `POSTGRES_HOST`, `POSTGRES_LOCAL_PORT`, `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD` | `localhost`, `5432`, `aionn_promotion`, `postgres`, `postgres` | Promotion database connection. |
| `DB_POOL_MAX_SIZE`, `DB_POOL_MIN_IDLE` | `10`, `2` | Hikari pool bounds. |
| `REDIS_HOST`, `REDIS_LOCAL_PORT`, `REDIS_PASSWORD` | `localhost`, `6379`, empty | Standard platform Redis connection. |
| `SPRING_KAFKA_BOOTSTRAP_SERVERS` | unset | Kafka bootstrap servers; enables outbox publishing when set. |
| `EUREKA_CLIENT_ENABLED`, `EUREKA_URL` | `true`, `http://localhost:8761/eureka/` | Eureka discovery in local Compose; Kubernetes disables it and uses Service DNS. |
| `PROMOTION_DEFAULTS_CURRENCY` | `VND` | Default currency. |
| `PROMOTION_LIMITS_MAX_LIST_LIMIT`, `..._MAX_REGISTRATION_LIMIT`, `..._MAX_ACTIVE_FLASH_SALE_LIMIT`, `..._TOP_VOUCHERS_LIMIT` | `100`, `200`, `50`, `10` | List/registration/flash-sale/analytics limits. |
| `PROMOTION_LIMITS_VOUCHER_CLAIMS_PER_USER_PER_DAY`, `..._ACTIVE_VOUCHERS_PER_USER` | `20`, `50` | Per-user voucher limits. |
| `PROMOTION_FLASH_SALE_ENABLED` | `true` | Enable flash-sale workflows. |
| `PROMOTION_SCHEDULER_ENABLED`, `..._DELAY_MS`, `..._BATCH` | `true`, `30000`, `100` | Campaign status scheduler. |
| `PROMOTION_VOUCHER_RESERVATION_TTL_SECONDS`, `PROMOTION_VOUCHER_AUTORELEASE_ENABLED`, `..._DELAY_MS`, `..._BATCH` | `900`, `true`, `30000`, `100` | Voucher reservation TTL and auto-release. |
| `PROMOTION_MEDIA_PROVIDER`, `CLOUDINARY_BANNER_FOLDER`, `CLOUDINARY_CLOUD_NAME`, `CLOUDINARY_API_KEY`, `CLOUDINARY_API_SECRET` | `cloudinary`, `aionn/promotion/banners`, empty, empty, empty | Banner media signing and credentials. |
| `OTEL_EXPORTER_OTLP_TRACES_ENDPOINT`, `OTEL_TRACES_SAMPLER_PROBABILITY` | `http://localhost:4318/v1/traces`, `1.0` | OpenTelemetry trace export. |

## Development

Requires Java 21 and a working Docker-compatible container runtime (`ServiceContextSmokeTest` starts PostgreSQL and Redis with Testcontainers). Tests use JUnit 5, Spring slices, and shared test support. The build resolves `com.aionn.platform:shared-*` artifacts from GitHub Packages or `mavenLocal`; set `GITHUB_ACTOR` and `GITHUB_TOKEN` (or Gradle properties `gpr.user`/`gpr.key`) before building a clean checkout, or install the shared artifacts to `mavenLocal`.

```bash
chmod +x ./gradlew
./gradlew test
./gradlew bootRun
./gradlew bootJar
```

Build and run the container image (the Dockerfile copies the already-built boot jar). The example joins the workspace Compose network `aionn_default` (project name `aionn`) so `postgres-promotion`, `redis`, `kafka`, and other service names resolve; start the Compose dependencies first and set the placeholder values locally:

```bash
chmod +x ./gradlew
export POSTGRES_PASSWORD='change-me'
export REDIS_PASSWORD='redis'
./gradlew bootJar
docker build -t aionn-promotion-service .
docker run --rm -p 8087:8087 --network aionn_default \
  -e POSTGRES_HOST=postgres-promotion \
  -e POSTGRES_USER=aionn_promotion_app \
  -e POSTGRES_PASSWORD="$POSTGRES_PASSWORD" \
  -e REDIS_HOST=redis \
  -e REDIS_PASSWORD="$REDIS_PASSWORD" \
  -e EUREKA_URL=http://aionn-discovery:8761/eureka/ \
  -e SPRING_KAFKA_BOOTSTRAP_SERVERS=kafka:9092 \
  aionn-promotion-service
```

In the workspace Docker Compose stack, start it with `infra/scripts/start-local.ps1`; the service connects to `postgres-promotion`, Redis, Eureka, and Kafka, and reads optional overrides from `envs/promotion.env`. Local demo promotions/vouchers can be seeded with `infra/scripts/seed-demo.ps1`. In Kubernetes, `aionn-infra` runs `aionn-promotion-service` as one Deployment with startup/readiness/liveness probes on `/actuator/health*`.
