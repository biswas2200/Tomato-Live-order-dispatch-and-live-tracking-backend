# Architecture

One Spring Boot application, divided into modules, and one PostgreSQL + PostGIS
database that holds all lasting state. There is no Redis and no message broker.

- [The system](#the-system)
- [An order's life](#an-orders-life)
- [How dispatch works](#how-dispatch-works)
- [Data model](#data-model)
- [Trade-offs](#trade-offs)
- [Known limits](#known-limits)

Full design documents: [docs index](docs/00-README.md). Diagrams in
[docs/diagrams](docs/diagrams/): high-level architecture, data flow, dispatch flow,
schema, system flow and the handover OTP flow.

## The system

```mermaid
flowchart LR
    customer([Customer])
    staff([Outlet staff])
    rider([Rider])
    provider([Payment provider])

    subgraph app [Spring Boot application]
        api[REST API]
        stream[Live stream, SSE]
        orders[Orders and state machine]
        buffer[Ping buffer, in memory]
        workers[Dispatch workers]
        timer[Offer timer]
    end

    db[(PostgreSQL + PostGIS)]

    customer -->|places order| api
    staff -->|accepted, ready| api
    rider -->|answers offers| api
    provider -->|signed webhook| api
    rider -->|position| buffer
    api --> orders
    orders --> db
    buffer -->|one batch every 0.5 s| db
    db -->|queued orders, nearest riders| workers
    workers -->|offers| db
    db -->|offers out of time| timer
    timer -->|queues the order again| db
    orders -->|status| stream
    buffer -->|position, ETA| stream
    stream --> customer
```

Dispatch never runs inside a request. Setting an order to READY only adds a row
to a queue table. Workers on background threads do the rest.

The modules are packages of `com.tomatolive.backend`:

- `accounts`: signup, login, tokens
- `outlets`, `riders`: who works where, rider approval and capacity
- `orders`: creation, reading, the state machine
- `payments`: the signed webhook
- `location`: rider positions
- `dispatch`: queue, choice of rider, offers, timer
- `handover`: the delivery code
- `tracking`: live stream and arrival time
- `delays`, `support`: delay labels, answers to customer questions
- `eval`: test people for the automated grader, behind a flag
- `shared`: security and errors

A module offers its top package to others and hides the rest in `internal`.
Modules react to each other through events inside the application, for example
`OrderReady`. A listener that must succeed together with the change runs in the
same transaction. Wake-ups and stream messages are sent after the commit. Spring
Modulith and ArchUnit tests fail the build when a rule is broken.

## An order's life

```mermaid
stateDiagram-v2
    [*] --> PLACED: customer orders
    PLACED --> ACCEPTED: outlet, only when paid
    ACCEPTED --> READY: outlet
    READY --> PICKED_UP: assigned rider
    PICKED_UP --> DELIVERED: delivery code
    PLACED --> CANCELLED
    ACCEPTED --> CANCELLED
    READY --> CANCELLED: admin, or no rider found
    PICKED_UP --> CANCELLED: admin
    DELIVERED --> [*]
    CANCELLED --> [*]
```

The customer or the outlet can cancel until the food is READY. After that only an
admin can, with a reason. Orders of the grader's test customers may be set to
DELIVERED without the code.

Payment is a separate field: PENDING, PAID, FAILED or REFUND_PENDING. Every
change is a conditional update, so two requests cannot both make the same move.

## How dispatch works

```mermaid
sequenceDiagram
    participant O as Outlet
    participant DB as Database
    participant W as Worker
    participant R as Rider
    participant T as Offer timer

    O->>DB: READY and queue row, one transaction
    DB-->>W: woken after the commit
    W->>DB: take the queue row (SKIP LOCKED)
    W->>DB: find the nearest free riders
    W->>DB: lock the first one no other worker holds
    W->>DB: store an offer, valid for 30 seconds
    alt The rider accepts in time
        R->>DB: accept, one transaction of three updates
    else The rider declines
        R->>DB: decline and queue the order again
    else No answer
        T->>DB: expire the offer and queue the order again
    end
```

**Who is asked.** Approved riders of the same fleet, seen in the last 60 seconds,
with room for one more order, not asked before for this order, within the radius.
The nearest comes first. The radius grows from 5 to 15 km. If nobody can be found
until 5 minutes after READY, the order is cancelled and marked for a refund.

**Two orders on one trip.** A rider comes before the nearest one when the rider has
accepted exactly one order, still has to collect it at the same outlet, and the
new customer lives in the same direction. "Same direction" means that visiting one
customer first makes the way of the other at most 1 km longer, in straight lines.
Both orders must have an address. Accepting checks this again and saves the trip
with its two stops, and the arrival time of the second customer includes the first
stop. Each order keeps its own offer, so the rules below stay exactly the same: a
wrong choice here could cost a longer way, never a double assignment.

**No double assignment.** Accepting is three conditional updates in one
transaction: the offer is open and in time, the order has no rider, the rider has
room. If one of them changes no row, all are undone. Unique indexes in the
database allow one live and one accepted offer per order, even if the code had a bug.

**On time.** The timer sleeps until the next offer runs out. Deadlines are in the
database and use its clock, so a restart loses nothing and a late accept is
refused even if the timer has not run yet.

**Locks.** Always orders, then offer, then rider. This avoids deadlocks.

## Data model

`1 to N` means one row on the first side can belong to many rows on the second.
`1 to 1` means at most one row on each side.

```mermaid
flowchart TD
    fleets -->|1 to N| outlets
    fleets -->|1 to N| riders
    outlets -->|1 to N| users
    outlets -->|1 to N| riders
    outlets -->|1 to N| orders
    users -->|1 to 1| riders
    users -->|1 to N| orders
    riders -->|1 to 1| rider_locations
    riders -->|1 to N| orders
    riders -->|1 to N| offers
    orders -->|1 to N| offers
    orders -->|1 to N| order_items
    orders -->|1 to N| dispatch_jobs
    orders -->|1 to 1| delivery_otps
    orders -.->|1 to N| payment_events
```

What each arrow means:

- **fleets to outlets**: a fleet is a group of riders. The database allows a fleet to
  serve many outlets. A real outlet gets its own fleet, and test outlets share one.
- **fleets to riders**: a fleet has many riders, and a rider is in one fleet.
- **outlets to users**: an outlet has many staff accounts. Other users have no outlet.
- **outlets to riders**: the outlet a rider signed up at, whose staff approve the rider.
  It is empty for test riders. Dispatch does not use it, it matches on the fleet.
- **outlets to orders**: an outlet prepares many orders.
- **users to riders**: a rider is a user with the same id. Most users are not riders.
- **users to orders**: a customer places many orders.
- **riders to rider_locations**: only the current position is kept.
- **riders to orders**: a rider delivers many orders. An order has no rider until one accepts.
- **riders to offers, orders to offers**: an order can be offered to many riders, and a
  rider can get offers for many orders. So `offers` is the N to N link between the two.
- **orders to order_items**: an order has many items.
- **orders to dispatch_jobs**: an order is queued again each time a rider is still needed.
- **orders to delivery_otps**: an order has at most one delivery code. A resend replaces it.
- **orders to payment_events**: an order can have many payment messages. The line is dotted
  because `order_id` is stored without a foreign key.

All columns are listed in [the schema document](docs/04-SCHEMA.md).

The database enforces the important rules itself:

- one order per customer and idempotency key
- one live offer, one accepted offer and one waiting queue row per order
- `active_count` between 0 and `capacity`
- an order on the road has a rider
- a trip has at most one order for each of its two stops

Positions are the current ones only, one row per rider, with a spatial index.
They are kept apart from `riders`, so that pings never wait for the row that
holds the capacity. The schema is in `src/main/resources/db/migration`.

## Trade-offs

**One database for everything.** The queue, the positions and the orders could
live in Kafka or RabbitMQ, Redis and PostgreSQL. In one database, an order and
its queue row are saved together and cannot disagree. The cost: the database is
the one part that limits growth.

**Conditional updates instead of a distributed lock.** One statement checks and
changes. There is no lock that could expire at the wrong moment.

**Positions wait up to half a second in memory.** This turns thousands of small
writes into two batches a second. A crash loses at most half a second of
positions, and the next ping replaces them. Workers save the waiting positions
before they choose a rider.

**Server-Sent Events instead of WebSocket.** The customer only listens, and
riders send normal requests. SSE is plain HTTP and browsers can reconnect.

**Skipping a busy rider.** Workers used to wait for each other when many orders
had the same nearest rider. Now a worker takes the next nearest one. The cost: an
order sometimes goes to the second nearest rider. With 500 riders and the
database 10 ms away, the typical first offer went from 24 seconds to 0.18, together
with more workers.

**Arrival time from distance and speed.** Straight line times 1.4, divided by the
rider's recent speed. It costs nothing per call, but knows no roads or traffic.
Its accuracy has not been measured.

**Support answers: a model words them, the database decides them.** The model
sees no order data until it calls a tool. The tools take no arguments, so it
cannot ask about another order. Its answer is used only if it called a tool, says
something true about this order or admits a limit, and mentions no state, number,
reason or refund that differs from what the tool returned.
Otherwise, and when the provider is slow, down or out of free calls, fixed
sentences answer. The `status` field always comes from the database. The cost:
the check knows typical English phrases, not every possible false sentence, and
the customer's question is sent to the provider.

**Measuring the support answers.** `scripts/eval-support.sh` asks 43 questions
through the real code and judges ten separate parts, such as tool choice, status,
numbers, reasons, speed and our own check. Each mistake names the place to fix.
Replies are recorded, so a second run costs nothing unless the instructions, tools
or model changed. The judge knows only wordings somebody thought of, so the report
also lists every answer for a person to read.

**No thinking before the answer.** Gemma 4 on Cloudflare thinks before every call
unless `enable_thinking` is false. Measured on 33 questions: a middle time of 8.8
seconds with thinking and 1.6 without, for a third of the cost. Without thinking it
skipped the tools more often, so the first call asks for a tool explicitly.

**Few model calls.** One question needs two calls: the model asks for a tool,
then answers. The third and last call may only answer. An answer is remembered for
10 minutes under the question and everything the tools return, so any change of
the order leads to a new answer. Equal questions at the same moment share one
answer. One person gets 10 answers from the model, then one a minute, and fixed
sentences beyond that. A cache by similar meaning was rejected: "was it picked
up?" and "was it delivered?" are similar and need different answers.

**Sharing trips only before pickup.** An order never waits for a partner, because
food should not get cold. So trips are rare in quiet times: measured with 300
orders, 31 trips and 6% less way with 3 busy outlets, 6 trips and 1% with 10. The cost:
the rider asked first may not be the nearest.

**Tokens for one hour, no refresh.** Simple and without a session table. The
cost: a token cannot be withdrawn before it ends.

**Quiet when idle.** With no order waiting, the application asks the database
nothing for up to 30 minutes, so that a free Neon database can pause. New orders
wake the workers directly. This relies on running a single instance.

## Known limits

- **Rate limits.** They are counted in memory, one number per person, address or
  email, so a restart clears them and each instance would count alone. Wrong
  passwords are counted per account. A guesser who changes addresses is stopped,
  but can also keep the owner from logging in for as long as the guessing lasts.
- **One instance.** Streams, the ping buffer and the wake-ups are in memory. For
  more instances they would need a channel between them, such as PostgreSQL
  LISTEN/NOTIFY. Offers would stay correct, because the database guards them.
- **Distance to the database.** Each order needs several round trips. With the
  database 300 ms away, the brief's load was not finished within 10 minutes.
- **Free hosting is slow under load.** With a tenth of a CPU, 100 riders and 300
  orders in 2 minutes are all delivered, but the first offer typically takes 13 seconds.
- **Ignored offers.** While untried riders are near, an order keeps moving on, 30
  seconds each. There is no upper limit yet.
- **Refunds** are only marked as REFUND_PENDING, since there is no real provider.
- **Not built:** surge pricing.
