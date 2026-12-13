# Payment Service

Part of the **LuxeRetail Global Flash Sale** system. It authorises payments for orders
(using a simulated gateway, so no real money or card data is involved) and refunds them
when the Order Service has to roll back a checkout.

| | |
|---|---|
| Port | `8084` |
| Package | `com.luxeretail.payment` |
| Stack | Java 21, Spring Boot 4.0.10, Spring Data JPA, H2 (local) / PostgreSQL (cloud) |

## Where it sits in the checkout flow

```
Customer -> Order Service -> Inventory Service: reserve stock
                          -> Payment Service:   POST /api/payments/process
                               SUCCESS -> Order CONFIRMED -> Notification Service
                               FAILED  -> Order Service releases the stock (saga rollback)
```

## API

| Method | Path | What it does | Responses |
|---|---|---|---|
| POST | `/api/payments/process` | Charge for an order | `201` new payment (read `status`), `200` + header `Idempotent-Replay: true` if the order was already paid, `400` invalid body, `409` same order with a different amount |
| GET | `/api/payments/{id}` | Payment by id | `200`, `404` |
| GET | `/api/payments?orderId={orderId}` | Payment for an order | `200`, `404` |
| POST | `/api/payments/{id}/refund` | Refund a SUCCESS payment | `200`, `404`, `409` if not refundable |
| GET | `/actuator/health` | Health (also `/liveness`, `/readiness`) | `200` |
| GET | `/actuator/info` | Service name and version | `200` |
| GET | `/actuator/prometheus` | Metrics | `200` |

A `400` response lists each invalid field under `errors`, e.g. `{"errors": {"amount": "must be greater than or equal to 0.01"}}`.

### Contract for the Order Service (please share with the Order teammate)

Request:
```json
{ "orderId": "3f2a9c1e-7b4d-4e8a-9c2f-1a2b3c4d5e6f", "customerId": 5, "amount": 250000.00, "currency": "LKR" }
```
`orderId` is the order's id as a string (the Order Service sends its UUID). `customerId` may be a
number or a string. `currency` is optional (defaults to `LKR`). Response (both `201` and `200`):
```json
{
  "id": 1, "orderId": "3f2a9c1e-7b4d-4e8a-9c2f-1a2b3c4d5e6f", "customerId": "5",
  "amount": 250000.00, "currency": "LKR",
  "status": "SUCCESS",
  "gatewayReference": "SIM-3f0c...", "message": "Approved",
  "createdAt": "...", "updatedAt": "..."
}
```
The Order Service only needs `status`: `SUCCESS` -> confirm the order; `FAILED` -> release stock.
Retrying the same `orderId` is safe: it returns the original payment and never charges twice.

**Simulated gateway rule:** amounts above `1,000,000` are declined (configurable with
`PAYMENT_DECLINE_ABOVE`). Example: 5 x 250,000 = 1,250,000 -> `FAILED`, which demonstrates the rollback.

## Run it locally (Windows / VS Code terminal)

Needs JDK 21 or newer. If `java -version` shows an older one, point `JAVA_HOME` at a newer JDK first:

```powershell
cd payment_service
$env:JAVA_HOME = "$HOME\.jdks\openjdk-25.0.1"   # any JDK 21+
.\mvnw.cmd clean verify          # compile + run all tests -> expect BUILD SUCCESS
.\mvnw.cmd spring-boot:run       # wait for "Started PaymentServiceApplication"
```

In a second terminal:

```powershell
# Approved payment
Invoke-RestMethod -Method Post -Uri http://localhost:8084/api/payments/process `
  -ContentType 'application/json' `
  -Body '{"orderId":"order-1","customerId":"cust-001","amount":250000.00}'

# Retry the same order -> same payment comes back, no second charge
Invoke-RestMethod -Method Post -Uri http://localhost:8084/api/payments/process `
  -ContentType 'application/json' `
  -Body '{"orderId":"order-1","customerId":"cust-001","amount":250000.00}'

# Declined payment (over the limit)
Invoke-RestMethod -Method Post -Uri http://localhost:8084/api/payments/process `
  -ContentType 'application/json' `
  -Body '{"orderId":"order-2","customerId":"cust-001","amount":1250000.00}'

# Look up and refund
Invoke-RestMethod http://localhost:8084/api/payments?orderId=order-1
Invoke-RestMethod -Method Post http://localhost:8084/api/payments/1/refund
```

Docker (payment service + its own PostgreSQL):
```powershell
copy .env.example .env      # then edit the values
docker compose up -d --build
bash scripts/smoke-test.sh  # 11 checks, expect "0 failed"
```

Single container without a database (H2):
```powershell
docker build -t luxeretail/payment-service .
docker run -p 8084:8084 luxeretail/payment-service
```

## Deploying to AWS

See [DEPLOY.md](DEPLOY.md): step by step for EC2, plus how the Order Service connects.

## Configuration

| Environment variable | Local default | Cloud |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | (none, uses H2) | `cloud` |
| `DB_URL`, `DB_USERNAME` | - | PostgreSQL connection |
| `DB_PASSWORD` | - | **secret** from Key Vault / Secrets Manager |
| `PAYMENT_GATEWAY_API_KEY` | `local-dev-only-key` | **secret** from Key Vault / Secrets Manager; the service will not start without it |
| `PAYMENT_DECLINE_ABOVE` | `1000000` | optional |

No secret is stored in this repository. In the cloud the platform reads them from the vault
using the service's managed identity (Azure) or IAM task role (AWS), which only has read access
to these two secrets (least privilege).

## How this service maps to the marking rubric

| Criterion | What to show in the viva |
|---|---|
| 1. Microservice architecture | Own REST API and own `payments` table; other services only use its API. Stateless, so it scales horizontally. |
| 2. DevSecOps | `.github/workflows/payment-service.yml`: Maven build + JUnit, JaCoCo coverage, SonarQube quality gate (`sonar.qualitygate.wait=true` blocks the pipeline), Docker build, Trivy scan (fails on HIGH/CRITICAL). The Sonar step runs once the `SONAR_TOKEN` and `SONAR_HOST_URL` repository secrets exist. Deployment (OIDC, zero-downtime rollout) is still to do, once the team picks Azure or AWS. |
| 3. Security | Secrets injected from Key Vault, app refuses to start without them, API key never logged, no card data stored (PCI scope), non-root container, validated input, error responses without stack traces. Shared responsibility: the cloud provider secures hosts and the vault; we secure code, config, identities and data. |
| 4. Data and resilience | Unique `order_id` + idempotent retries; gateway call kept outside DB transactions so the pool isn't exhausted; optimistic locking stops double refunds; graceful shutdown. |
| 5. FinOps and observability | Custom metrics `luxeretail.payments{status}` and `luxeretail.payment.gateway.latency`, JVM metrics via `/actuator/prometheus`, liveness/readiness probes for auto-scaling. |
