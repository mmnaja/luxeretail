# Deploying the Payment Service

The Payment Service runs on one EC2 host as two containers: the service on port `8084` and its own
PostgreSQL (not exposed outside the host). The Order Service is the only service that calls it.

You need about 20 minutes. Nothing in here depends on Kasun's AWS account.

## Where to run it

| Option | When | Order Service connects to |
|---|---|---|
| **A. On an existing team EC2** (recommended for now; best is the Order Service's host) | Kasun's AWS account is suspended | `http://<that EC2's private IP>:8084` |
| **B. Own EC2 in the Payment account** | Kasun's account is back | VPC `10.40.0.0/16`, public subnet `10.40.1.0/24`, region `ap-southeast-2` |

A t3.micro has 1 GB of RAM. The payment containers are capped at 512 MB + 256 MB, so on a host that
already runs another service, **add swap (step 2)**, or the build or the services can be killed.

## 1. Security group

| Inbound rule | Port | Source |
|---|---|---|
| SSH | 22 | your own IP only |
| Payment API | 8084 | where the Order Service runs (see below) |

Source for port 8084:
- Same EC2 or same VPC: the Order Service's security group, or the VPC CIDR.
- Order in its own VPC `10.30.0.0/16`, connected by VPC peering: `10.30.0.0/16`.
- Order calls over the public IP: the Order EC2's public IP as `x.x.x.x/32`.

Do **not** open 8084 to `0.0.0.0/0`: the refund endpoint has no login.

## 2. Prepare the host (Amazon Linux 2023)

Skip what the host already has (Docker is already installed if inventory or another service runs there).

```bash
sudo dnf install -y docker git
sudo systemctl enable --now docker
sudo usermod -aG docker ec2-user        # then log out and back in

# Docker Compose and Buildx plugins
sudo mkdir -p /usr/local/lib/docker/cli-plugins
sudo curl -SL https://github.com/docker/compose/releases/latest/download/docker-compose-linux-x86_64 \
  -o /usr/local/lib/docker/cli-plugins/docker-compose
sudo curl -SL https://github.com/docker/buildx/releases/download/v0.19.3/buildx-v0.19.3.linux-amd64 \
  -o /usr/local/lib/docker/cli-plugins/docker-buildx
sudo chmod +x /usr/local/lib/docker/cli-plugins/*

# 2 GB swap (needed on t3.micro when sharing the host)
sudo fallocate -l 2G /swapfile && sudo chmod 600 /swapfile
sudo mkswap /swapfile && sudo swapon /swapfile
echo '/swapfile swap swap defaults 0 0' | sudo tee -a /etc/fstab
```

## 3. Start it

```bash
git clone https://github.com/mmnaja/luxeretail.git     # or: cd luxeretail && git pull
cd luxeretail/payment_service
cp .env.example .env
nano .env        # set DB_PASSWORD and PAYMENT_GATEWAY_API_KEY to any random strings
docker compose up -d --build                     # first build takes a few minutes
docker compose logs -f payment-service           # wait for "Started PaymentServiceApplication", then Ctrl+C
```

## 4. Check it

On the payment host:

```bash
bash scripts/smoke-test.sh
```

Expect `11 passed, 0 failed`. Then **from the Order Service host**, check the network path:

```bash
curl http://<payment-ip>:8084/actuator/health      # expect {"status":"UP"}
# or run the full check from there:
bash scripts/smoke-test.sh http://<payment-ip>:8084
```

If this hangs, the problem is the network (security group, peering routes), not the service.

## 5. Connect the Order Service

Start the Order Service with:

```
SERVICES_PAYMENT_BASE_URL=http://<payment-ip>:8084
```

Use the payment host's **private IP**, even when both run on the same EC2. Inside a container,
`localhost` means that container itself, so the default `http://localhost:8084` does not reach payment.

## 6. Test a real checkout

```bash
# Small order: expect status CONFIRMED
curl -X POST http://<order-ip>:8083/api/orders -H 'Content-Type: application/json' \
  -d '{"customerId": 5, "items": [{"productId": 1, "quantity": 1}]}'

# See the payment the Order Service created (use the order id from the response above)
curl "http://<payment-ip>:8084/api/payments?orderId=<order-id>"

# Order totalling more than 1,000,000: expect PAYMENT_FAILED, and inventory stock released
curl -X POST http://<order-ip>:8083/api/orders -H 'Content-Type: application/json' \
  -d '{"customerId": 5, "items": [{"productId": 1, "quantity": 50}]}'
```

## Troubleshooting

| Symptom | Cause and fix |
|---|---|
| Every order ends `PAYMENT_FAILED` | Order Service can't reach payment: check `SERVICES_PAYMENT_BASE_URL` and step 4 from the order host. |
| `curl` to 8084 hangs | Security group or VPC peering route missing (step 1). |
| `connection refused` | Container not running: `docker compose ps`, `docker compose logs payment-service`. |
| `APPLICATION FAILED TO START` ... `apiKey` | `PAYMENT_GATEWAY_API_KEY` missing in `.env`. |
| Container restarts, `exit 137` | Out of memory: add swap (step 2). |
| `DB_PASSWORD must be set` | Run compose from the `payment_service` folder, where `.env` is. |

Stop: `docker compose down` (data is kept). Wipe the data too: `docker compose down -v`.
