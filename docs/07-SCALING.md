# SCALING, VERSION 1

IMPLEMENTED (checked against the code on 2026-12-26)

Measured (all rounds in simulator-results.txt). No run had a double assignment or a

rider over capacity.

Laptop, 100 riders, 300 orders in 2 minutes  
next offer 24 ms after the deadline at p99  
Laptop, database 10 ms away, 500 riders, 1,500 orders in 1 minute  
first offer after 0.18 s typical, 0.48 s at p99 (24 s before the dispatch fix)  
Laptop, positions only  
4,000 a second accepted. The target is 2,000. The limit was not reached  
Live, Render free plan and Neon, 100 riders, 300 orders in 2 minutes  
all delivered, first offer after 10.8 s typical. The free processor is the limit  

Laptop, two orders on one trip, 300 orders in 2 minutes  
1 percent of the way saved in normal traffic, 6 percent at a busy lunch  

What really broke first

Workers waiting for the same nearest rider. Fixed by skipping a busy rider, and  
with 16 workers and 40 connections as defaults.  

Not measured

Orders and heavy position load together, many open streams, a full day at  
50,000 or 500,000 orders, more than one instance.  

Load ladder (each step is ten times the one before)

50 users (development), then 500, then 5,000, then 50,000 orders a day (the  
brief's target), then 500,000 orders a day (the load test).  
The brief says 50,000 orders a day. The user's note says "50,000 users".  
This file uses the brief's figure: orders per day.  

Rough numbers (assumptions, to be measured)

At 50,000 orders a day: about 0.6 orders per second on average, a little  
over 5 at peak. The dispatch queue handles this easily.  
At 500,000 orders a day: about 6 per second on average, about 60 at peak.  
Rider pings: about 25,000 riders, about 10,000 online at peak, one ping each  
5 seconds, gives about 2,000 pings per second at the ten-times load. This is  
the tightest part.  

How version 1 scales, with no change to the design

Database: one PostgreSQL primary. Fits the target with tuning and a sized plan.  
Pings: one batched upsert every half second, slim hot table.  
Queue: SKIP LOCKED lets more worker threads or instances share the queue.  
Timers: the loop reads the database, so a second instance is also safe.  
Connections: the pool size is the true ceiling and is set explicitly.  
Concurrency: virtual threads, capped per kind of work.  

What is needed to scale further (in order of likelihood)

1. More application instances. Safe because the queue, the claims and the  
timer all live in the database. Live streams and wake-ups then need a relay  
between instances (LISTEN/NOTIFY). It is not built.  
2. Read replicas for reads (tracking reads, order lookups). Writes stay on  
the primary.  
3. Partitioning the location data by time or region, if the ping table grows.  
4. Moving only live positions out of the database (for example to an  
in-memory store), if the ping write rate is still too high. This brings  
back a sync question, so it comes last.  
5. A separate worker process for dispatch, if the worker and the web traffic  
compete for resources.  

How the design is distributed from day 1

Each feature is a module with a public interface, so a module can later run  
as its own process without changing callers (Spring Modulith keeps the  
boundaries).  
No state lives in application memory except live stream connections, the ping  
batch, rate limit counters and remembered support answers, which can be lost on a crash without breaking correctness.  
All correctness rules are in the database, so any number of instances can  
run them.  

What would break first (expected before measuring)

The ping write rate, at about 2,000 per second on the primary.  
The LISTEN/NOTIFY commit lock, if notifications are sent too often.  
The connection pool, if too many requests wait for a connection.  
Each has a measurement in the load ladder (see 08-ROADMAP.txt, checkpoints).  

Load test procedure (summary; the test plan itself is separate and not here)

Run the G2 simulator at each step of the ladder.  
Record: orders per second, pings per second, database CPU, lateness of the  
next offer (p50, p99, max), double assignments (must be zero), and refused  
late accepts (must be correct).  
Move to the next step only when the current step meets its target.
