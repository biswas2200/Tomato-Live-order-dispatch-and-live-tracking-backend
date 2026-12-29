# DATABASE SCHEMA, VERSION 1 (POSTGRESQL + POSTGIS)

IMPLEMENTED (checked against the code on 2026-12-26)

Built: all tables below. V1 to V8 are live. V8 belongs to the two-orders bonus and

went live on 2026-12-27.

Different from the design

- fleets was added, and dispatch matches on it.
- riders.id is the user id. There is no user_id column.
- last_seen_at moved from riders to rider_locations.
- order_items is a real table. pickup_point was dropped, the outlet has the place.
- dispatch_jobs has radius_m and run_at instead of excluded_riders and CLAIMED.
- offers also know DECLINED and WITHDRAWN.

Migrations: Flyway, plain SQL under src/main/resources/db/migration. They are the

final word. A committed file is never edited. Hibernate only checks the tables.

V1  PostGIS extension  
V2  fleets, outlets, users, riders  
V3  orders, order_items  
V4  payment_events  
V5  rider_locations  
V6  offers, dispatch_jobs  
V7  delivery_otps  
V8  trip_id and trip_stop on orders  

## HOW THE TABLES ARE CONNECTED

Only the key columns are shown. PK is the primary key, FK a foreign key. Each line is
named after the column that connects the two tables. A fork at the end of a line means
many, a bar means one, and a circle means there can be none.

```mermaid
erDiagram
    fleets ||--o{ outlets : "fleet_id"
    fleets ||--o{ riders : "fleet_id"
    outlets |o--o{ users : "outlet_id"
    outlets |o--o{ riders : "outlet_id"
    outlets ||--o{ orders : "outlet_id"
    users ||--o| riders : "id"
    users ||--o{ orders : "customer_id"
    riders ||--o| rider_locations : "rider_id"
    riders |o--o{ orders : "rider_id"
    riders ||--o{ offers : "rider_id"
    orders ||--o{ offers : "order_id"
    orders ||--o{ order_items : "order_id"
    orders ||--o{ dispatch_jobs : "order_id"
    orders ||--o| delivery_otps : "order_id"
    orders |o..o{ payment_events : "order_id, no FK"

    fleets {
        uuid id PK
    }
    outlets {
        uuid id PK
        uuid fleet_id FK "to fleets"
    }
    users {
        uuid id PK
        uuid outlet_id FK "to outlets"
    }
    riders {
        uuid id PK, FK "to users"
        uuid fleet_id FK "to fleets"
        uuid outlet_id FK "to outlets"
    }
    rider_locations {
        uuid rider_id PK, FK "to riders"
    }
    orders {
        uuid id PK
        uuid customer_id FK "to users"
        uuid outlet_id FK "to outlets"
        uuid rider_id FK "to riders"
    }
    order_items {
        uuid order_id PK, FK "to orders"
        int line PK
    }
    offers {
        uuid id PK
        uuid order_id FK "to orders"
        uuid rider_id FK "to riders"
    }
    dispatch_jobs {
        bigint id PK
        uuid order_id FK "to orders"
    }
    delivery_otps {
        uuid order_id PK, FK "to orders"
    }
    payment_events {
        text event_id PK
        uuid order_id "not a FK"
    }
```

- A primary key that is also a foreign key gives 1 to 1: `riders`, `rider_locations`
  and `delivery_otps`.
- `order_items` has a primary key of two columns, so an order can have many items.
- `payment_events.order_id` is not a foreign key, so its line is dotted.

## TABLES

TABLE fleets

id                 UUID, primary key  
eval               boolean, true for test fleets  
created_at         timestamptz  

TABLE outlets

id                 UUID, primary key  
fleet_id           UUID, not null, references fleets(id)  
name               text, not null  
location           geography(Point, 4326), not null  
created_at         timestamptz  

TABLE users

id                 UUID, primary key  
role               CUSTOMER, RIDER, OUTLET_STAFF or ADMIN  
email              text, unique, always lower case  
password_hash      text (BCrypt, never plain text)  
name               text  
outlet_id          UUID, references outlets(id), required for OUTLET_STAFF  
eval               boolean, true for test people  
created_at         timestamptz  

TABLE riders

id                 UUID, primary key, the same as users.id  
fleet_id           UUID, not null, references fleets(id)  
outlet_id          UUID, references outlets(id)  
approval_status    PENDING, APPROVED or REJECTED  
capacity           integer, above 0  
active_count       integer, between 0 and capacity  

TABLE rider_locations

rider_id           UUID, primary key, references riders(id)  
position           geography(Point, 4326), GiST index  
speed_mps          double precision, smoothed, null when unknown  
recorded_at        timestamptz, the time the rider sent  
last_seen_at       timestamptz, the time we saved it, used for "offline"  
note               one row per rider, no history. last_seen_at has no index and the  
table keeps free space, so a standing rider is cheap to update  

TABLE orders

id                 UUID, primary key  
customer_id        UUID, references users(id)  
outlet_id          UUID, references outlets(id)  
rider_id           UUID, references riders(id), empty until accepted  
status             PLACED, ACCEPTED, READY, PICKED_UP, DELIVERED or CANCELLED  
payment_status     PENDING, PAID, FAILED or REFUND_PENDING  
total_amount       numeric(12,2), above 0  
idempotency_key    text, unique per customer  
eval               boolean, copied from the customer: delivery without a code  
dropoff_point      geography(Point, 4326), may be missing  
cancel_reason      text  
delay_label        text, set by the delay rules  
trip_id            UUID, the same for both orders of a trip  
trip_stop          1 or 2, set exactly when trip_id is set  
created_at, accepted_at, ready_at, picked_up_at, delivered_at, cancelled_at  

TABLE order_items

order_id, line     primary key  
name               text  
price              numeric(12,2), null when only a total was sent  
quantity           integer, above 0  

TABLE offers

id                 UUID, primary key  
order_id           UUID, references orders(id)  
rider_id           UUID, references riders(id)  
status             OFFERED, ACCEPTED, DECLINED, EXPIRED or WITHDRAWN  
expires_at         timestamptz  
created_at         timestamptz  

TABLE dispatch_jobs

id                 bigint, primary key  
order_id           UUID, references orders(id)  
status             PENDING or DONE  
radius_m           integer, grows with each try  
run_at             timestamptz, not before this time  
created_at         timestamptz  

TABLE delivery_otps

order_id           UUID, primary key, references orders(id). A resend overwrites it  
otp_hash           text (HMAC-SHA256 of order id and code, never the code)  
issued_at          timestamptz  
expires_at         timestamptz (15 minutes later)  
attempts           0 to 3  
resend_count       0 to 3  
used_at            timestamptz, set when the delivery is confirmed  

TABLE payment_events

event_id           text, primary key (recognises a replay)  
event_type         text  
order_id           UUID, no foreign key  
received_at        timestamptz  

## INTEGRITY RULES THE DATABASE ENFORCES

One user per email. Outlet staff always have an outlet.  
active_count is never negative and never above capacity.  
One order per customer and idempotency key.  
An order that is picked up or delivered has a rider.  
One live offer and one accepted offer per order (two partial unique indexes).  
One waiting dispatch job per order.  
One stored event per payment event id.  
One code row per order, at most 3 tries and 3 resends.  
A trip has at most one order for each of its two stops.  

## OTHER INDEXES

riders (fleet_id, approval_status); outlets (fleet_id)  
orders (outlet_id, status); orders (customer_id, created_at);  
orders (rider_id) for READY and PICKED_UP  
rider_locations: GiST on position  
offers (order_id, rider_id); offers (rider_id) and (expires_at) for live offers  
dispatch_jobs (run_at) for waiting jobs  

## NOT BUILT

Position history. Customer address book. Refresh tokens.  
UNLOGGED positions: not needed, 4,000 positions a second were accepted.
