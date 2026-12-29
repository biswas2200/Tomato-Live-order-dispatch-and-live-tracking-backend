# LOW-LEVEL DESIGN (LLD), VERSION 1

IMPLEMENTED (checked against the code on 2026-12-26)

Built: sections 1 to 14 as described below. Sections 16 to 18 were added later.

Different from the design

- Riders asked before are read from the offers table. There is no excluded_riders.
- Offers can also be DECLINED or WITHDRAWN (order cancelled while offered).
- 16 workers instead of a single one, and a busy rider is skipped, not waited for.
- Positions wait half a second, not one second.
- Rate limits are counted in memory, not in PostgreSQL.
- The customer may cancel until the order is READY.

Not built

Relay between instances (LISTEN/NOTIFY). Refresh tokens. Real SMS and refunds.  

## 1. MODULES (ONE APP, FEATURE PACKAGES)

Package root: com.tomatolive.backend  
accounts      signup (customer, rider), login, roles, rider approval by outlet  
outlets       Tomato outlets, outlet staff scope  
orders        order API, state machine, idempotency, status changes  
riders        rider profile, capacity, online status  
location      ping ingestion, batched upsert, last_seen_at, speed estimate  
dispatch      dispatch job queue, nearest-rider query, offers, timer loop, accept  
handover      delivery OTP: issue on pickup, resend, verify on delivery  
tracking      SSE streams, ETA calculation, OTP delivery to the customer stream  
payments      signed webhook, event store  
delays        delay rules, one class each  
support       answers to questions: language model with tools, or fixed sentences  
eval          test people for the grader and the simulator  
shared        common errors (ProblemDetail), clock, configuration helpers  

Rules (enforced by build, see 09-IMPLEMENTATION.txt):  
Spring Modulith: a module may use another module only through its public API.  
ArchUnit: controllers never call repositories; every service class has a test class;  
class names contain no persona words.  

The public part of a module is its top package. The rest is in "internal".  

## 2. ORDER STATE MACHINE

States: PLACED, ACCEPTED, READY, PICKED_UP, DELIVERED, CANCELLED.  
Payment is a separate field, payment_status (row 40 in 05-TRADE-OFFS.txt):  
PENDING, PAID, FAILED, REFUND_PENDING. A new order is PLACED and PENDING.  
The outlet cannot see it, and nobody can accept it, until it is PAID.  
Payment failure moves the order to CANCELLED.  
Legal moves:  
PLACED to ACCEPTED, PLACED to CANCELLED          (outlet staff, ops)  
ACCEPTED to READY, ACCEPTED to CANCELLED         (outlet staff, ops)  
READY to PICKED_UP                               (assigned rider)  
PLACED or ACCEPTED to CANCELLED                  (the customer too)  
READY or PICKED_UP to CANCELLED                  (admin only, with a reason)  
PICKED_UP to DELIVERED                           (assigned rider, only with a  
correct delivery OTP, section 12)  
Entering PICKED_UP issues the handover OTP (section 12).  
DELIVERED is set only by the OTP verify call. One exception: orders placed by  
test customers (row 38 in 05-TRADE-OFFS.txt) may use the status endpoint.  
Each move is a conditional update: UPDATE orders SET status = :to  
WHERE id = :id AND status = :from. Zero rows changed means the move is illegal.  
Cancellation after READY (DECIDED): the customer cannot cancel. Operations  
can override, by hand, with a reason recorded.  
On DELIVERED or CANCELLED, the rider's active_count goes down by one, in the  
same transaction.  

## 3. IDEMPOTENT ORDER CREATE

Header Idempotency-Key is required.  
Unique constraint on (customer_id, idempotency_key).  
A repeated request returns the stored order (200), not a new one (201).  
The same key with a different order is refused: 422 IDEMPOTENCY_KEY_REUSED.  

## 4. READY TO DISPATCH (SAME TRANSACTION)

Order update to READY and an insert into dispatch_jobs commit together.  
The HTTP call returns 200 without waiting for any rider.  

## 5. DISPATCH WORKER

Loop: claim one job with  
SELECT ... FROM dispatch_jobs WHERE status = 'PENDING'  
AND run_at <= now() ORDER BY run_at LIMIT 1 FOR UPDATE SKIP LOCKED  
16 workers run this (dispatch.workers). A saved READY wakes them at once.  
Before searching, the waiting pings are saved, so the newest positions count.  
Find candidates, nearest first, in one query:  
riders of the outlet's fleet (row 39 in 05-TRADE-OFFS.txt),  
riders approved (approval_status = 'APPROVED'),  
riders online (last_seen_at within 60 seconds),  
active_count < capacity,  
position within the radius (ST_DWithin),  
no earlier offer for this order (read from the offers table),  
live offers count towards capacity here,  
ORDER BY position <-> outlet point, LIMIT N.  
Riders of a matching trip come before the nearest ones (section 16).  
Lock the first candidate no other worker holds, check room again, and create  
one offer row:  
status OFFERED, expires_at = now() + 30 seconds.  
A partial unique index allows only one OFFERED offer per order.  
Claim the offer's rider slot only at accept, not at offer, so a declined or  
expired offer never holds capacity.  
Mark the job DONE in the same transaction.  

## 6. OFFER TIMER LOOP (DECIDED: SLEEP UNTIL NEXT DEADLINE)

Read: SELECT min(expires_at) FROM offers WHERE status = 'OFFERED'.  
Sleep until that time, or until a new offer wakes the loop early.  
Safety cap: never sleep longer than 60 seconds.  
On wake: UPDATE offers SET status = 'EXPIRED'  
WHERE status = 'OFFERED' AND expires_at <= now()  
RETURNING order id.  
For each expired order: queue a new dispatch job, excluding riders already  
offered this order.  
No rider found (DECIDED): keep retrying for a few minutes, widening the radius  
each time: 5 km at first, 2.5 km more every 10 seconds, up to 15 km. After 5  
minutes cancel the order and set payment_status to REFUND_PENDING.  
Clock: the database clock (now()) is the source of truth.  

## 7. ACCEPT

UPDATE offers SET status = 'ACCEPTED'  
WHERE id = :offer AND rider_id = :rider AND status = 'OFFERED'  
AND expires_at > now().  
Zero rows changed: refuse with ProblemDetail (offer expired or not yours).  
Then, in the same transaction:  
UPDATE orders SET rider_id = :rider WHERE id = :order AND rider_id IS NULL  
UPDATE riders SET active_count = active_count + 1  
WHERE id = :rider AND active_count < capacity  
Both must change one row each, or the whole transaction is undone.  
Accepting the same offer again answers 200 and counts capacity once.  
Decline: POST .../decline sets DECLINED and queues the order at once.  
Lock sequence everywhere: orders, then offer, then rider. This avoids deadlocks.  

## 8. LOCATION PINGS

Endpoint accepts one ping: lat, lng, timestamp. The rider is taken from the  
token, and must match the rider id in the path.  
Pings are held in memory up to half a second, then written as one batched  
upsert into rider_locations (current position, last_seen_at, speed estimate).  
Every ping is written the same way, also when the rider stands still. The free  
space in the table lets PostgreSQL do that without touching the index.  
Speed estimate: a smoothed value from recent pings, in the same row.  
Payloads are validated: latitude and longitude ranges, timestamp not in the  
future, and a maximum age.  

## 9. TRACKING AND ETA

GET /api/orders/{id}/track: opens an SSE stream (text/event-stream).  
Only the order's customer, the assigned rider and the outlet staff may open it.  
Events: status change, rider position, ETA update, handover_otp (customer only).  
Status events are pushed when the order changes.  
Position events are pushed from the app's memory for the instance that holds  
the stream. NOT BUILT: a relay through LISTEN/NOTIFY for several instances.  
ETA = straight-line distance times road factor, divided by the rider's speed  
estimate. Calculated only for riders on active orders. Road factor 1.4, 6 m/s  
when the speed is unknown, at least 2 m/s. Before pickup the way goes through the  
outlet. For the second stop of a trip it goes through the first customer.  

## 10. PAYMENT WEBHOOK

POST /api/payments/webhook  
Header X-Signature: t=<unix seconds>,v1=<hex HMAC-SHA256 of "<t>.<raw body>">.  
Steps: reject a bad signature; reject a timestamp outside a 5-minute window;  
insert the event id into payment_events (unique); if the insert fails, the  
event is a replay, so return 200 and do nothing.  
Effect (DECIDED, payment first): the webhook sets payment_status to PAID, and  
the outlet can then accept the order. A failed payment cancels the order.  
A wrong amount is refused (422 AMOUNT_MISMATCH) and the event is not stored, so a  
corrected one can follow. Paying a cancelled order gives REFUND_PENDING.  

## 11. ACCOUNTS, LOGIN AND ROLES

Roles: CUSTOMER, RIDER, OUTLET_STAFF, ADMIN (operations, seeded).  
Customer signup: public. Email, password, name.  
Rider signup: public. Email, password, name, outlet id. The rider starts with  
approval_status PENDING and cannot receive offers until outlet staff approve.  
Outlet staff: no public signup in version 1. Created by a seed script or by  
the eval actors endpoint (test only).  
Login: email and password. Passwords are stored as BCrypt hashes, never in  
plain text. Login returns a JWT.  
JWT: HS256, signing key from an environment variable. Claims: sub (user id),  
role, outlet_id (riders and outlet staff only). Lifetime 1 hour. No refresh  
token in version 1.  
Authorization: Spring Security checks the role on each protected endpoint. A  
rider can act only on their own offers and their assigned orders. Outlet staff  
can act only on their own outlet's orders and riders. A customer can act only  
on their own orders.  
All errors are RFC 9457 ProblemDetail: type, title, status, detail, instance,  
plus our own error code where needed. A missing or bad token returns 401. A  
wrong role or another user's resource returns 403 (or 404, to hide existence).  

## 12. HANDOVER OTP (DELIVERY CONFIRMATION)

Purpose: proves which order went to which rider, and that the customer received it.  
Issue: when the order enters PICKED_UP, the app creates a 6-digit OTP using a  
secure random source. Only an HMAC-SHA256 of (order id + OTP) is stored, keyed  
with a server secret from an environment variable.  
Delivery to the customer: the OTP is pushed once on the customer's SSE stream  
as a handover_otp event. This is the mock channel for version 1.  
Resend: POST /api/orders/{id}/handover-otp/resend (customer only). It creates a  
new OTP, makes the old one invalid, and resets the attempt count. Limit: 3  
resends per order.  
Expiry: an OTP expires 15 minutes after it is issued.  
Verify: POST /api/orders/{id}/deliver with the OTP, by the assigned rider only.  
Each wrong try adds one to attempts. After 3 wrong tries the OTP is locked, and  
the customer must resend.  
Success, in one transaction: the OTP row is marked used, the order moves  
PICKED_UP to DELIVERED (conditional update), and the rider's active_count  
goes down by one.  

## 13. DELAY LABELS (RULES)

Run on order timeline gaps. Examples:  
not picked up 20 minutes after READY: PICKUP_DELAY.  
three or more offers expired or declined: NO_RIDER_AVAILABLE.  
Labels are stored on the order. No language model is used for labels.  

## 14. API SURFACE (V1)

Paths from the brief are fixed, so they must not change. Where our names  
differed, the brief's name is used below.  
POST /api/auth/signup/customer        customer signup  
POST /api/auth/signup/rider           rider signup (approval pending)  
POST /api/auth/login                  login, returns JWT  
POST /api/outlets/{id}/riders/{riderId}/approval   outlet staff approves or rejects  
POST /api/eval/actors                 test actors (env flag, brief)  
POST /api/orders                      create order (Idempotency-Key, brief)  
GET  /api/orders/{id}                 read order (brief)  
POST /api/orders/{id}/status          status change: outlet, rider, ops (brief)  
POST /api/orders/{id}/deliver         rider enters delivery OTP (new)  
POST /api/orders/{id}/handover-otp/resend   customer asks for a new OTP (new)  
POST /api/riders/{id}/location        location ping, batched (brief)  
POST /api/riders/{id}/offers/{offerId}/accept   rider accepts (brief)  
POST /api/riders/{id}/offers/{offerId}/decline  rider declines (new)  
POST /api/support/ask                 question about an order (brief)  
GET  /api/riders/{id}/offers          offers for a rider (brief, used by tests)  
GET  /api/orders/{id}/track           SSE tracking stream (brief)  
POST /api/payments/webhook            signed payment events (brief)  
GET  /actuator/health                 health (Actuator)  
API docs: springdoc-openapi, served at /docs (brief). Six groups follow one  
order. The guide on top shows two ways: test people, or real accounts.  

## 15. EARLIER OPEN POINTS, NOW SOLVED

- Outlet and rider use one status endpoint. The role decides which moves are allowed.
- The grader gets outlet staff tokens from POST /api/eval/actors (restaurants[].token).

## 16. TWO ORDERS ON ONE TRIP (LIVE SINCE 2026-12-27)

A rider is asked before the nearest one when all of this is true:  
exactly one open order, accepted and not picked up, at the same outlet;  
both orders have an address; the rider may take the order by the rules of section 5;  
visiting one customer first makes the way of the other at most 1 km longer.  
TripPlanner compares both sequences and takes the shorter detour.  
Accept checks again, locks the first order, and saves trip_id and trip_stop (1, 2).  
If the first order was picked up or cancelled meanwhile, the second travels alone.  
The order shows "trip": {"id", "stop", "stops"}. Offers keep their exact format.  
Switch: DISPATCH_BATCHING=false. Limit: dispatch.batching.max-extra-metres.  

## 17. SUPPORT ANSWERS (LIVE)

ModelAnswerer sends the question to the model. The model gets no order data until  
it calls a tool. The tools take no arguments, so it cannot ask about other orders.  
At most three calls per question. AnswerCheck compares the answer with the data.  
A refused, slow (8 s) or missing answer is replaced by TemplateAnswerer.  
Equal questions share one answer for 10 minutes. A person gets 10 model answers,  
then one a minute. The log shows calls, tokens and saved questions.  

## 18. RATE LIMITS (LIVE)

Person: 600 calls at once, then 20 a second. Address without a token: 120, then 2 a  
second. Wrong passwords per email: 10, then 1 a minute. The answer is 429 with  
Retry-After. Counted in memory. A body may have at most 256 KB (413).
