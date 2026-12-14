# Drop the Pack: backend

Spring Boot 4.2 modular monolith on Java 21, PostgreSQL 16 with PostGIS,
Flyway, Spring Modulith (event publication registry/outbox), JWT auth and a
STOMP WebSocket for live tracking.

## Run locally

Requirements: JDK 21, Maven 3.9, PostgreSQL 16 with PostGIS 3.4 (or `docker compose up db` from the repo root).

```bash
export DTP_DB_URL=jdbc:postgresql://localhost:5432/dropthepack DTP_DB_USER=dtp DTP_DB_PASSWORD=...
export DTP_JWT_SECRET=$(openssl rand -base64 32)
export DTP_ENCRYPTION_KEY=$(openssl rand -base64 32)
export DTP_HMAC_KEY=$(openssl rand -base64 32)
mvn spring-boot:run
```

Flyway creates the schema on first start (`src/main/resources/db/migration`).
All settings are listed in [`../.env.example`](../.env.example) and mapped in
`src/main/resources/application.yml` → `shared/config/DtpProperties`.

## Modules

Each top-level package is a Spring Modulith module. Other modules may use only
its public API (the package root); everything under `internal` is private.
`ModularityTest` fails the build if a module reaches into another's internals.

| Module         | Owns |
|----------------|------|
| `shared`       | Security (JWT, roles), web errors (`ApiException`, `ErrorCode`), crypto (field encryption, HMAC, codes), geo helpers, idempotency keys, row locks, audit, after-commit hooks, outbox jobs |
| `identity`     | Phone OTP sign-in, refresh-token rotation, profile, addresses, KYC (DigiLocker via Setu, manual review) |
| `messaging`    | SMS (MSG91 / log) and push (FCM / log) gateways |
| `routing`      | Routes and places (Google / fake), polyline codec, `/api/v1/geo` |
| `media`        | Pre-signed uploads and downloads (S3 / local) |
| `partner`      | Partner onboarding, capacity, vehicles, journeys, availability, approval |
| `delivery`     | Shipments, the relay chain (legs, splitting, replacement), the open package board, handovers and codes, pricing, scheduling, returns, the receiver view, admin views |
| `payment`      | Razorpay checkout and webhooks, double-entry ledger, escrow, wallets, RazorpayX payouts, refunds |
| `tracking`     | Location pings, live broadcast over STOMP (shipments and the open board), lateness detection, public tracking API |
| `rating`       | Ratings and the reliability score |
| `notification` | In-app inbox and push for every event |
| `support`      | Incidents and operations stats |

Modules talk through **events** (`DeliveryEvents`, `PaymentEvents`, ...)
delivered by `@ApplicationModuleListener` after commit, and persisted in the
event publication table, so a crash never loses a credit, refund or
notification. Unfinished events are resubmitted every 10 minutes.

## Key design points

- **Relay chain.** A shipment's route is a sequence of segments (`seq` spaced by 100). Accepting part of a leg splits it; dropping a leg reopens it and merges open neighbours. Locks are always taken in the order shipment → partner (advisory) → segment, so concurrent accepts never deadlock and exactly one partner wins a leg (tested with 20 concurrent partners).
- **Money.** Every movement is a balanced ledger transaction. Payment is held in escrow and released per completed leg. The final leg gets the remainder, so partner shares always sum to the delivery charge. Bonuses come from platform revenue. A settle job moves leftover escrow to revenue.
- **Handovers.** 6-digit codes are stored as HMACs, expire, and lock after repeated wrong attempts. The final delivery uses an SMS OTP to the receiver. Photos and the parcel's condition are recorded at every handover.
- **Idempotency.** `Idempotency-Key` on create-shipment and accept-leg claims a row first (`INSERT … ON CONFLICT DO NOTHING`), so retries return the first result.
- **Open board.** Every new package that still needs a partner is visible to every approved partner, platform-wide, with no distance limit (`GET /partner/board`). Partners choose what they want: sort by newest, nearest or best pay, filter by speed tier or by what fits their vehicle. Urgent replacement legs sort first. New and taken legs are pushed live on `/topic/board`, so the board updates without a refresh.
- **Privacy.** Receiver contact details are visible only to the final partner while they hold the parcel, and pickup contact only after payment. Phone numbers are encrypted at rest. The public tracking page exposes no ids and only a coarse location.

## Scheduled jobs

| Job | Interval |
|-----|----------|
| Expire unmatched or unpaid shipments; boost and escalate stalled replacement legs | 1 min |
| Late detection | 1 min |
| Escrow settlement | 10 min |
| Event outbox resubmission | 10 min |
| Ping, idempotency and event-publication pruning | daily |

All jobs run under ShedLock, so several instances can run safely.

## API

REST under `/api/v1` (JSON; money in integer paise; instants in ISO-8601 UTC):

- `auth`: `otp/request`, `otp/verify`, `refresh`, `logout`
- `me`, `me/addresses`, `me/business`, `kyc`
- `shipments`: quote, declarations, CRUD, photos, publish, cancel, timeline, change partner, return quote
- `partner`: me, apply, capacity, vehicles, journeys, availability, **board** (every open package), feed (near me / along a journey), leg preview, accept, cancel, my legs, wallet, payout account, payouts
- `handovers/{id}`: code refresh, verify, condition, confirm, closing photo, OTP, deliver, receiver unavailable
- `payments`: checkout, verify, Razorpay webhook
- `tracking/pings`; public `track/{token}`, `track/{token}/rating`, `track/{token}/report`
- `ratings`, `incidents`, `notifications`, `devices`, `media`, `geo`
- `admin/*`: stats, shipments, KYC queue, partners, cancellation reviews, incidents, payouts

WebSocket: STOMP at `/ws` with `Authorization: Bearer <jwt>` in the CONNECT
frame. Subscribe to `/topic/shipments/{id}` (LOCATION, STATUS, LATE and HANDOVER
events), `/user/queue/notifications`, and, for partners, `/topic/board`
(`LEG_OPENED` and `LEG_TAKEN`, so every partner's open board stays live).

The backend serves only the API. The web app (`../frontend`, Next.js) is the
user interface, including the receiver's tracking page at `/t/{token}`. Links
the backend creates point at `DTP_WEB_APP_URL`: the receiver's SMS link
(`{web}/t/{token}`) and the DigiLocker return (`303` to
`{web}/account/kyc?status=...`). `DTP_CORS_ORIGINS` must list the web app's origin.

Errors are always `{"code": "...", "message": "...", "details": {...}}`.

## Demo data

With the backend running in offline mode, fill it with a sender, five parcels
across Kerala (all on the open board), an approved partner who has taken a leg,
and a named staff account:

```bash
python3 scripts/seed_demo.py --base http://localhost:8080
```

Then sign in on the web app with `+919800000101` (sender), `+919800000102`
(partner) or `+919999999999` (staff; list it in `DTP_ADMIN_PHONES`). The demo
OTP is shown on the sign-in screen.

## Tests

```bash
mvn test                       # uses Testcontainers (postgis/postgis:16-3.4)
DTP_TEST_DB_URL=jdbc:postgresql://localhost:5432/dropthepack_test mvn test   # or an existing database
```

- `ModularityTest`: module boundaries, and generates module diagrams.
- `RelayChainIntegrationTest`: covers:
  - the 20-partner race for one leg
  - partial accept and split
  - drop-point validation
  - feed near vs far
  - the open board shows every new package to every partner, regardless of distance
  - one leg per partner per chain
  - release and merge

`scripts/relay_smoke_test.py` drives the whole product over HTTP. Scenarios:

- **Main relay:** a 3-partner relay with a mid-leg emergency handoff to a replacement, then final OTP delivery. It checks the open board, that wallets sum to the delivery charge, ratings, the public tracking API and the KYC redirect to the web app.
- **Return:** a failed delivery that comes back to the sender.
- **Paid cancellation:** a cancellation after payment, refunded minus the fee.

Pass `--dump DIR` to save every response as JSON (handy as API examples).
