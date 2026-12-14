# NARAYAN TRAVELS — Online Bus Booking Platform

A full-stack bus booking application for routes across Bihar. The Spring Boot backend handles
route discovery, schedule management, seat availability, and seat booking with strong
double-booking protection. The bundled vanilla-JS frontend gives customers a guided booking
flow and gives admins a management dashboard.

Live: [`https://narayantravels.duckdns.org`](https://narayantravels.duckdns.org)

---

## Table of Contents
- [Features](#features)
- [Tech Stack](#tech-stack)
- [Run Locally](#run-locally)
- [Environment Variables](#environment-variables)
- [Frontend](#frontend)
- [Authentication](#authentication)
- [API Reference](#api-reference)
  - [Auth APIs](#auth-apis)
  - [Public APIs](#public-apis)
  - [Booking APIs](#booking-apis)
  - [Guest Booking & Ticket APIs](#guest-booking--ticket-apis)
  - [Tourism & Marriage APIs](#tourism--marriage-apis)
  - [Review APIs](#review-apis)
  - [Admin APIs](#admin-apis)
- [Sample Payloads](#sample-payloads)
- [Fare Policy](#fare-policy)
- [Double-booking Prevention](#double-booking-prevention)
- [Guest Checkout & PNR](#guest-checkout--pnr)
- [Observability](#observability)
- [API Docs (Swagger)](#api-docs-swagger)
- [Testing](#testing)
- [Deployment](#deployment)

---

## Features

- **Search & book bus seats** — search by route + date, pick seats on a bus-style seat map,
  and book with a single payment-on-board or online-payment flow.
- **Real-time seat availability** — the seat map polls for updates so two customers can't grab
  the same seat. Seats are locked while a booking is in progress and released automatically on
  expiry or cancellation.
- **Online & pay-on-board payments** — pay-on-board confirms instantly; online payment goes
  through a lock → checkout → verify cycle (mock gateway locally, pluggable for Razorpay/Stripe).
- **Booking history & cancellation** — customers view their bookings with status filters and
  pagination, and can cancel to release seats.
- **Tourism circuit inquiries** — request a private bus for Bihar tourism circuits (Bodh Gaya,
  Rajgir, Nalanda, Vaishali, Pawapuri) with an automatic fare estimate.
- **Marriage / wedding bus inquiries** — submit a wedding-season booking request with a fare
  range estimate (seasonal months and distance caps enforced).
- **Verified-traveller route reviews** — customers can rate and review routes they actually
  travelled; reviews surface as homepage highlights and per-route summaries.
- **Google Sign-In** — log in with a Google account (ID-token and OAuth redirect flows) in
  addition to email/password.
- **Welcome email** — new customers receive a branded HTML welcome email on registration.
- **Admin dashboard** — manage routes, buses, schedules (incl. bulk creation) and seat
  inventory; view bookings, metrics, daily trends, and tourism/marriage inquiries.

---

## Tech Stack
- Java 17
- Spring Boot (Web, Security, Data JPA, Mail, OAuth2 Client)
- Spring Data JPA / Hibernate
- PostgreSQL (hosted on Supabase)
- JWT-based stateless auth
- springdoc-openapi (Swagger UI)
- Vanilla HTML/CSS/JS frontend (served by Spring Boot)

---

## Run Locally

Create `.env` from the template and fill in your values:

```bash
cp .env.example .env
```

Then start the app with the helper script (loads `.env` and runs the dev profile):

```bash
./run-local.sh
```

Production-style run:

```bash
./run-prod.sh
```

Or run directly via Maven once environment variables are set:

```bash
./mvnw spring-boot:run
```

The app starts on `http://localhost:8080` and serves both the API and the frontend.

### Manual environment setup (optional)

```bash
export DB_URL='jdbc:postgresql://<host>:5432/postgres?sslmode=require'
export DB_USERNAME='<supabase_user>'
export DB_PASSWORD='<supabase_password>'
export JWT_SECRET='<long_random_secret_or_base64_key>'
export APP_ADMIN_EMAIL='admin@narayantravels.com'
export APP_ADMIN_PASSWORD='ChangeMe123!'
export APP_PAYMENT_GATEWAY='MOCK'
export APP_FRONTEND_ALLOWED_ORIGINS='https://narayantravels.duckdns.org'
```

---

## Environment Variables

| Variable | Default | Purpose |
| --- | --- | --- |
| `DB_URL` | — | JDBC URL for PostgreSQL (Supabase). |
| `DB_USERNAME` / `DB_PASSWORD` | — | Database credentials. |
| `JWT_SECRET` | — | Secret/base64 key used to sign JWTs. |
| `JWT_EXPIRATION_MS` | `86400000` | JWT lifetime in milliseconds (24h). |
| `APP_ADMIN_EMAIL` / `APP_ADMIN_PASSWORD` | — | Seed admin credentials (first-admin bootstrap). |
| `APP_PAYMENT_GATEWAY` | `MOCK` | Active payment gateway (`MOCK`, `RAZORPAY`, `STRIPE`). |
| `APP_FRONTEND_ALLOWED_ORIGINS` | `http://localhost:8080,http://127.0.0.1:8080` | CORS allow-list. |
| `APP_FRONTEND_API_BASE_URL` | _(empty = same origin)_ | API base URL injected into the frontend via `/config.js`. |
| `APP_BOOKING_LOCK_MINUTES` | `5` | How long a seat lock is held before expiry. |
| `APP_BOOKING_LOCK_CLEANUP_MS` | `60000` | Interval for the expired-lock cleanup job. |
| `APP_BOOKING_LOCK_CLEANUP_INITIAL_DELAY_MS` | `30000` | Delay before the cleanup job first runs. |
| `GOOGLE_CLIENT_ID` / `GOOGLE_CLIENT_SECRET` | — | Google OAuth credentials (enables Google Sign-In). |
| `MAIL_ENABLED` | `false` | Master switch for outbound email (welcome email). |
| `MAIL_HOST` / `MAIL_PORT` | `smtp.gmail.com` / `587` | SMTP server. |
| `MAIL_USERNAME` / `MAIL_PASSWORD` | — | SMTP credentials. |
| `MAIL_FROM` | `Narayan Travels <noreply@narayantravels.in>` | "From" address for emails. |
| `APP_SITE_URL` | `https://narayantravels.duckdns.org` | Public site URL used in email links. |

See [`.env.example`](.env.example) for the full template.

---

## Frontend

The frontend is plain HTML/CSS/JS served directly by Spring Boot from
`src/main/resources/static`. Runtime configuration (API base URL, Google client ID, optional
local-admin hint) is injected at request time by the `/config.js` endpoint, so no rebuild is
needed to point the frontend at a different backend.

| Page | Purpose |
| --- | --- |
| `index.html` | Home/search, guided booking flow, tourism & marriage sections, review highlights. |
| `results.html` | Bus list rendered from schedule search results. |
| `login.html` | Email/password login & registration, plus Google Sign-In. |
| `admin.html` | Admin dashboard (routes, buses, schedules, bookings, metrics, inquiries). |
| `routes-guide.html` | Routes & fares reference guide. |
| `experience.html` | Travel experience / brand page. |
| `help-center.html` | Customer help & FAQ. |

The customer booking flow moves through: **search → bus list → seat selection (live polling) →
payment (pay-on-board or online) → confirmation**, followed by a booking-history view with
status filtering, pagination, and cancel.

For separate frontend hosting on S3 or Vercel, export the static bundle with
`./deploy/frontend/export-static-site.sh`.

---

## Authentication

Three sign-in paths are supported, all issuing the same JWT:

1. **Email / password** — `POST /api/auth/register` and `POST /api/auth/login`.
2. **Google ID token** — the frontend obtains a Google credential and posts it to
   `POST /api/auth/google`, which verifies it and returns a JWT.
3. **Google OAuth redirect** — `GET /oauth2/authorization/google` starts the server-side
   OAuth flow; on success the user is redirected back to the frontend.

Roles are `ADMIN` and `CUSTOMER`. The **first admin** is created via a one-time bootstrap:
check `GET /api/auth/admin-setup-status`, then `POST /api/auth/setup-first-admin` (or seed via
`APP_ADMIN_EMAIL` / `APP_ADMIN_PASSWORD`).

Use the JWT as a bearer token: `Authorization: Bearer <token>`.

---

## API Reference

Access rules:
- `/api/admin/**` requires an **ADMIN** JWT.
- `/api/bookings/**` and `/api/my-bookings/**` require an **ADMIN** or **CUSTOMER** JWT.
- `POST /api/reviews` requires any authenticated user.
- Everything below under *Public APIs*, *Auth APIs*, and the inquiry submission endpoints are
  public.

### Auth APIs
- `POST /api/auth/register` — customer signup (sends welcome email when mail is enabled).
- `POST /api/auth/login` — admin/customer login.
- `POST /api/auth/google` — login/signup with a Google ID-token credential.
- `GET /api/auth/admin-setup-status` — whether a first admin still needs to be created.
- `POST /api/auth/setup-first-admin` — create the first admin account.
- `POST /api/auth/forgot-password` — generate a password reset token.
- `POST /api/auth/reset-password` — set a new password using a reset token.

### Public APIs
- `GET /api/routes` — active routes.
- `GET /api/routes/tourism` — dedicated Bihar tourism routes.
- `GET /api/buses` — active buses.
- `GET /api/schedules?date=YYYY-MM-DD&source=Patna&destination=Gaya` — search schedules.
- `GET /api/schedules/{scheduleId}/seats` — seat map / availability for a schedule.

### Booking APIs
- `POST /api/bookings` — create a booking (pay-on-board).
- `POST /api/bookings/locks` — temporarily lock seats.
- `POST /api/bookings/locks/{bookingId}/payments/checkout` — create a payment session for a locked ONLINE booking.
- `POST /api/bookings/locks/{bookingId}/payments/verify` — mark payment as paid and finalize the booking.
- `POST /api/bookings/locks/{bookingId}/confirm` — confirm locked seats.
- `DELETE /api/bookings/locks/{bookingId}` — release a lock.
- `GET /api/my-bookings` — current user's bookings.
- `GET /api/my-bookings/paged?status=CANCELLED&page=0&size=10` — paged own bookings.
- `GET /api/bookings/{bookingId}` — single booking detail.
- `DELETE /api/bookings/{bookingId}` — cancel a booking (owner or admin); releases seats.

Notes:
- Legacy `status=CONFIRMED` filters are normalized to `BOOKED` for backward compatibility.
- Payment lifecycle: `paymentStatus` ∈ {`PENDING`, `PAID`}, `paymentGateway` ∈ {`MOCK`, `RAZORPAY`, `STRIPE`}.
- For `paymentMode=ONLINE`, a direct `POST /api/bookings` is rejected — use the lock → checkout → verify flow.

### Guest Booking & Ticket APIs
No login needed. Details in [Guest Checkout & PNR](#guest-checkout--pnr).
- `POST /api/guest/bookings/locks` — hold seats as a guest; returns `201 {booking, guestToken}`.
- `POST /api/guest/bookings/locks/{bookingId}/payments/checkout` — header `X-Guest-Token`.
- `POST /api/guest/bookings/locks/{bookingId}/payments/verify` — header `X-Guest-Token`; confirms and assigns a PNR.
- `DELETE /api/guest/bookings/locks/{bookingId}` — header `X-Guest-Token`; releases the held seats.
- `POST /api/tickets/lookup` — body `{pnr, phone}`; returns the ticket.
- `POST /api/tickets/cancel` — body `{pnr, phone}`; cancels it and frees the seats.

### Tourism & Marriage APIs
- `POST /api/tourism/inquiries` — submit a tourism circuit inquiry (public). Circuit must be one
  of: Bodh Gaya, Rajgir, Nalanda, Vaishali, Pawapuri. Group size ≤ 36; fare estimated at Rs 5/km.
- `POST /api/marriage/inquiries` — submit a wedding-bus inquiry (public). Distance ≤ 175 km;
  wedding date must fall in Mar–Jun or Oct–Dec; fare estimated as a range (Rs 180–250/km).
- `GET /api/admin/tourism/inquiries` — list tourism inquiries (admin).
- `GET /api/admin/marriage/inquiries` — list marriage inquiries (admin).

Inquiries are stored with a `status` (default `PENDING`) for follow-up by staff.

### Review APIs
- `GET /api/reviews/highlights?limit=6` — latest review highlights for the homepage.
- `GET /api/reviews/summary?routeIds=1,2,3` — average rating + count per route.
- `GET /api/reviews/route/{routeId}?limit=4` — rating summary + recent reviews for one route.
- `POST /api/reviews` — create/update a review (authenticated). Only the booking owner may
  review, only `BOOKED` bookings qualify, and only after the travel date has passed.

### Admin APIs
All require an `ADMIN` JWT.

- Routes: `GET /api/admin/routes?activeOnly=true`, `POST /api/admin/routes`,
  `PUT /api/admin/routes/{routeId}`, `DELETE /api/admin/routes/{routeId}` (soft deactivate).
- Buses: `GET /api/admin/buses?activeOnly=true`, `POST /api/admin/buses`,
  `PUT /api/admin/buses/{busId}`, `DELETE /api/admin/buses/{busId}` (soft deactivate).
- Seats: `POST /api/admin/seats/generate` — sync seat inventory for active buses.
- Schedules: `GET /api/admin/schedules?activeOnly=true`, `POST /api/admin/schedules`,
  `POST /api/admin/schedules/bulk` (create many at once),
  `PUT /api/admin/schedules/{scheduleId}`, `DELETE /api/admin/schedules/{scheduleId}` (soft deactivate).
- Bookings: `GET /api/admin/bookings`, `GET /api/admin/bookings/paged?status=BOOKED&page=0&size=10`.
- Metrics: `GET /api/admin/metrics`, `GET /api/admin/metrics/trends?fromDate=YYYY-MM-DD&toDate=YYYY-MM-DD`.
- Inquiries: `GET /api/admin/tourism/inquiries`, `GET /api/admin/marriage/inquiries`.

---

## Sample Payloads

Create route:

```json
{
  "source": "Patna",
  "destination": "Gaya",
  "distanceKm": 110
}
```

Create bus:

```json
{
  "busNumber": "BR01-NT-001",
  "busType": "NON_AC",
  "totalSeats": 40
}
```

Create schedule:

```json
{
  "routeId": 1,
  "busId": 1,
  "travelDate": "2026-03-06",
  "departureTime": "08:00:00",
  "arrivalTime": "11:00:00"
}
```

Book seats (multi-seat, pay-on-board):

```json
{
  "tripScheduleId": 1,
  "seatNumbers": [5, 6],
  "passengerName": "Ankit Kumar",
  "passengerPhone": "9876543210",
  "paymentMode": "PAY_ON_BOARD"
}
```

Single-seat booking is still supported using `seatNumber`.

Lock seats for online payment:

```json
{
  "tripScheduleId": 1,
  "seatNumbers": [7, 8],
  "passengerName": "Ankit Kumar",
  "passengerPhone": "9876543210",
  "paymentMode": "ONLINE"
}
```

Checkout locked online booking (empty body):

```json
{}
```

Verify payment and finalize booking:

```json
{
  "paymentSessionId": "pay_1234567890",
  "paymentId": "mock-payment-123"
}
```

Register customer:

```json
{
  "name": "Ankit Kumar",
  "email": "ankit@example.com",
  "password": "Secret123"
}
```

Login:

```json
{
  "email": "ankit@example.com",
  "password": "Secret123"
}
```

Google login (ID token from Google Identity Services):

```json
{
  "credential": "<google-id-token>"
}
```

Forgot / reset password:

```json
{ "email": "ankit@example.com" }
```
```json
{ "token": "<reset-token>", "newPassword": "NewSecret123" }
```

Tourism inquiry:

```json
{
  "contactName": "Ankit Kumar",
  "contactPhone": "9876543210",
  "circuit": "Bodh Gaya",
  "travelDate": "2026-07-15",
  "groupSize": 20,
  "message": "Family pilgrimage trip"
}
```

Marriage inquiry:

```json
{
  "contactName": "Ankit Kumar",
  "contactPhone": "9876543210",
  "pickupLocation": "Patna",
  "dropLocation": "Nalanda",
  "distanceKm": 95,
  "weddingDate": "2026-11-20",
  "message": "Baraat bus, 11 AM pickup"
}
```

Create / update a review:

```json
{
  "bookingId": 42,
  "rating": 5,
  "title": "Smooth ride to Gaya",
  "comment": "Clean bus, on time, comfortable seats. Highly recommended."
}
```

---

## Fare Policy

Schedule fares are calculated automatically from route distance and bus type:

| Type | Rate |
| --- | --- |
| Regular AC | Rs 3 / km |
| Regular non-AC | Rs 2.5 / km |
| Tourism route | Rs 5 / km |

Inquiry estimates:
- **Tourism inquiry:** Rs 5 / km (fixed circuit distances).
- **Marriage inquiry:** Rs 180–250 / km (returned as a min–max range).

---

## Double-booking Prevention
- Pessimistic lock on the `TripSchedule` row during booking/lock operations.
- Seat-level conflict checks across both `LOCKED` and `BOOKED` bookings.
- Configurable lock timeout (`APP_BOOKING_LOCK_MINUTES`, default `5`).
- Background cleanup of expired locks (`APP_BOOKING_LOCK_CLEANUP_MS`, default `60000`).
- Conflict response (`409`) if any requested seat is already locked or booked.
- Seats released on lock expiry, via the lock-release endpoint, or on booking cancellation.
- Guest bookings go through the same code path (`BookingService.newBookingForSeats`), so they
  get the same row lock and seat checks.

---

## Guest Checkout & PNR

**Booking without an account.** A guest gives a 10-digit Indian mobile number (checked on the
server by `PhoneNumbers`), an optional email, and name, age and gender for each passenger
(at most 6 seats). Guests always pay online: lock → checkout → verify, the same steps and
checks as a signed-in customer.

**Guest token.** The lock response carries a random 256-bit `guestToken`. It stands in for the
login on the checkout, verify and release calls (`X-Guest-Token` header). Only its SHA-256 is
stored (`bookings.guest_token_hash`), it is compared in constant time, and it is cleared once
the booking is confirmed. A missing booking, someone else's booking and a wrong token all
return the same `404`.

**PNR.** Every booking gets a PNR when it is confirmed (online or pay on board, guest or
signed in): `NT` + 8 characters from `ABCDEFGHJKLMNPQRSTUVWXYZ23456789` (no 0/O/1/I),
generated with `SecureRandom`. `bookings.pnr` has a unique constraint and the generator
retries up to 5 times on a collision. Bookings made before this change have no PNR.

**Find / cancel a ticket** (`/ticket.html`). PNR + the mobile number used to book.
A wrong PNR and a wrong phone return the same `404` ("No booking matches this PNR and mobile
number"), so the endpoint does not reveal which PNRs exist. Both values go in a POST body to
keep them out of URLs and access logs.

**Rate limits (per IP, in memory).** `PublicEndpointRateLimiter`, sliding window:

| Endpoint | Limit |
|---|---|
| `POST /api/tickets/lookup` | 10 per 10 minutes |
| `POST /api/tickets/cancel` | 5 per hour |
| `POST /api/guest/bookings/locks` | 10 per hour |

Over the limit the API returns `429` with `Retry-After`. The counters live in memory, so they
reset on restart and are per instance (fine for the single EC2 instance; several instances
would need a shared store such as Redis).

> **Known limitation: no OTP.** Knowing a PNR and its mobile number is enough to view **and
> cancel** that ticket; the phone is not verified with a one-time code. Anyone who has seen a
> ticket (a screenshot, a shared message) together with the phone number can cancel it.
> The rate limits stop guessing, not that. The fix is to send an OTP to the booking's phone
> before a cancel, which needs an SMS provider; until then, treat the PNR like a password.

---

## Observability
- Health (public): `GET /actuator/health`
- Readiness (public): `GET /actuator/health/readiness`
- App info (public): `GET /actuator/info`
- Metrics (admin JWT): `GET /actuator/metrics`
- Prometheus scrape (admin JWT): `GET /actuator/prometheus`

All responses include an `X-Request-Id` header. Send your own `X-Request-Id` in request headers
to propagate it end-to-end.

---

## API Docs (Swagger)
- Swagger UI: `http://localhost:8080/swagger-ui/index.html`
- OpenAPI JSON: `http://localhost:8080/v3/api-docs`

Get a JWT from `/api/auth/login` (or `/api/auth/register`), click **Authorize** in Swagger UI,
and paste: `Bearer <token>`.

---

## Testing

```bash
./mvnw test
```

The integration suite covers:
- customer booking flow
- seat locking and release
- online payment checkout/verify flow
- cancellation flow
- admin CRUD and metrics endpoints
- readiness probe verification

---

## Deployment
- Step-by-step deployment guide: [`DEPLOYMENT_STEPS.md`](DEPLOYMENT_STEPS.md)
- Deployment reference: [`deploy/README.md`](deploy/README.md)
- EC2 backend helper: `deploy/aws/ec2/publish-backend.sh`
- HTTPS / nginx setup: `deploy/aws/ec2/enable-https.sh`, `deploy/aws/nginx/narayan-travels.conf`
- Frontend export helper: `deploy/frontend/export-static-site.sh`
- Production profile: `src/main/resources/application-prod.properties`
