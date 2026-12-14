# Drop the Pack

### Your route. Someone's delivery. Your extra income.

Drop the Pack is a community-powered parcel delivery platform. It connects people who need to send a package with
people who are **already travelling** that way, so nobody makes a trip just to deliver. Think "BlaBlaCar for parcels"
with a live map.

**One package. One journey. One or multiple self-selected delivery partners.**

One person does not have to cover the whole distance. A package can move through a **progressive relay**: each partner
carries it along their own part of the route and hands it to the next, until it reaches the receiver. One partner can
also take it all the way.

[Who it is for](#who-it-is-for) · [How a relay works](#how-a-relay-works) · [Sender](#the-senders-journey) ·
[Partner](#the-delivery-partners-journey) · [Trust and safety](#trust-and-safety) ·
[When plans change](#when-plans-change) · [Status](#project-status) · [Project details](#project-details) · [Run it](#run-it)

## Who it is for

| Role | What they get |
|---|---|
| **Sender** (a person, shop or online seller) | A flexible way to send a package, with every partner, handover and location in view |
| **Delivery partner** (student, commuter, traveller) | Extra income on a journey they already make, choosing their own packages |
| **Receiver** | A tracking link and a one-time code by SMS; no account needed |
| **Operations team** | A console for reviews, incidents and disputes; partners are never assigned by hand |

## How a relay works

A sender in **Palakkad** sends a package to **Thrissur**:

```mermaid
flowchart LR
    S([Sender<br/>Palakkad]) -->|Partner 1| A[Pathiripala]
    A -->|Partner 2| B[Ottapalam]
    B -->|Partner 3| C[Shornur]
    C -->|Partner 4| R([Receiver<br/>Thrissur])
```

1. The sender books the delivery, and it appears to partners.
2. Partner 1 accepts Palakkad → Pathiripala. That leg is locked, and the rest stays open from Pathiripala.
3. Partners 2, 3 and 4 take the next legs in the same way, until the chain reaches the receiver.
4. The sender pays and the delivery becomes **ACTIVE**.
5. The package changes hands at Pathiripala, Ottapalam and Shornur, each time with a code, a photo and a condition check.
6. Partner 4 takes a closing photo, enters the receiver's one-time code, and the delivery is complete.

## The sender's journey

1. **Sign up** with a mobile number and verify identity once.
2. **Describe the package:** pickup and destination on the map, weight and size, what is inside, and photos.
3. **Confirm two declarations:** nothing illegal or prohibited, and no ID proofs or critical documents.
4. **Choose a speed:**

   | Speed | Best for | Price |
   |---|---|---|
   | Quick | The fastest feasible journey | Highest |
   | Medium | A balance of time and cost | Middle |
   | Normal | Flexible timing | Lowest |

5. **Watch the chain form** and see each partner's profile, rating, score and vehicle. Ask for a different partner if
   something does not feel right.
6. **Pay once the chain is complete.** The money is held until the work is done.
7. **Follow it live** on the map, with two arrival times after pickup (the app's estimate and the partner's own) and
   the photo, condition and contact details from every handover.
8. **Rate the partners** after delivery.

## The delivery partner's journey

1. **Join:** verify identity and add a transport mode, vehicle and carrying limits.
2. **Go Available** around a live location or a chosen place, or publish a planned trip, and get alerts for matching
   packages.
3. **Choose** from the open board: the whole route or just a stretch, one package or several that fit the vehicle and
   the schedule. Nobody is forced to take a package.
4. **Accept** with an expected arrival time.
5. **Collect, carry and hand over,** following the road route on the map.
6. **Get paid:** earnings reach the in-app wallet as each leg completes, ready to withdraw to UPI or a bank account.

## Trust and safety

Custody never changes without proof:

| Stage | Code | Photo |
|---|---|---|
| Pickup | Shown by the sender, entered by the first partner | Condition at pickup |
| Every handover | Shown by the outgoing partner, entered by the incoming one | Live photo and condition check |
| Final delivery | One-time code sent to the receiver by SMS | Closing photo before the code |

Personal details are shared only with those who need them:

| Who | Sees |
|---|---|
| Sender | The whole chain: every partner, vehicle, meeting point and live position |
| Partner in the middle | The sender and the partners they meet, **not** the receiver's details |
| Final partner | The receiver's name, phone number and exact address |

Senders rate partners, and partners rate each other at handovers. Ratings, completed deliveries and cancellations feed
a reliability score that everyone can see.

## When plans change

| Situation | What happens |
|---|---|
| No partner for the next leg yet | The leg stays open and the sender sees the progress |
| A partner cancels before pickup | The leg reopens, and their score and cancellation count are updated |
| A partner cancels while carrying | They keep the package until a replacement takes it over with a code and photo; the replacement earns a bonus |
| The sender wants it back | A linked return delivery runs through the same verified handovers |
| Damage is found at a handover | The condition and photos are recorded and an incident is opened |
| The final code is wrong | The delivery cannot be closed |

## Project status

This is the **initial phase**. The journeys above work end to end in the web app. Payments, SMS and identity checks run
in test mode by default, so no account is needed to try it and no real money moves.

Planned in the product storyboard, not built yet:

- One signed user agreement covering both sending and carrying
- Automatic removal of package photos 24 hours after a delivery closes
- Bulk and repeat shipments for businesses
- Turn-by-turn navigation inside the app (today it opens Google Maps)

## Project details

| | |
|---|---|
| **Project** | Drop the Pack, an MCA project |
| **Name** | ARJUN PS |
| **Enrollment number** | 242MCAN0403 |
| **Batch** | MCA OLP OCT 2024 BATCH |

## Run it

You need Docker.

```bash
git clone https://github.com/Arjun7945/DropThePack.git
cd DropThePack
git switch dropthepack/initialPhase
cd dropThePack
cp .env.example .env        # then fill in the REQUIRED block
docker compose up --build
```

Open **http://localhost:3000**. In development the sign-in code is shown on screen.

| Part | Built with |
|---|---|
| [`dropThePack/backend`](dropThePack/backend/README.md) | Java 21, Spring Boot 4, PostgreSQL + PostGIS |
| [`dropThePack/frontend`](dropThePack/frontend/README.md) | Next.js 16, React 19, Tailwind 4, Google Maps or OpenStreetMap |
| `dropThePack/observability` | Grafana, Loki and Alloy for logs (optional) |

The [setup guide](dropThePack/README.md) covers demo data, Google Maps keys, real providers, logs, production settings
and tests.

## License

[Apache License 2.0](LICENSE)
