# DATA FLOW DIAGRAMS (DFD), VERSION 1

IMPLEMENTED (checked against the code on 2026-12-26)

Built: all processes P1 to P10, plus P11 (support) and P12 (test people).

Different from the design

- P2: capacity is not claimed when offering, only when accepting.
- P5: pings wait half a second, not one second.
- P8: rules only, no language model for labels.
- P4: declining was added.

New flow, live since 2026-12-27: P2 asks a rider with a matching order first, and P4 saves

the shared trip.

Notation used in this file

```text
  [Name]    external entity (a person or system outside our app)
  (Name)    process (code that transforms data)
  [[Name]]  data store (a database table or group of tables)
  -->       data flow, with the data named on the arrow
```

## LEVEL 0 (CONTEXT)

```text
  [Outlet staff] --order status (READY), approvals--> (Tomato Live backend) --order state--> [Outlet staff]
  [Customer]     --signup, login, place order, track, OTP resend--> (Tomato Live backend)
                 <--status, ETA, position, handover OTP (SSE)-- (Tomato Live backend)
  [Rider app]    --signup, login, location ping, accept, OTP--> (Tomato Live backend)
                 <--offer-- (Tomato Live backend)
  [Payment provider] --signed webhook--> (Tomato Live backend)
  (Tomato Live backend) --> [[PostgreSQL + PostGIS]]  (all state)
```

## LEVEL 1 (PROCESSES INSIDE THE BACKEND)

P1 Order API  
in:  create order (Idempotency-Key), status change to READY  
out: order row saved, dispatch job saved (same transaction)  
store: [[orders]], [[dispatch_jobs]]  

P2 Dispatch worker  
in:  dispatch job (claimed with SKIP LOCKED)  
first: saves the waiting pings (P5), so the newest positions count  
reads: [[riders]], [[rider_locations]] (riders within radius, online, with capacity)  
reads: [[orders]] (riders already collecting here for the same direction, asked first)  
out: [[offers]] row (status OFFERED, expires_at = now + 30 s)  
no rider: the job runs again after 10 s with a wider radius. 5 minutes after  
READY the order is cancelled and marked for a refund  
capacity is claimed only at accept (P4). Live offers count when choosing  

P3 Offer timer loop  
in:  earliest expires_at among OFFERED offers (sleeps until then)  
out: offers past their deadline set to EXPIRED  
out: next dispatch job created for the order (next nearest rider)  

P4 Accept API (rider)  
in:  accept request for an offer  
check: offer still OFFERED and expires_at > now()  
out: order assigned to rider (conditional update), capacity updated,  
offer set to ACCEPTED, both orders put on one trip when they fit  
decline: offer set to DECLINED, new dispatch job at once  

P5 Location ingestion  
in:  rider ping every 5 seconds (lat, lng, time)  
buffer: newest ping per rider, held up to half a second  
out: one batched upsert into [[rider_locations]] (position, last_seen_at, speed estimate)  

P6 Tracking stream  
reads: order state, rider position, ETA  
out: Server-Sent Events to the customer  
computes: ETA with road factor and ping-based speed (active orders only)  

P7 Payment webhook  
in:  signed event (id, type, order id, amount)  
check: signature (HMAC-SHA256), time window, event id not already stored  
out: [[payment_events]] row, order payment status updated  

P9 Handover (OTP)  
in:  rider's OTP submission; order in PICKED_UP  
check: attempts under 3, OTP not expired, HMAC matches, rider is the assigned rider  
out: order DELIVERED, OTP marked used, rider active_count down by one (one transaction)  
issue: on PICKED_UP, a 6-digit OTP is created; only its HMAC is stored, and it is pushed  
on the customer's SSE stream. Resend allowed 3 times per order.  

P10 Accounts (signup, login)  
in:  signup (customer or rider), login (email, password)  
check: unique email, BCrypt password hash, rider approval status  
out: users row; a signed JWT (sub, role, outlet_id), 1 hour lifetime  

P8 Delay classifier (rules)  
in:  order timeline (timestamps of each state change)  
out: delay label stored with the order, for operations  
no language model: rules cover it, and support explains the label  

P11 Support  
in:  question of a customer, optional order id  
reads: the order, its ETA and its delay label, through tools without arguments  
calls: [Language model] (at most 3 calls), answers remembered for 10 minutes  
check: the answer must agree with the order data, else a fixed sentence answers  

P12 Test people (only with EVAL_ENABLED=true)  
in:  number of riders, restaurants and customers, and a place  
out: [[users]], [[outlets]], [[riders]] of one shared fleet, and a token for each  

## DATA STORES

[[orders]]           orders and their state  
[[order_items]]      items within an order  
[[riders]]           rider profile, approval, capacity, active_count  
[[rider_locations]]  current position and last_seen_at per rider (GiST index)  
[[offers]]           one row per offer: order, rider, status, expires_at  
[[dispatch_jobs]]    queue of orders waiting for a dispatch decision  
[[payment_events]]   processed webhook event ids (unique)  
[[users]]            customers, riders and outlet staff, with BCrypt hashes and roles  
[[outlets]]          Tomato outlets  
[[fleets]]           groups of riders that serve an outlet  
[[delivery_otps]]    one row per order: OTP hash, attempts, resend count, expiry, used time  

## FLOW RULES

Every arrow from a process into a store is a database write inside a  
transaction, unless the text says otherwise.  
No process holds an HTTP request open while it waits for a rider.
