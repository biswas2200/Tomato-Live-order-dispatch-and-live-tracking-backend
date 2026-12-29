## ROADMAP, VERSION 1

IMPLEMENTED (checked against the code on 2026-12-26)

All steps M0 to M9 are done, except the longest load tests in M8.

The app is live at https://tomato-live-b1va.onrender.com.

Next

Finish the two-orders bonus and put it live. Then submission. Interview last.  

Order of work. Each step ends with a checkpoint. Do not start a step until the

previous checkpoint passes.

STEP M0. Connect the app to the database

Status: DONE.  
Work: dependencies, local settings, first migration (PostGIS), test container.  
Checkpoint: the context test passes against a local PostGIS container.  

STEP M1. Schema

Status: DONE (migrations V1 to V7).  
Work: tables in 04-SCHEMA.txt, added as Flyway migrations.  
Checkpoint: migrations run clean on an empty database. A test confirms each  
constraint rejects a bad row.  

STEP M1B. Accounts and login

Status: DONE.  
Work: users and outlets tables (V2), signup for customers and riders, login  
returning a JWT, BCrypt hashes, outlet staff seed, rider approval endpoint.  
Checkpoint: a customer and a rider can sign up and log in. A wrong password is  
refused. A rider cannot get offers until approved.  

STEP M2. Orders and state machine

Status: DONE.  
Work: create order (with idempotency key), read order, status changes, and the  
handover OTP (issue on PICKED_UP, resend, verify to DELIVERED).  
Checkpoint: an illegal move is refused. A repeated create returns the same order.  
Checkpoint: DELIVERED is set only with the correct OTP. Three wrong tries lock it.  

STEP M3. Rider locations

Status: DONE.  
Work: ping endpoint, batched upsert, last_seen_at, speed estimate.  
Checkpoint: a rider silent for 61 seconds is excluded from nearest queries.  
Checkpoint: batching writes at 5 second pings, measured in the simulator.  

STEP M4. Dispatch

Status: DONE (plus decline).  
Work in this order:  
4a. nearest-rider query (radius and nearest first)  
4b. dispatch queue with SKIP LOCKED, written in the same transaction as READY  
4c. offer creation and capacity rules  
4d. offer timer loop (sleep until the next deadline)  
4e. accept endpoint (conditional update)  
Checkpoint: race tests pass (two workers, one order; capacity limit).  
Checkpoint: a late accept is refused; the next rider gets the offer on time.  

STEP M5. Live tracking

Status: DONE.  
Work: SSE stream per order, ETA with road factor and ping-based speed.  
Checkpoint: a test subscribes, sends a ping, and receives the position event.  

STEP M6. Payments webhook

Status: DONE.  
Work: signature check, timestamp window, processed-event table.  
Checkpoint: valid event accepted; bad signature refused; replayed event ignored.  

STEP M7. Security hardening, errors and docs

Status: DONE (plus rate limits and guided API docs).  
Work: role checks on every endpoint, ProblemDetail errors, springdoc at the docs path.  
Checkpoint: an unauthenticated call to a protected endpoint is refused with  
ProblemDetail. The API document is generated and served.  

STEP M8. Simulator and load ladder

Status: PARTLY DONE. The brief's load and 1,500 orders a minute are measured. The steps  
of 50,000 and 500,000 orders a day were not run as a whole day.  
Work: Python simulator (G2). Run the ladder: 50, 500, 5,000, 50,000, 500,000.  
Checkpoint at each step: targets in 07-SCALING.txt are met, or the open  
question for that step (Q2, Q6, Q7, Q8) is answered.  

STEP M9. Deploy and write-up

Status: DONE. Live on Render since 2026-12-25.  
Work: choose the host (Q11 first), deploy the Docker image, point DATABASE_URL  
at Neon, update the README and run instructions.  
Checkpoint: the deployed app answers the health endpoint, and the simulator  
runs against it.  

## AFTER VERSION 1

AI support: DONE and live (2026-12-26).  
Rate limits: DONE and live.  
Two orders on one trip: DONE, measured and live (2026-12-27).  
Surge pricing: not built.  
Small trained model for delay labels: parked (Q10).  
JSON logs, tracing, own metrics: not built, no requirement so far.  
Relay between instances: parked (Q3).  

## DEPENDENCIES BETWEEN STEPS

M1 needs M0. M1B needs M1. M2 and M3 need M1. M2 needs M1B (customer identity).  
M4 needs M2, M3 and M1B (outlet-scoped riders). M5 needs M4.  
M6 needs M2. M7 can run alongside M2 to M6. M8 needs M4 to M6.  
M9 needs M8 and the host decision.
