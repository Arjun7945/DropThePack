# Drop the Pack: web app

The whole product in the browser: the landing page, senders, delivery partners,
the receiver's tracking page and the operations console. Built with Next.js 16
(App Router, Turbopack, Cache Components), React 19 and TypeScript.

| Concern | Library |
|---|---|
| Styling | Tailwind CSS 4, design tokens in `src/app/globals.css` (light and dark) |
| Animation | Motion (`motion/react`): scroll-linked story, shared-layout tabs, springs, 3D tilt, magnetic buttons |
| Smooth scroll | Lenis (landing page) |
| 3D | three.js via React Three Fiber + drei (animated parcel in the hero) |
| Maps | MapLibre GL with OpenFreeMap tiles (no key), animated parcel along routes |
| Data | TanStack Query (cache, polling, invalidation) and a small Zustand session store |
| Live updates | STOMP over WebSocket (`@stomp/stompjs`) |
| UI primitives | Radix UI (dialogs), lucide icons, sonner toasts, canvas-confetti |
| Web push (optional) | Firebase Cloud Messaging |
| Tests | Vitest + Testing Library (jsdom) |

## Run

Requirements: Node 22+, and the backend on `http://localhost:8080`.

```bash
cp .env.example .env.local     # every value is optional; defaults suit local dev
npm install
npm run dev                    # http://localhost:3000
```

Sign in with any Indian mobile number. In the backend's offline mode
(`DTP_SMS_PROVIDER=log`) the one-time code appears on the sign-in screen as a
chip you can tap. `python3 ../backend/scripts/seed_demo.py` adds demo parcels
and accounts.

| Script | What it does |
|---|---|
| `npm run dev` | Dev server with Turbopack |
| `npm run build` / `npm start` | Production build (standalone output) and server |
| `npm run typecheck` | `tsc --noEmit` |
| `npm run lint` | ESLint (Next.js + React hooks rules) |
| `npm test` | Unit tests |

`predev` and `prebuild` copy MapLibre's web worker into `public/`
(`scripts/copy-map-worker.mjs`), because bundlers don't emit it.

## Configuration

All settings are in [`.env.example`](.env.example). None is secret.

- `BACKEND_URL`: where the API is, read **at run time** by the server-side proxy.
- `NEXT_PUBLIC_WS_URL`: the backend's WebSocket as the browser sees it (baked in at build time).
- `NEXT_PUBLIC_MAP_STYLE_URL(_DARK)`: optional MapLibre styles; OpenFreeMap by default.
- `NEXT_PUBLIC_FIREBASE_*`: optional web push. Without them, notifications still arrive live in the open tab.

## How it talks to the backend

- **REST** goes to `/api/v1/*` on the web app's own origin. The route handler
  `src/app/api/v1/[...path]/route.ts` forwards it to `BACKEND_URL`, so the
  browser never needs CORS for the API and the backend address can change
  without a rebuild.
- **Session**: the short-lived access token stays in memory; the refresh token
  is kept in `localStorage` so a reload restores the session. Refresh is
  single-flight and happens just before expiry or after a `401`
  (`src/lib/api/http.ts`).
- **Live**: one STOMP connection per tab (`src/lib/realtime`), re-subscribing
  after reconnects. Shipment pages follow `/topic/shipments/{id}`, partners
  follow `/topic/board`, and everyone gets `/user/queue/notifications` as toasts.
- **Photos** upload straight to storage with pre-signed URLs, shrunk in the
  browser first (`src/lib/media/upload.ts`).
- **Payments** use Razorpay Checkout, or the backend's fake provider offline
  (`src/lib/payments/checkout.ts`).

## Layout

```
src/
├── app/                      routes (App Router)
│   ├── page.tsx              landing page
│   ├── login/                phone + OTP sign-in
│   ├── t/[token]/            receiver's public tracking page (no sign-in)
│   ├── (app)/                signed-in area with the app shell
│   │   ├── dashboard/  send/  send/new/  send/[id]/
│   │   ├── deliver/          partner hub, board/, nearby/, legs/[id]/, my-legs/, journeys/, garage/
│   │   ├── handover/[id]/    code, condition and photo at each change of hands; final OTP delivery
│   │   ├── wallet/  inbox/  account/  account/kyc/
│   │   └── admin/            operations console, shipments/, shipments/[id]/
│   ├── api/v1/[...path]/     proxy to the backend
│   └── firebase-messaging-sw.js/   push service worker (only when Firebase is set)
├── features/                 screens and their parts, one folder per area
├── components/               ui/ (design system), motion/, map/, shell/, landing/, brand/
├── lib/                      api client and types, session, realtime, geo, formatting, validators
└── hooks/
```

Pages that depend on the browser (session, location, live updates) render
inside `<Suspense>` with skeletons, so the server sends the layout instantly
and the rest streams in.

## Features

- **Landing page**: 3D parcel hero, scroll-driven relay story, live board
  showcase, bento feature grid with tilt cards, animated counters, marquees.
- **Senders**: 4-step booking wizard (places on a map, items and photos, speed
  tier with live quote, declarations), live map tracking, the relay chain,
  pickup code, pay, cancel, return, change partner, rate, report.
- **Open board**: every new parcel on the platform, visible to every approved
  partner. Filter by tier or by what fits your vehicle; sort by newest, nearest
  or pay; grid or map view. New parcels slide in live; taken ones disappear.
- **Partners**: onboarding (KYC, capacity, vehicle), availability, near-me feed,
  planned trips, leg preview with whole or partial drop, my legs with live
  location sharing, cancel with replacement, wallet and payouts.
- **Handovers**: animated code display for the giver; code entry, condition and
  photos for the taker; photo + receiver OTP for the final delivery.
- **Receiver**: progress, approximate live location, delivery photo, rating, report.
- **Operations**: stats, shipments by status, parcel lookup, review queues for
  KYC, partners and vehicles, emergency cancellations, incidents and payouts.
- Light and dark themes, responsive from phones to wide screens, and reduced
  motion respected throughout.

## Docker

`Dockerfile` builds the standalone server (Node 22 Alpine, non-root). The root
`docker-compose.yml` builds it with the `NEXT_PUBLIC_*` values from `.env` and
runs it on port 3000 with `BACKEND_URL=http://backend:8080`.
