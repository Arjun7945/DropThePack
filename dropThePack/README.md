# Drop the Pack

Community relay delivery. A sender posts a parcel; people already travelling
that way each carry it for part of the route and hand it to the next person,
until the last partner delivers it to the receiver with a one-time code.

Everything runs in the browser: one Next.js web app for senders, delivery
partners, receivers and the operations team, backed by a Spring Boot API.

```
dropThePack/
├── backend/            Spring Boot 4 modular monolith (Java 21, PostgreSQL + PostGIS)
├── frontend/           Next.js 16 web app (React 19, Tailwind 4, Motion, Three.js, MapLibre)
├── docker-compose.yml  PostGIS + backend + web app (+ MinIO with --profile s3)
└── .env.example        Every setting and credential, documented
```

## Quick start (Docker)

```bash
cp .env.example .env
# Fill in the REQUIRED block. Generate each key with: openssl rand -base64 32
# Put your own phone in DTP_ADMIN_PHONES to get the operations console.
docker compose up --build
```

Open **http://localhost:3000**. The API is on http://localhost:8080
(`/actuator/health` answers `{"status":"UP"}`).

To have something to show straight away, load demo data (a sender with five
parcels on the open board, an approved partner, a staff account):

```bash
python3 backend/scripts/seed_demo.py      # needs Python 3 + requests
```

Then sign in with `+919800000101` (sender), `+919800000102` (partner) or
`+919999999999` (staff, if listed in `DTP_ADMIN_PHONES`). In offline mode the
one-time code is shown on the sign-in screen, so no SMS account is needed.

With the default provider switches the whole stack runs offline:

| Integration     | Offline mode (default)                    | Real provider            |
|-----------------|-------------------------------------------|--------------------------|
| Routes, places  | `fake`: straight-line routes, sample places | `google` (Routes, Places) |
| SMS             | `log`: OTPs in the log and shown in the app | `msg91`                 |
| Payments        | `fake`: test signature accepted            | `razorpay` (+ RazorpayX payouts) |
| Identity (KYC)  | `fake`: DigiLocker consent auto-approves   | `setu` (DigiLocker)      |
| Push            | `log` (the web app still gets live in-app alerts) | `fcm` (+ web push)  |
| Media storage   | `local`: disk, HMAC-signed URLs            | `s3` (AWS S3 or MinIO)   |
| Map tiles       | OpenFreeMap, no key needed                 | any MapLibre style URL   |

Switch each provider in `.env` once you have its credentials. Nothing secret
is hardcoded anywhere: the backend reads every value from the environment, and
the web app only takes public `NEXT_PUBLIC_*` settings plus `BACKEND_URL`.

## Run without Docker (development)

```bash
docker compose up db                      # or your own PostGIS 16

# terminal 1: API on :8080 (see backend/README.md for the variables)
cd backend && mvn spring-boot:run

# terminal 2: web app on :3000
cd frontend
cp .env.example .env.local                # defaults point at localhost:8080
npm install
npm run dev
```

See [backend/README.md](backend/README.md) and [frontend/README.md](frontend/README.md).

## Google Maps

Without keys the app runs on an offline map provider: an OpenStreetMap-based map, straight-line routes, and a search
that knows only a handful of Kerala towns. For real maps, search, roads and ETAs, use Google Maps:

1. In [Google Cloud Console](https://console.cloud.google.com/) create a project and link a billing account.
2. **APIs & Services → Library**: enable **Maps JavaScript API**, **Routes API**, **Places API (New)** and
   **Geocoding API**.
3. **APIs & Services → Credentials → Create credentials → API key**, twice:

   | Key | Application restriction | API restriction | `.env` |
   |---|---|---|---|
   | Browser | Websites: `http://localhost:3000/*` and your domain | Maps JavaScript API | `NEXT_PUBLIC_GOOGLE_MAPS_API_KEY` |
   | Server | IP addresses: your server (none while developing) | Routes, Places (New), Geocoding | `GOOGLE_MAPS_API_KEY` |

4. **Google Maps Platform → Map management → Create map ID** (type JavaScript, Vector) → `NEXT_PUBLIC_GOOGLE_MAPS_MAP_ID`.
5. Set `DTP_ROUTES_PROVIDER=google` in `.env`, then `docker compose up -d --build`. The browser key is baked in at build
   time, so the web app has to be rebuilt.

If Google refuses the browser key, the maps fall back to the keyless one and the reason is logged under `client.browser`.

**Free demo key (development).** It works for all of the above without billing, with about 100 calls a day per API; every
map opened counts as one. Use the same key in both variables. When a limit is reached the app keeps working: maps
switch to OpenStreetMap, routes become straight-line estimates marked as such, and place search asks to tap the map.
Answers are cached, a leg's road is stored when it is accepted, and legs without one are filled in every 5 minutes.
Google has no bicycle or bus routes in much of India, so those follow the road at their own usual speed.
Set a quota and a budget alert in the console: every route, search and map load is billed above the free allowance.

## Logs

Every user action can be followed end to end with one **request id** (`X-Request-Id`):

```
browser (creates the id) ─► Next.js /api/v1 proxy (logs it) ─► backend (logs it, puts it in the error body)
                                                                   └─► event listeners, outbound calls (same id)
```

| Layer | Where | What is logged |
|---|---|---|
| Backend requests | logger `http.request` | one line per request: method, path, status, duration, user id, client IP, error code |
| Backend → providers | logger `http.outbound` | Google / Razorpay / MSG91 / Setu calls: host, path, status, duration |
| Live updates | logger `ws` | socket CONNECT / SUBSCRIBE / DISCONNECT, and rejected frames |
| Scheduled jobs | logger `job` | each run gets its own request id; slow (≥ 5 s) or failed runs are logged |
| Browser | logger `client.browser` | errors only the browser sees: blocked uploads, unreachable server, 5xx, page crashes, socket failures (rate-limited) |
| Next.js server | stdout of `npm run dev` / the `frontend` container | one JSON line per proxied request; server render errors |

Only metadata is logged: never request or response bodies, headers, tokens or query strings. Token path segments
(signed media URLs, tracking links) are shown as `***`. Error responses carry `requestId`, so a user can quote it.

**Format.** Local runs print readable text with `[requestId userId]` on every line. In Docker the backend prints one
JSON object per line (Elastic Common Schema, via `LOGGING_STRUCTURED_FORMAT_CONSOLE=ecs`).

**Viewer (Grafana + Loki).**

```bash
docker compose --profile observability up -d     # Loki + Alloy + Grafana
```

Open **http://localhost:3030** (no login; bound to this machine only). The *Drop the Pack – Requests & logs*
dashboard shows requests by status, errors, slowest endpoints and browser-reported problems; paste a request id in
the box at the top to see everything that request did. Logs are kept 7 days. Alloy collects the logs of this
project's containers only, so a web app started with `npm run dev` logs to its own terminal (browser problems still
reach Grafana, through the backend).

Useful queries (Grafana → Explore → Loki):

```logql
{service="backend"} |= "<request id>"                                       # one request, every layer
{service="backend"} | json | log_logger="http.request" | http_status >= 500 # failed requests
{service="backend"} | json | log_logger="http.request" | durationMs > 1000  # slow requests
{service="backend"} | json | userId="<user uuid>"                           # one user's activity
{service="backend"} | json | log_logger="client.browser"                    # browser-side problems
```

## Development and production

`DTP_ENVIRONMENT=development` (the default) shows login codes and the receiver's delivery code on screen while
`DTP_SMS_PROVIDER=log`. With `DTP_ENVIRONMENT=production` codes are never shown, and the backend refuses to start while
routes, SMS, payment or KYC is still offline. Set `DTP_API_DOCS_ENABLED=false` there too.

**Where withdrawals go.** A partner's wallet is a ledger inside the app. With `DTP_PAYMENT_PROVIDER=fake` a withdrawal is
only marked as paid; no money moves. With `razorpay` (and `RAZORPAYX_ACCOUNT_NUMBER`) it is paid from your RazorpayX
account to the partner's UPI ID or bank account, and marked paid when RazorpayX confirms; a failed one returns to the wallet.

## How it works

1. **Sender** books a parcel: pickup and drop, items, photos, two declarations,
   and a speed tier (Quick, Medium or Normal). The route is opened as one leg.
2. **Partners** see every new parcel on the live **open board** (all of them,
   anywhere, with no distance limit) and pick the ones they want. They can
   also look near them or along a trip they've planned, and accept the whole
   leg or part of it. A partial accept splits the leg; the
   rest stays open for the next partner. Concurrent accepts are safe: exactly
   one partner wins a leg. Accepting asks when they will arrive. Partners who
   are **Available** are alerted about parcels around their live location or a
   place they chose, until they switch off or the app is silent for 8 hours.
3. When the whole route is covered, the sender pays. The money is held in
   escrow. Handovers and their codes are created, and the receiver gets an SMS
   tracking link.
4. At every **handover** the giver shows a 6-digit code. The taker enters it,
   photographs the parcel and records its condition, and both confirm. The
   sender sees who did, with their details and phone number. From the pickup on
   the sender gets two arrival times: ours (road, traffic, live location) and
   the partner's. Before it, only how long the delivery takes.
5. The **final partner** photographs the parcel at the door and enters the
   receiver's SMS OTP. Each partner's wallet is credited when their leg
   completes. Partners withdraw to UPI or a bank account.
6. **When things go wrong:** a partner can drop a leg. If they are holding the
   parcel, a replacement leg is opened from where they are, with a bonus.
   Other options: the sender can change a partner before pickup, cancel (with
   a refund minus a fee once partners are committed) or request a return.
   Anyone can report an incident. Stalled legs are boosted and escalated to
   support.

The full design is in the architecture document:
https://claude.ai/artifact/PcJhdXzN4jwpEC8hTGvgMj

## Verifying a change

```bash
# backend unit + integration tests (needs Docker for Testcontainers, or a PostGIS DB)
cd backend && mvn test

# full HTTP end-to-end against a running backend:
#   open board, main relay, replacement, return, paid cancellation
python3 backend/scripts/relay_smoke_test.py --base http://localhost:8080 --log <backend log file>

# web app: types, lint, unit tests, production build
cd frontend && npm run typecheck && npm run lint && npm test && npm run build
```
