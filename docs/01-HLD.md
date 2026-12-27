# HIGH-LEVEL DESIGN (HLD), VERSION 1

IMPLEMENTED (checked against the code on 2026-12-26)

Built as designed

One Spring Boot application, one PostgreSQL + PostGIS database, all nine steps of  
the system flow (section 9).  

Different from the design

- Modules: delays, support and eval were added (13 in total).
- Dispatch matches on a fleet, not directly on the outlet.
- A fourth role, ADMIN, for operations.
- Refund means payment_status REFUND_PENDING. No money moves.
- No own metrics yet. Only health and info are exposed.

Added after version 1

AI support, rate limits, hosting on Render, guided API docs (live).  
Two orders on one trip (built and tested, not live yet).  

Not built

LISTEN/NOTIFY relay between instances, surge pricing, frontend.  

## 1. PURPOSE

Take paid food orders, assign each ready order to the nearest free rider  
within seconds, never to two riders, never above a rider's capacity, and show  
the customer the rider's live position and ETA.  

## 2. SHAPE OF THE SYSTEM

One deployable Spring Boot application, split into feature modules (see  
03-LLD.txt). One PostgreSQL database with the PostGIS extension holds all  
state. Background work runs inside the same application on its own thread  
limits, never inside an HTTP request.  

## 3. ARCHITECTURE (TEXT DIAGRAM)

```text
  Outlet staff app  Rider app       Customer app      Payment provider
       |                |                |                   |
       | HTTP           | HTTP pings     | HTTP + SSE        | HTTPS webhook
       v                v                v                   v
  +----------------------------------------------------------------------+
  |                 Spring Boot application (one deployable)             |
  |                                                                      |
  |  Web layer: REST controllers, SSE streams, webhook, JWT check        |
  |      |                                                               |
  |  Feature modules: accounts | outlets | orders | riders | location  |
  |                   dispatch | handover | tracking | payments          |
  |                   delays | support | eval | shared                   |
  |      |                                                               |
  |  Background: 16 dispatch workers, offer timer loop, position writer  |
  +----------------------------------------------------------------------+
                               |
                               | JDBC (JPA for normal queries, native SQL
                               | for geo and locking queries)
                               v
                 PostgreSQL + PostGIS (Neon for submission,
                 local postgis/postgis container for development)
```

Support also calls a language model over HTTPS (Gemma 4 on Cloudflare  
Workers AI). Without it, or when it fails, fixed sentences answer.  

4. MAIN FLOWS (SUMMARY, DETAIL IN 03-LLD.txt)

Order becomes READY: the status change and a dispatch job are saved in one  
transaction. The HTTP call returns straight away.  
Dispatch worker: claims a job, finds the nearest free riders within a radius,  
creates one offer, and sets its deadline 30 seconds ahead. A rider who already  
collects at the same outlet for a customer in the same direction is asked first.  
Offer timer loop: sleeps until the earliest deadline. Past-due offers expire,  
and the next nearest rider gets the order.  
Accept: a conditional update. A late accept is refused.  
Location: riders ping every 5 seconds. Pings are batched and written in one  
upsert per batch. A rider silent for 60 seconds is offline.  
Tracking: the customer holds an SSE stream for their order. Positions and ETA  
are pushed from the app itself, with no broker.  
Payments: a signed webhook. Each event id is stored, so a replay is ignored.  

5. KEY DECISIONS (FULL LIST IN 05-TRADE-OFFS.txt)

Database: PostgreSQL with PostGIS. Single primary database.  
Queue: a PostgreSQL table claimed with FOR UPDATE SKIP LOCKED.  
Timer: one loop that sleeps until the next deadline.  
Double assignment: conditional updates in one transaction, with a partial  
unique index as a backstop.  
Locations: PostGIS, current position only, with last_seen_at in the  
same row (rider_locations), so pings never touch the row that holds capacity.  
Live tracking: Server-Sent Events on Spring MVC.  
Auth: Spring Security resource server with JWT. Built-in signup and login  
for customers and riders. Outlet staff and admin are seeded. Roles decide access.  
Delivery: a 6-digit handover OTP, sent to the customer, confirms delivery.  
Outlets: Tomato's own outlets. An outlet and its riders share a fleet, and  
dispatch stays inside the fleet. Test outlets of one call share one fleet.  
Errors: RFC 9457 ProblemDetail.  
API docs: springdoc-openapi, generated from the code.  
Observability: Actuator health and info. SonarQube Cloud for code quality.  
Support: a language model with tools, checked against the real order data.  
Rate limits: counted in memory per person, address and email.  
Concurrency: virtual threads, with a separate cap for each kind of work.  
Migrations: Flyway. Hibernate only validates the schema.  

## 6. NON-FUNCTIONAL TARGETS (V1)

Assignment: an order is offered within seconds of becoming READY.  
Safety: zero double assignments and zero capacity breaches, proven by tests.  
Lateness: the next offer goes out within 1 second of an expiry at p99  
Measured: 24 ms at p99 on a laptop with 100 riders and 300 orders.  
Pings: the database must absorb about 2,000 pings per second at the  
ten-times load. Measured: 4,000 per second accepted, 9.5 ms at p99.  

## 7. OUT OF SCOPE FOR V1

Built afterwards: AI support, batching of two orders, hosting on Render.  
Still out: surge pricing. Several instances, for which live streams would need a  
relay between them (parked, Q3).  
A frontend (optional in the brief). A real payment provider (the brief  
specifies a mock webhook).  

## 8. OPEN POINTS THAT AFFECT THE DESIGN

Cold start after Neon idle (Q5): open.  
Offer timing under load (Q2) and pings (Q6): solved, see simulator-results.txt.  
Which Postgres paths survive the load (Q7): partly measured.  
ETA accuracy (Q8): not measured.  
How long an order may travel from rider to rider (Q13): open.  
No rider found: decided (retry with a widening radius, then cancel and refund).  
See 03-LLD.txt, section 6.  

## 9. SYSTEM FLOW (ARCHITECTURE FLOW, NINE STEPS)

Diagram: diagrams/05-system-flow.drawio. Handover detail: diagrams/06-handover-otp-flow.drawio.  

1. Sign up and log in. Customers and riders sign up. Passwords are BCrypt hashes.  
Login returns a JWT with the user's id, role and outlet. Outlet staff are seeded.  
2. Place and pay. The customer sends an order with an Idempotency-Key. The order  
is PLACED but hidden from the outlet. A signed, new payment webhook marks it PAID.  
3. Outlet prepares. Outlet staff move the order to ACCEPTED, then READY. The READY  
change and the dispatch job are saved in one transaction.  
4. Dispatch. The worker claims a job with SKIP LOCKED. It finds the nearest approved,  
online rider of the same fleet with spare capacity, and creates one offer with  
a 30-second deadline.  
5. Offer timer. The timer sleeps until the next deadline. An expired offer goes to  
the next rider. If no rider is found, the search widens for a few minutes, then  
the order is cancelled and refunded.  
6. Accept. A conditional update accepts the offer only while it is open and not  
expired. The order is assigned, and the rider's active count goes up by one.  
7. Location and tracking. Pings every 5 seconds are written in batches. A rider silent  
for 60 seconds is offline. The customer's SSE stream carries status, position and ETA.  
8. Pickup and handover. On PICKED_UP, a 6-digit OTP is pushed on the customer's  
stream. The rider submits it. A correct, in-time OTP moves the order to DELIVERED.  
Three wrong tries lock it. The customer can ask for a new OTP up to 3 times.  
9. Failure and recovery. All state is in the database. A restarted instance resumes  
the timer loop and the dispatch queue from there.  

Outlet scope: riders belong to one outlet, and dispatch never leaves its fleet.
