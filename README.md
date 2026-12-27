# Tomato Live: Order Dispatch & Live Tracking Backend

Takes paid food orders, offers each ready order to the nearest free rider, and
streams the rider's position and arrival time to the customer.

One Spring Boot application with separate modules, and one PostgreSQL + PostGIS
database that holds all state. The design, the data model and the trade-offs are
in [ARCHITECTURE.md](ARCHITECTURE.md).

## Documentation

- [ARCHITECTURE.md](ARCHITECTURE.md): the system, the order life cycle, dispatch,
  the data model and the trade-offs, with diagrams.
- [docs/00-README.md](docs/00-README.md): index of the full design documents.
- [High-level design](docs/01-HLD.md), [data flow](docs/02-DFD.md),
  [low-level design](docs/03-LLD.md), [schema](docs/04-SCHEMA.md),
  [trade-offs](docs/05-TRADE-OFFS.md), [patterns](docs/06-PATTERNS.md),
  [scaling](docs/07-SCALING.md), [roadmap](docs/08-ROADMAP.md),
  [implementation rules](docs/09-IMPLEMENTATION.md).
- [Load test results](docs/simulator-results.md): the measured numbers, round by round.
- [Diagrams](docs/diagrams/): draw.io files (open with the draw.io plugin or at app.diagrams.net).

Live: https://tomato-live-b1va.onrender.com (opens the API docs). It runs on a free
host, so the first request after a quiet time can take a minute. The
[test logins](#test-logins) work there.

## Run it

Needs Java 25 and Docker.

```bash
docker run -d --name tomatolive-db -p 5432:5432 \
  -e POSTGRES_USER=tomatolive -e POSTGRES_PASSWORD=tomatolive -e POSTGRES_DB=tomatolive \
  postgis/postgis:16-3.4

EVAL_ENABLED=true PAYMENT_WEBHOOK_SECRET=<test secret from the brief> ./mvnw spring-boot:run
```

- API docs: http://localhost:8080/docs. They lead through one order in two ways: with test people, or with real accounts.
- Health: http://localhost:8080/actuator/health

The `dev` profile is active by default and has local values for all secrets.
For a real deployment set `SPRING_PROFILES_ACTIVE=prod`, so that a missing
secret stops the start instead of falling back to a public default.

## Test logins

`scripts/add-demo.sql` adds one outlet with these accounts. The password of all
three is `tomato-demo`. It is public, so use them for a demo only.

- Customer: `customer@demo.example`
- Outlet staff: `staff@demo.example`, outlet `00000000-0000-4000-8000-000000000002`
- Rider: `rider@demo.example`, id `00000000-0000-4000-8000-000000000004`

`scripts/demo.sh` takes one order from placing to delivery with them (needs
`curl`, `jq` and `openssl`):

```bash
docker exec -i tomatolive-db psql -U tomatolive -d tomatolive < scripts/add-demo.sql
PAYMENT_WEBHOOK_SECRET=<test secret from the brief> scripts/demo.sh http://localhost:8080
```

For many test people at once, with ready tokens and no passwords, set
`EVAL_ENABLED=true` and call:

```bash
curl -X POST http://localhost:8080/api/eval/actors -H 'Content-Type: application/json' \
  -d '{"riders": 5, "restaurants": 1, "customers": 2, "near": {"lat": 12.97, "lng": 77.59}, "rider_capacity": 2}'
```

## Run it against Neon

```bash
neon link && neon env pull          # writes .env.local, which git ignores
PAYMENT_WEBHOOK_SECRET=... scripts/start.sh
```

`scripts/start.sh` turns Neon's address into the form Java needs, creates the
two other secrets once, and starts without the `dev` profile. The first start
creates the tables. Settings can also be put in `.env.local`, see `.env.example`. Run the backend
in the same region as the database: every order needs several round trips.

## Run it in a container

`docker build -t tomato-live .` builds the image. It uses the `prod` profile, so
it needs all variables below, with `DATABASE_URL` in the form
`jdbc:postgresql://HOST/DATABASE?sslmode=require`. Run one instance only: live
tracking is kept in memory.

The image is sized for 512 MB and a tenth of a CPU. On a larger machine set
`JAVA_OPTIONS`, for example `-Xms1g -Xmx1g`.

`render.yaml` sets up free hosting on Render, next to a Neon database in
Virginia. A free service sleeps after 15 minutes without requests, and dispatch
sleeps with it. Requesting `/actuator/health/liveness` every 10 minutes keeps it
awake without waking the database.

## Environment variables

- `DATABASE_URL`, `DATABASE_USERNAME`, `DATABASE_PASSWORD`: JDBC URL and login. The user must be allowed to create the `postgis` extension.
- `DATABASE_POOL_SIZE`: connections, default 40.
- `DISPATCH_WORKERS`: orders dispatched at the same time, default 16. Keep it well below the pool size.
- `DISPATCH_BATCHING`: `false` stops two orders from sharing a trip. Default `true`.
- `TOKEN_SECRET`: signs login tokens, at least 32 bytes.
- `HANDOVER_SECRET`: protects delivery codes, at least 32 bytes.
- `PAYMENT_WEBHOOK_SECRET`: shared with the payment provider.
- `EVAL_ENABLED`: `true` turns on `POST /api/eval/actors`. Default `false`. Anybody can call it, so use it for tests only.
- `CLIENT_ADDRESS_HEADER`: the header in which the proxy in front puts the caller's address, `CF-Connecting-IP` on Render. Leave it out when callers connect directly.
- `SUPPORT_MODEL_URL`, `SUPPORT_MODEL_NAME`, `SUPPORT_MODEL_KEY`: the language model for support answers, see `.env.example`. Without them only fixed sentences are used. The log shows the calls, tokens and saved questions. `scripts/eval-support.sh` measures the answers.
- `ADMIN_EMAIL`, `ADMIN_PASSWORD`: creates the first admin at start.
- `SERVER_PORT`: default 8080. Without it, `PORT` is used, which many hosts set.

## Feature status

Done:

- Accounts, login, four roles, rider approval
- Orders with idempotency keys, and a state machine that refuses illegal moves
- Signed payment webhook, safe against replays
- Rider positions, offline after 60 seconds
- Dispatch to the nearest free rider, 30-second offers, no double assignment
- Live tracking and arrival time over Server-Sent Events
- Delivery confirmation with a one-time code
- Delay labels, and support answers: a language model looks the order up with tools, and fixed sentences take over when it fails
- Two orders on one route to one rider, see `scripts/demo-trip.sh`
- Rate limiting, see [Limits](#limits)
- API docs, test actors endpoint, simulator, CI

Partly done:

- Refunds: the order is marked, but no money moves, because there is no real provider.
- Arrival time: uses distance and speed, not roads. Its accuracy has not been measured.
- Delivery codes reach the customer on the live stream only, not by SMS.

Not built: surge pricing, more than one instance.

## People

- Customers and riders sign up at `/api/auth/signup/customer` and `/api/auth/signup/rider`.
- A rider belongs to an outlet and gets no offers until it approves them.
- An outlet and its first staff account are added with `scripts/add-outlet.sql`.
- `/api/auth/login` returns a token for the `Authorization: Bearer` header, valid for one hour.

## An order, step by step

1. `POST /api/orders` with an `Idempotency-Key` header. Body: `restaurant_id`, `items` (`name`, `price`, `quantity`) or `total`, and optionally `dropoff` (`lat`, `lng`). The order is PLACED. The same key with the same order returns that order again; with a different order it is refused with 422.
2. The provider calls `POST /api/payments/webhook`. Only a paid order can be accepted.
3. The outlet sets ACCEPTED, then READY, with `POST /api/orders/{id}/status`.
4. READY puts the order in a queue. A worker offers it to the nearest free rider for 30 seconds, then to the next one. The search widens from 5 to 15 km. If no rider can be found after 5 minutes, the order is cancelled and marked for a refund.
5. The rider sees it at `GET /api/riders/{id}/offers` and answers at `.../offers/{offerId}/accept` or `.../decline`.
6. The rider sets PICKED_UP. The customer receives a 6-digit code on the live stream.
7. The rider enters that code at `POST /api/orders/{id}/deliver`. The order is DELIVERED.

Orders of test customers from `/api/eval/actors` may skip the code and be set to
DELIVERED through the status endpoint.

## Live tracking

`GET /api/orders/{id}/track` is a stream of Server-Sent Events. It needs the
bearer token of the customer, the assigned rider, the outlet or an admin.

- `status`: `order_id`, `status`, `payment_status`, `rider_id`. Always sent first, then on every change.
- `position`: `rider_id`, `lat`, `lng`, `recorded_at`.
- `eta`: `seconds`, `arrives_at`.
- `handover_otp`: `otp`. Only the customer receives it. A customer who was not connected asks for a new one at `POST /api/orders/{id}/handover-otp/resend`.

The stream ends when the order is delivered or cancelled. Comment lines every
15 seconds keep a quiet connection open.

## Errors

Every error is a problem document (RFC 9457) with a stable `code`:

```json
{"title": "Conflict", "status": 409, "code": "OFFER_EXPIRED", "detail": "The time to answer this offer is over."}
```

## Limits

Too many calls are answered with 429 and a `Retry-After` header in seconds.

- Signed-in person: 600 calls at once, then 20 a second.
- Without a token: 120 calls at once from one network address, then 2 a second.
- Wrong passwords for one email: 10, then one more each minute. A correct password clears the count.
- Payment events are not limited, because each must be signed.
- A request body may have at most 256 KB, otherwise the answer is 413.

The numbers are under `rate-limit` in `application.yml`.

## How it stays correct

- **One rider per order.** Accepting is one transaction of three conditional updates: the order has no rider, the offer is open and in time, the rider has room. If one changes no row, all are undone. Unique indexes also allow one live and one accepted offer per order.
- **Late accept.** The database clock decides, inside the same update, whether or not the timer has run yet.
- **Capacity.** The count and its limit are in one row with a check constraint.
- **Restarts.** Queue, offers and deadlines are in the database, so nothing is lost.
- **Position writes.** Positions are collected in memory and written every half second in one statement, newest per rider.

## Tests

```bash
./mvnw clean verify   # needs Docker, starts its own database
```

## Simulator

Uses the public API only, and fails if an order gets two riders or a rider too many orders.

```bash
python3 -m venv .venv && .venv/bin/pip install -r simulator/requirements.txt
PAYMENT_WEBHOOK_SECRET=<test secret from the brief> .venv/bin/python simulator/simulate.py   # 100 riders, 300 orders in 2 minutes
python3 simulator/pings.py --riders 10000                                            # 2,000 positions a second
docker exec -i tomatolive-db psql -U tomatolive -d tomatolive < simulator/check.sql  # checks the database itself
```

Measured on a laptop (12 threads, backend, database and simulator together):

- 100 riders, 300 orders in 2 minutes: no double assignment, no rider over capacity. After an ignored offer the next one came 24 ms after the deadline at p99.
- 500 riders, 1,500 orders in 1 minute, with the database 10 ms away: the same, 352 ms at p99.
- Two orders on one trip, 300 orders in 2 minutes: 31 shared trips and 6% less way with 3 busy outlets, 6 trips and 1% with 10 outlets.
- Positions: 4,000 a second accepted, 9.5 ms at p99.

## Code

`src/main/java/com/tomatolive/backend`, one package per module: `accounts`,
`outlets`, `riders`, `orders`, `payments`, `location`, `dispatch`, `handover`,
`tracking`, `delays`, `support`, `eval`, `shared`. What a module offers to others
is in its top package. The rest is in `internal`, and a test enforces this.

## AI usage log

This project was built with Claude Code, an AI coding tool by Anthropic.

- **Design.** The options for each part were discussed with the AI, and the
  author chose between them. Examples: PostgreSQL with PostGIS for everything,
  payment before the outlet sees an order, a one-time code at the door, support
  answers from templates first.
- **Plan.** The AI wrote the implementation plan. The author approved it and
  decided its open questions.
- **Code.** The AI wrote the application code, the tests, the simulator, the
  scripts, the CI setup and these documents, mostly test first.
- **Measurements.** The AI ran the load tests. The numbers in this repository
  come from those runs.

Mistakes of the AI that testing found:

- It first blamed the wrong cause for slow dispatch. Thread dumps showed that
  workers waited for the same rider.
- Its first fix for that caused database errors under load. The simulator found
  them, and a test now covers the case.
- The first container image did not start, because a build setting was missing.
- On the size of a free host, the application ran out of memory under load until
  its settings were changed.
