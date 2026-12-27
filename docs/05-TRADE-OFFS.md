# TRADE-OFFS AND DECISIONS, VERSION 1

IMPLEMENTED (checked against the code on 2026-12-26)

46 decisions. Blocks with a line "As built" say what came out of them.

Changed while building

25 rate limits in memory, not in PostgreSQL.    31 no PENDING_PAYMENT status.  
6 and 45 last_seen_at next to the position.     33 and 42 a fourth role, ADMIN.  

Decided since version 1

26 AI support (live).   27 two orders on one trip (built, not live yet).  
28 Render as host (live).  

Decided but not built

12 relay between instances.   27 surge pricing.   23 own metrics.  

How to read this file

One block per decision. Options first, then the chosen one, then why.  
Status: DECIDED, PROPOSED (not yet confirmed), or OPEN (on hold or parked).  

## 1. PRIMARY DATABASE

Status: DECIDED  
Options: PostgreSQL, PostgreSQL with PostGIS, MySQL 8, MongoDB.  
Chosen: PostgreSQL with PostGIS.  
Why: one database for orders, riders, offers and locations. Transactions  
cover the dispatch rules. PostGIS gives indexed radius and nearest queries.  
MongoDB needs a replica set for transactions. MySQL lacks PostGIS-level  
geometry.  

## 2. HOSTED DATABASE

Status: DECIDED  
Options: Neon, Supabase, AWS RDS, Render Postgres.  
Chosen: Neon for the submission. Local postgis/postgis container for development.  
Why: Neon supports PostGIS, scales to zero, and has no bundled extras we don't  
use. Supabase rejected: it bundles services we do not need, and its free tier  
pauses projects. Known risk: cold start after idle (Open Questions, Q5).  
As built: live on Neon, Virginia, PostgreSQL 18. The cold start is still not measured.  

## 3. SCHEMA MIGRATIONS

Status: DECIDED  
Options: Flyway, Liquibase, Hibernate ddl-auto.  
Chosen: Flyway, with Hibernate set to validate only.  
Why: one database, so database-neutral changelogs add nothing. Plain SQL  
keeps PostGIS and partial indexes exact. Liquibase's extras matter for many  
databases.  

## 4. DATA ACCESS

Status: DECIDED  
Options: Spring Data JPA, JdbcClient, jOOQ, MyBatis.  
Chosen: JPA with hibernate-spatial 7.4.18.Final. Native queries on JPA  
repositories for geo and locking queries. JdbcClient only for debugging.  
Why: one main style keeps the code simple. Mixing styles adds complexity.  
Version check: Spring Boot 4.2.1 manages Hibernate 7.4.18.Final, which  
matches hibernate-spatial 7.4.18.Final (verified).  
As built: JdbcClient is used in tests only.  

## 5. RIDER LOCATION STORE

Status: DECIDED  
Options: PostGIS with GiST index, Redis GEO, Tile38, in-memory H3 or geohash grid.  
Chosen: PostGIS.  
Why: locations and assignments sit in one database, so one transaction can  
check and claim a rider. The other options split state across two places.  
Known limit: very heavy ping volume. Measured later (Q6).  
As built: 4,000 positions a second accepted on a laptop, 9.5 ms at p99.  

## 6. OFFLINE DETECTION (60 SECONDS)

Status: DECIDED  
Options: last_seen_at column, Redis sorted set, Redis key expiry, scheduled sweep.  
Chosen: last_seen_at column on the rider row, filtered in queries.  
Why: no second system and no sync problem. Downside accepted: offline status  
is computed in each query, not stored.  
As built: the column is in rider_locations, so a ping never locks the row with the  
capacity (row 45).  

## 7. DISPATCH QUEUE

Status: DECIDED  
Options: PostgreSQL table with FOR UPDATE SKIP LOCKED, RabbitMQ, Kafka or  
Redpanda, Redis Streams.  
Chosen: PostgreSQL table.  
Why: the order change and the queue row commit in one transaction, so they  
cannot drift apart. The others add a second system.  
As built: 16 workers. A busy rider is skipped instead of waited for.  

## 8. OFFER TIMEOUT (30 SECONDS)

Status: DECIDED  
Options: fixed sweeper every 1 or 2 seconds, one timer per offer, one loop  
that sleeps until the next deadline.  
Chosen: one loop that sleeps until the earliest deadline, with a 60-second  
safety cap, using the database clock.  
Why: exact to the second, idle between offers, and restart-safe because it  
reads the database on each wake. The fixed sweeper costs a query every second  
forever. Per-offer timers are lost on restart.  
As built: the next offer came 24 ms after the deadline at p99 (laptop, 300 orders).  

## 9. DOUBLE ASSIGNMENT AND CAPACITY

Status: DECIDED  
Options: conditional UPDATE, SELECT FOR UPDATE row locks, optimistic version  
column, Redis or application lock, serializable transactions.  
Chosen: conditional UPDATE in one transaction, plus check constraints and a  
partial unique index as backstops.  
Why: one atomic statement, simple to test, and the database enforces the  
rule even if code has a bug.  
As built: zero double assignments and zero capacity breaches in every load run.  

## 10. IDEMPOTENT ORDER CREATE AND PAYMENT REPLAYS

Status: DECIDED  
Options: unique constraint in Postgres, or Redis SET NX.  
Chosen: unique constraint on (customer_id, idempotency_key), and a primary key  
on the payment event id.  
Why: same database, no extra system.  

## 11. WEBHOOK VERIFICATION

Status: DECIDED  
Options: HMAC-SHA256 with a timestamp window and a processed-event table,  
or the same with Redis.  
Chosen: HMAC-SHA256 check, 5-minute timestamp window, processed-event table.  
Why: the brief specifies the signature format. Storage stays in Postgres.  

## 12. CROSS-INSTANCE FAN-OUT

Status: DECIDED (matters only with more than one instance, Q3 parked)  
Options: in-process only, Redis Pub/Sub, Postgres LISTEN/NOTIFY, RabbitMQ relay.  
Chosen: Postgres LISTEN/NOTIFY, for important events only.  
Why: stays on the database we already run. Notifying on every ping is the  
risk, so only order and assignment events are sent (Q7).  
As built: NOT BUILT. The app runs as one instance and pushes from memory.  

## 13. LIVE TRACKING TRANSPORT

Status: DECIDED  
Options: Server-Sent Events on Spring MVC, WebSocket with STOMP, raw  
WebSocket, WebFlux SSE.  
Chosen: SSE on Spring MVC (SseEmitter).  
Why: the customer only receives updates, and riders send pings as normal  
requests. Works over plain HTTP and reconnects on its own. Virtual threads  
make idle streams cheap.  

## 14. ETA

Status: DECIDED (accuracy OPEN, Q8)  
Options: straight-line at average speed, straight-line with road factor and  
ping-based speed, OSRM self-hosted, paid map APIs.  
Chosen: road factor with ping-based speed correction.  
Why: no extra system, no per-call cost, and it adapts to real speeds. Known  
limit: roads are not modelled. OSRM is the next step if the error is too big.  
As built: road factor 1.4, 6 m/s when the speed is unknown. Accuracy not measured.  

## 15. AUTHENTICATION

Status: DECIDED (the app issues the tokens itself, row 32)  
Options: Spring Security resource server with JWT, hand-written jjwt filter,  
Keycloak or Auth0.  
Chosen: Spring Security resource server, JWT with an HS256 key from the  
environment.  
Why: framework-checked signature, expiry and roles. A hand-written filter  
leaves each security check to us.  

## 16. ERROR FORMAT

Status: DECIDED  
Options: RFC 9457 ProblemDetail, custom envelope.  
Chosen: ProblemDetail.  
Why: a standard that Spring supports directly. Our own fields are added.  

## 17. API DOCUMENTATION

Status: DECIDED  
Options: springdoc-openapi, hand-written OpenAPI with Swagger UI.  
Chosen: springdoc-openapi.  
Why: documentation generated from the code, so the two are checked together.  
As built: the page follows one order in six groups and explains two ways to try it.  

## 18. CONCURRENCY MODEL

Status: DECIDED  
Options: virtual threads, fixed platform thread pool, WebFlux.  
Chosen: virtual threads (Java 25), with a separate cap per kind of work and  
an explicit database connection pool cap.  
Why: idle tracking streams cost little. Caps stop offer checks from starving  
orders. WebFlux is harder to write and JPA blocks anyway.  

## 19. MODULARITY

Status: DECIDED  
Options: plain packages, Spring Modulith, ArchUnit.  
Chosen: feature packages, Spring Modulith for module boundaries, ArchUnit for  
extra rules. Not microservices.  
Why: one deployable, strict boundaries checked by the build.  

## 20. TESTING

Status: DECIDED  
Options: JUnit 5, MockMvc, RestAssured, Testcontainers, Awaitility, jqwik.  
Chosen: JUnit 5, MockMvc, Testcontainers with a PostGIS container, Awaitility,  
a fake Clock for timer unit tests.  
Why: the race rules are proven against a real database.  
As built: 464 tests with the two-orders bonus. jqwik and RestAssured are not used.  

## 21. SIMULATOR (G2)

Status: DECIDED  
Options: Python asyncio with httpx, k6, Gatling, JBang, Node.  
Chosen: Python asyncio with httpx.  
Why: quick to write and read, and separate from the Java code.  

## 22. LOCAL INFRASTRUCTURE

Status: DECIDED  
Options: Docker Compose, a single docker run, Testcontainers dev services.  
Chosen: postgis/postgis Docker image for development; Testcontainers for tests.  
Why: nothing extra to run. Compose can be added if more services appear.  

## 23. OBSERVABILITY

Status: DECIDED  
Options: Actuator with Micrometer, structured JSON logs, OpenTelemetry tracing.  
Chosen: Actuator with Micrometer now. JSON logs and tracing added when a  
requirement appears.  
Why: already in the project, and enough for the first version.  
As built: only health and info are exposed. No own metrics, logs or traces yet.  
SonarQube Cloud checks code quality on every push.  

## 24. DELAY CLASSIFICATION

Status: DECIDED  
Options: rules on timeline gaps, a language model, a small trained model, hybrid.  
Chosen: rules first. A language model only for cases the rules cannot label.  
Why: no labelled data exists, and synthetic data would mislead. A trained  
model is parked as Q10.  
As built: two rules, PICKUP_DELAY and NO_RIDER_AVAILABLE. No model for labels.  

## 25. RATE LIMITING (BONUS)

Status: DECIDED, CHANGED WHEN BUILT, LIVE  
Options: Bucket4j with Redis, Resilience4j, Redis counters, counters in Postgres,  
counters in memory.  
Chosen: counters in memory. Before: counters in Postgres.  
Why changed: there is one instance, and a database write for every call would  
cost more than the call it protects. Cost: a restart clears the counters, and  
several instances would count alone.  

## 26. AI SUPPORT (BONUS)

Status: DECIDED (2026-12-26), LIVE  
Options: Spring AI, Anthropic Java SDK, LangChain4j, plain HTTP, and several free  
model providers.  
Chosen: Gemma 4 26B on Cloudflare Workers AI, called with plain Java HTTP.  
Why: free without a card, and about 6 of 10,000 free units a day per question. No  
AI library is needed, and the build forbids them.  
Protection: the model reads the order only through tools, and its answer is  
checked against the real data. Otherwise a fixed sentence answers.  
Measured: 39 of 43 test questions without a problem, nobody told anything false,  
1.6 seconds typical. Its thinking is off: 8.8 seconds before, at 3 times the cost.  

## 27. BATCHING AND SURGE (BONUS)

Status: BATCHING DECIDED AND BUILT (2026-12-26), NOT LIVE YET. SURGE NOT BUILT.  
Options: greedy pickup pairing, scoring by extra way.  
Chosen: score by extra way. Only a rider who already accepted one order at the  
same outlet counts, and the second customer's way may grow by at most 1 km.  
Why: the first customer loses nothing, and a pair in opposite directions is never  
made. Offers and accepting stay the same, so a wrong choice could cost a longer  
way but never a double assignment.  
Greedy pickup pairing rejected: it ignores where the customers live.  

## 28. DEPLOYMENT HOST

Status: DECIDED (2026-12-25), LIVE  
Options: Vercel, Render, Railway, Fly.io, AWS, Google Cloud Run, a VPS with Docker.  
Chosen: Render, free plan, Virginia, next to the Neon database.  
Why: free, runs a Docker image and long streams, and is in the database's region.  
Cost: a tenth of a processor, and it sleeps after a quiet time. With 100 riders  
and 300 orders in 2 minutes every order is delivered, but the first offer takes  
about 11 seconds instead of under one.  

## 29. NO RIDER FOUND

Status: DECIDED (2026-12-24)  
Chosen: retry for a few minutes with a widening radius. If still no rider,  
cancel the order automatically and refund the payment.  
As built: radius 5 to 15 km, 2.5 km more every 10 seconds, cancelled after 5 minutes.  

## 30. CANCELLATION AFTER READY

Status: DECIDED (2026-12-24)  
Chosen: the customer cannot cancel. Operations can override, with a reason.  
Options not chosen: allow with a fee, or allow free.  
As built: until READY the customer and the outlet can cancel.  

## 31. PAYMENT AND ORDER ORDER

Status: DECIDED (2026-12-24)  
Chosen: payment first. The order is PLACED with payment PENDING, and the  
restaurant sees it only after payment succeeds (changed by row 40).  
Option not chosen: place the order first and take payment later, which risks  
unpaid food.  

## 32. LOGIN TOKENS (VERSION 1)

Status: DECIDED (2026-12-24)  
Chosen: a small login endpoint built into the app, which signs the JWT.  
Options not chosen: Keycloak or Auth0 (another system to run or pay for).  
Row 15 above is now complete.  

## 33. ACCOUNTS AND ROLES

Status: DECIDED (2026-12-24)  
Chosen: three roles (CUSTOMER, RIDER, OUTLET_STAFF), later also ADMIN (row 42). Customers and riders  
sign up themselves. Outlet staff are created by a seed script, not by public  
signup. Riders start PENDING and need outlet staff approval before offers.  
Options not chosen: one generic user with no roles (weak access control);  
an external identity provider (see row 32).  

## 34. OUTLET-SCOPED DISPATCH (EAT CLUB MODEL)

Status: DECIDED (2026-12-24)  
Chosen: Tomato runs its own outlets and riders. Dispatch matches a ready order  
only with approved riders of the same outlet.  
Open within this row: whether an outlet can release riders to a shared pool.  
Working answer for version 1: own riders only (Q13).  
Options not chosen: one citywide pool for all riders (needs a pool model  
and a fairness rule, more scope than the brief asks for).  
As built: matching uses the fleet (row 39). Riders of other outlets are not shared.  

## 35. PASSWORDS AND TOKENS

Status: DECIDED (2026-12-24)  
Chosen: BCrypt password hashes. HS256 JWT with claims sub, role and outlet_id,  
1 hour lifetime, no refresh token. Signing key from an environment variable.  
Options not chosen: refresh tokens (more endpoints and storage for no gain in  
version 1); session storage in the database (extra lookup on every call).  

## 36. HANDOVER OTP STORAGE AND DELIVERY

Status: DECIDED (2026-12-24)  
Chosen: a 6-digit OTP, stored only as an HMAC-SHA256 hash keyed with a server  
secret. Sent to the customer once on the SSE stream (mock channel). Expires  
after 15 minutes. 3 wrong tries lock it. 3 resends per order, and a resend  
replaces the old OTP.  
Options not chosen: store the OTP in plain text (a leak exposes every  
handover); send by real SMS (a paid provider, out of scope for version 1).  

## 37. WHO SETS DELIVERED

Status: DECIDED (2026-12-24)  
Chosen: only the OTP verify call sets DELIVERED. The generic status endpoint  
cannot, except for orders of test people (row 38).  
Options not chosen: the rider sets DELIVERED by button (no proof of handover).  

## 38. TEST ORDERS AND THE OTP

Status: DECIDED (2026-12-24, chosen by the user)  
Chosen: orders placed by test customers may be set to DELIVERED through the  
status endpoint. All other orders need the OTP. The grader knows no OTP.  

## 39. FLEETS

Status: DECIDED (2026-12-24, chosen by the user)  
Chosen: outlets and riders each belong to a fleet, and dispatch matches on the  
fleet. A normal outlet has its own fleet, so row 34 still holds. One call to  
the test actors endpoint creates one shared fleet.  

## 40. FIRST ORDER STATUS

Status: DECIDED (2026-12-24, chosen by the user)  
Chosen: PLACED, with payment_status PENDING. PENDING_PAYMENT is removed. This  
matches the state machine in the brief and replaces that part of row 31.  

## 41. SUPPORT ENDPOINT

Status: DECIDED (2026-12-24, chosen by the user)  
Chosen: answers from templates over real order data, behind an interface that  
a language model can implement later (Q9).  
As built: a language model answers now, and the templates are the fallback (row 26).  

## 42. ADMIN ROLE

Status: DECIDED (2026-12-24, proposed in the approved plan)  
Chosen: added, because the brief requires it. Seeded from the environment.  

## 43. OUTLET STAFF TOKENS FOR THE GRADER

Status: DECIDED (2026-12-24, proposed in the approved plan)  
Chosen: restaurants[].token is an OUTLET_STAFF token. restaurants[].id is the  
outlet id.  

## 44. DECLINE ENDPOINT

Status: DECIDED (2026-12-24, proposed in the approved plan)  
Chosen: added. A decline moves the order to the next rider at once.  

## 45. RIDER ROW

Status: DECIDED (2026-12-24, proposed in the approved plan)  
Chosen: riders.id equals users.id. last_seen_at lives only in rider_locations,  
so pings never lock the row that holds capacity.  

## 46. REFUNDS

Status: DECIDED (2026-12-24, proposed in the approved plan)  
Chosen: payment_status becomes REFUND_PENDING. No real provider exists to  
confirm a refund.
