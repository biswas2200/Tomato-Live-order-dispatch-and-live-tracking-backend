# SIMULATOR RESULTS, 2026-12-24

IMPLEMENTED (2026-12-26): the simulator (simulate.py), the position test (pings.py)

and an independent database check (check.sql). Six rounds so far:

1 laptop   2 database 10 ms away   3 real Neon from the laptop (failed: too far)  
4 after the dispatch fix   5 the live link   6 two orders on one trip  

Round 2 and 3 led to the fix measured in round 4.

Machine

Laptop, Intel i5-12450HX, 12 threads, 11 GB memory. Backend (768 MB heap),  
PostgreSQL 16 with PostGIS (default settings, in Docker) and the simulator all  
ran on it together. A run against Neon will have slower database calls.  

Summary

- 100 riders, 300 orders in 2 minutes (the brief's test): passed. No double
assignment, no rider over capacity, all 300 delivered.  
- Next offer after an ignored one (Q2): p50 10 ms, p99 24 ms, max 26 ms.
Target: p99 under 1 s, max under 2 s. Only 45 offers, so p99 is a rough figure.  
- 500 riders, 1,500 orders in 1 minute: passed. p99 22 ms, max 59 ms.
- 2,000 riders, 3,000 orders in 1 minute: NOT a valid result, stopped by hand.
The simulator is one Python process and used a whole core, so simulated  
riders stopped sending positions and answering. The backend still answered a  
health check in 9 ms. Finding its real limit for orders needs a faster simulator.  
- Rider positions (Q6): 2,000 a second (target) and 4,000 a second, all
accepted. The limit was not reached.  

Not measured

Neon, a network between the parts, runs longer than a few minutes, orders and  
heavy position load together, many open streams.  

## RIDER POSITIONS (Q6)

10,000 riders, one position every 5 s, 60 s

Accepted 2,003 a second, 0 refused  
Answer time: p50 1.3 ms, p99 3.4 ms, max 16 ms  
Database CPU 6 percent of one core (one sample)  
Backend CPU 84 core-seconds in about 65 s  
Age of the stored positions: p50 2.4 s, max 4.7 s (5 s is the sending interval)  
Write-ahead log 64 MB, table and indexes 12 MB  

20,000 riders, one position every 5 s, 60 s

Accepted 4,001 a second, 0 refused  
Answer time: p50 1.5 ms, p99 9.5 ms, max 49 ms  
Database CPU 10 percent of one core (one sample)  
Backend CPU 195 core-seconds in about 65 s  
Age of the stored positions: p50 2.9 s, max 5.3 s  
Write-ahead log 123 MB, table and indexes 20 MB  

## FULL OUTPUT, 100-RIDERS

Riders 100, orders 300, placed over 120 s, run time 166 s

Requests 22885, 138 per second

Orders at the end

DELIVERED: 300  

Times in milliseconds (p50, p99, max)

READY until a rider saw the offer: 560, 1004, 1022 (300 times)  
accept: 8, 25, 49 (600 times)  
change status: 7, 17, 48 (1200 times)  
create order: 8, 23, 47 (300 times)  
decline: 6, 17, 17 (32 times)  
list offers: 3, 8, 17 (16477 times)  
pay: 5, 8, 12 (300 times)  
ping: 2, 5, 20 (3309 times)  
read order: 2, 4, 6 (667 times)  

Other counts

offers declined: 32  
offers ignored: 45  

Live stream events

eta: 258  
handover_otp: 50  
position: 258  
status: 349  
streams ended by the server: 50  

Problems: 0

exit 0

Database check

Orders accepted by more than one rider (must be 0)

0

Riders whose stored count differs from their open orders (must be 0)

0

Riders over capacity (must be 0)

0

Finished orders that still have a live offer or a waiting job (must be 0)

0

Offers by status

## ACCEPTED 300

## DECLINED 32

## EXPIRED 45

Milliseconds from the deadline of an ignored offer until the next offer

45 10 24 26

Milliseconds from READY until the first offer

300 10 23 29

## FULL OUTPUT, 500-RIDERS

Riders 500, orders 1500, placed over 60 s, run time 169 s

Requests 50309, 297 per second

Orders at the end

DELIVERED: 1500  

Times in milliseconds (p50, p99, max)

READY until a rider saw the offer: 2690, 5004, 5047 (1500 times)  
accept: 6, 26, 75 (3000 times)  
change status: 5, 20, 75 (6000 times)  
create order: 5, 23, 77 (1500 times)  
decline: 5, 22, 27 (190 times)  
list offers: 2, 10, 62 (16889 times)  
pay: 4, 18, 79 (1500 times)  
ping: 2, 10, 94 (16901 times)  
read order: 2, 4, 31 (4329 times)  

Other counts

offers declined: 190  
offers ignored: 195  

Live stream events

eta: 252  
handover_otp: 50  
position: 252  
status: 333  
streams ended by the server: 50  

Problems: 0

exit 0

Database check

Orders accepted by more than one rider (must be 0)

0

Riders whose stored count differs from their open orders (must be 0)

0

Riders over capacity (must be 0)

0

Finished orders that still have a live offer or a waiting job (must be 0)

0

Offers by status

## ACCEPTED 1500

## DECLINED 190

## EXPIRED 195

Milliseconds from the deadline of an ignored offer until the next offer

195 7 22 59

Milliseconds from READY until the first offer

1500 8 39 130

## SECOND ROUND: DATABASE FURTHER AWAY, 2026-12-24

Same laptop. 10 ms of network delay was added to every answer of the database,

to imitate a remote host. This is not a measurement of Neon itself.

100 riders, 300 orders in 2 minutes (the brief's test)

No delay:  passed. Next offer after an ignored one: p50 16 ms, p99 50 ms, max 65 ms.  
10 ms:     passed. Next offer: p50 160 ms, p99 246 ms, max 263 ms.  
First offer after READY: p50 181 ms, p99 444 ms.  

500 riders, 1,500 orders in 1 minute, 10 ms

Correct: all delivered, no double assignment, nobody over capacity.  
TOO SLOW: first offer after READY p50 24 s, max 42 s. Next offer after an  
ignored one p50 21 s, max 42 s. The target is under 1 s at p99.  
Likely cause (not proven): four workers each handle one order at a time, and  
every order needs several trips to the database. Without delay the same load  
took 8 ms at p50. To test: more workers (dispatch.workers), more connections.  

10,000 riders, 2,000 positions a second, 10 ms

All accepted, p50 1.3 ms, p99 2.7 ms.  

FULL OUTPUT, net0

Riders 100, orders 300, placed over 120 s, run time 229 s

Requests 30290, 132 per second

Orders at the end

DELIVERED: 300  

Times in milliseconds (p50, p99, max)

READY until a rider saw the offer: 574, 1015, 1027 (300 times)  
accept: 15, 47, 70 (600 times)  
change status: 15, 36, 56 (1200 times)  
create order: 16, 40, 73 (300 times)  
decline: 13, 26, 26 (37 times)  
list offers: 6, 25, 75 (22613 times)  
pay: 10, 37, 52 (300 times)  
ping: 6, 21, 46 (4569 times)  
read order: 5, 12, 28 (671 times)  

Other counts

offers declined: 37  
offers ignored: 45  

Live stream events

eta: 254  
handover_otp: 50  
position: 254  
status: 336  
streams ended by the server: 50  

Problems: 0

exit 0

Orders accepted by more than one rider (must be 0)

0

Riders whose stored count differs from their open orders (must be 0)

0

Riders over capacity (must be 0)

0

Finished orders that still have a live offer or a waiting job (must be 0)

0

Offers by status

## ACCEPTED 300

## DECLINED 37

## EXPIRED 45

Milliseconds from the deadline of an ignored offer until the next offer

45 16 50 65

Milliseconds from READY until the first offer

300 19 80 163

FULL OUTPUT, net10

Riders 100, orders 300, placed over 120 s, run time 178 s

Requests 23648, 133 per second

Orders at the end

DELIVERED: 300  

Times in milliseconds (p50, p99, max)

READY until a rider saw the offer: 665, 1246, 1368 (300 times)  
accept: 91, 112, 141 (600 times)  
change status: 82, 108, 139 (1200 times)  
create order: 75, 94, 115 (300 times)  
decline: 63, 79, 79 (29 times)  
list offers: 26, 39, 86 (17216 times)  
pay: 52, 68, 69 (300 times)  
ping: 5, 18, 55 (3549 times)  
read order: 37, 44, 46 (454 times)  

Other counts

offers declined: 29  
offers ignored: 37  

Live stream events

eta: 255  
handover_otp: 50  
position: 255  
status: 348  
streams ended by the server: 50  

Problems: 0

exit 0

Orders accepted by more than one rider (must be 0)

0

Riders whose stored count differs from their open orders (must be 0)

0

Riders over capacity (must be 0)

0

Finished orders that still have a live offer or a waiting job (must be 0)

0

Offers by status

## ACCEPTED 300

## DECLINED 29

## EXPIRED 37

Milliseconds from the deadline of an ignored offer until the next offer

37 160 246 263

Milliseconds from READY until the first offer

300 181 444 472

FULL OUTPUT, net10b

Riders 500, orders 1500, placed over 60 s, run time 207 s

Requests 54971, 266 per second

Orders at the end

DELIVERED: 1500  

Times in milliseconds (p50, p99, max)

READY until a rider saw the offer: 28341, 46299, 46793 (1500 times)  
accept: 88, 4225, 8705 (3000 times)  
change status: 79, 4930, 11311 (6000 times)  
create order: 70, 5955, 11663 (1500 times)  
decline: 59, 4741, 5966 (206 times)  
list offers: 25, 3527, 14309 (19858 times)  
pay: 48, 6091, 11476 (1500 times)  
ping: 4, 3925, 12322 (20613 times)  
read order: 35, 47, 514 (2294 times)  

Other counts

offers declined: 206  
offers ignored: 184  

Live stream events

eta: 262  
handover_otp: 50  
position: 262  
status: 343  
streams ended by the server: 50  

Problems: 0

exit 0

Orders accepted by more than one rider (must be 0)

0

Riders whose stored count differs from their open orders (must be 0)

0

Riders over capacity (must be 0)

0

Finished orders that still have a live offer or a waiting job (must be 0)

0

Offers by status

## ACCEPTED 1500

## DECLINED 206

## EXPIRED 184

Milliseconds from the deadline of an ignored offer until the next offer

184 20866 41888 42073

Milliseconds from READY until the first offer

1500 24265 41907 42294

## THIRD ROUND: REAL NEON DATABASE, 2026-12-24

Backend and simulator on the laptop, database on a temporary Neon branch in US

East, about 300 ms per round trip. 100 riders, 300 orders in 2 minutes.

Run 1, normal settings (20 connections, 4 workers): FAILED, stopped after about

10 minutes. 67 of 300 delivered. First offer after READY: p50 321 s, max 514 s.

At least 21 requests failed because no connection was free within 30 s.

Run 2, 90 connections and 30 workers: FAILED. No request lacked a connection, but

the first offer still came after 204 s at p50, measured while it was running.

In both runs: no double assignment, nobody over capacity.

Cause of the slow offers (seen in the running system)

Most workers were waiting for the row lock of a rider. All test outlets are  
at one place, so all workers choose the same nearest rider, and only one at a  
time can hold that rider. Each holds it for several round trips.  
This corrects the second round: too few workers is not the main cause.  

Database check, run 1

stopped by hand after about 10 minutes

orders DELIVERED 67

orders PLACED 6

orders ACCEPTED 2

orders PICKED_UP 2

orders READY 223

Orders accepted by more than one rider (must be 0)

0

Riders whose stored count differs from their open orders (must be 0)

0

Riders over capacity (must be 0)

0

Finished orders that still have a live offer or a waiting job (must be 0)

0

Offers by status

## ACCEPTED 70

## DECLINED 12

## EXPIRED 9

## OFFERED 3

Milliseconds from the deadline of an ignored offer until the next offer

0

Milliseconds from READY until the first offer

95 321161 513401 513757

requests failed without a free connection: 21

Database check, run 2

## READY 148

## DELIVERED 152

Orders accepted by more than one rider (must be 0)

0

Riders whose stored count differs from their open orders (must be 0)

0

Riders over capacity (must be 0)

0

Finished orders that still have a live offer or a waiting job (must be 0)

0

Offers by status

## ACCEPTED 153

## DECLINED 22

## EXPIRED 44

## OFFERED 29

Milliseconds from the deadline of an ignored offer until the next offer

0

Milliseconds from READY until the first offer

245 229584 367098 379805

## FOURTH ROUND: AFTER THE DISPATCH FIX, 2026-12-24

Database 10 ms away (simulated), 500 riders, 1,500 orders in 1 minute.

First offer after READY, then next offer after an ignored one, both p50 / p99:

Before the fix, 4 workers, 20 connections

24.3 s / 41.9 s     20.9 s / 41.9 s  

After the fix, 4 workers, 20 connections

6.9 s / 16.4 s      5.1 s / 16.4 s  

After the fix, 16 workers, 40 connections (now the defaults)

0.18 s / 0.48 s     0.17 s / 0.35 s  

The brief's load (100 riders, 300 orders in 2 minutes), new defaults

0.19 s / 0.28 s     0.17 s / 0.22 s  

All runs: every order delivered, no double assignment, nobody over capacity, no

errors in the log. Not repeated against the real Neon database.

FULL OUTPUT, r4

workers 4, connections 20

Riders 500, orders 1500, placed over 60 s, run time 162 s

Requests 46207, 286 per second

Orders at the end

DELIVERED: 1500  

Times in milliseconds (p50, p99, max)

READY until a rider saw the offer: 9927, 20009, 21520 (1500 times)  
accept: 86, 121, 157 (3000 times)  
change status: 76, 115, 201 (6000 times)  
create order: 68, 124, 270 (1500 times)  
decline: 57, 88, 89 (195 times)  
list offers: 23, 52, 181 (15981 times)  
pay: 46, 85, 110 (1500 times)  
ping: 2, 14, 165 (16100 times)  
read order: 33, 38, 84 (1931 times)  

Other counts

offers declined: 195  
offers ignored: 185  

Live stream events

eta: 265  
handover_otp: 50  
position: 265  
status: 345  
streams ended by the server: 50  

Problems: 0

Orders accepted by more than one rider (must be 0)

0

Riders whose stored count differs from their open orders (must be 0)

0

Riders over capacity (must be 0)

0

Finished orders that still have a live offer or a waiting job (must be 0)

0

Offers by status

## ACCEPTED 1500

## DECLINED 195

## EXPIRED 185

Milliseconds from the deadline of an ignored offer until the next offer

185 5149 16407 16436

Milliseconds from READY until the first offer

1500 6880 16405 16584

errors in the log: 0

FULL OUTPUT, r16

workers 16, connections 40

Riders 500, orders 1500, placed over 60 s, run time 169 s

Requests 47480, 281 per second

Orders at the end

DELIVERED: 1500  

Times in milliseconds (p50, p99, max)

READY until a rider saw the offer: 3030, 5249, 5595 (1500 times)  
accept: 86, 128, 317 (3000 times)  
change status: 75, 125, 306 (6000 times)  
create order: 67, 148, 291 (1500 times)  
decline: 55, 85, 137 (181 times)  
list offers: 23, 48, 325 (16724 times)  
pay: 46, 97, 268 (1500 times)  
ping: 2, 36, 281 (16843 times)  
read order: 33, 36, 125 (1732 times)  

Other counts

offers declined: 181  
offers ignored: 193  

Live stream events

eta: 255  
handover_otp: 50  
position: 255  
status: 347  
streams ended by the server: 50  

Problems: 0

Orders accepted by more than one rider (must be 0)

0

Riders whose stored count differs from their open orders (must be 0)

0

Riders over capacity (must be 0)

0

Finished orders that still have a live offer or a waiting job (must be 0)

0

Offers by status

## ACCEPTED 1500

## DECLINED 181

## EXPIRED 193

Milliseconds from the deadline of an ignored offer until the next offer

193 166 352 466

Milliseconds from READY until the first offer

1500 184 482 958

errors in the log: 0

FULL OUTPUT, r100

workers 16, connections 40

Riders 100, orders 300, placed over 120 s, run time 169 s

Requests 22665, 134 per second

Orders at the end

DELIVERED: 300  

Times in milliseconds (p50, p99, max)

READY until a rider saw the offer: 715, 1220, 1328 (300 times)  
accept: 87, 113, 142 (600 times)  
change status: 76, 97, 127 (1200 times)  
create order: 69, 103, 191 (300 times)  
decline: 58, 63, 63 (33 times)  
list offers: 23, 33, 52 (16431 times)  
pay: 47, 56, 91 (300 times)  
ping: 2, 6, 22 (3380 times)  
read order: 33, 35, 44 (421 times)  

Other counts

offers declined: 33  
offers ignored: 34  

Live stream events

eta: 259  
handover_otp: 50  
position: 259  
status: 349  
streams ended by the server: 50  

Problems: 0

Orders accepted by more than one rider (must be 0)

0

Riders whose stored count differs from their open orders (must be 0)

0

Riders over capacity (must be 0)

0

Finished orders that still have a live offer or a waiting job (must be 0)

0

Offers by status

## ACCEPTED 300

## DECLINED 33

## EXPIRED 34

Milliseconds from the deadline of an ignored offer until the next offer

34 168 215 218

Milliseconds from READY until the first offer

300 186 281 290

errors in the log: 0

## FIFTH ROUND: THE LIVE LINK, 2026-12-25

Render free plan (0.1 CPU, 512 MB) and Neon, both in Virginia. The simulator

ran on the laptop, so its times include about 0.3 seconds of network.

8 orders in 20 seconds: all delivered, a rider typically saw the offer after 1.5 s.

100 riders, 300 orders in 2 minutes: all delivered, no double assignment, nobody

over capacity, no errors in the log. But slow: next offer after an ignored one

10.9 s (p50), 22.8 s (p99). The target of 1 second is missed at this load.

## FULL OUTPUT

Riders 100, orders 300, placed over 120 s, run time 310 s

Requests 21935, 71 per second

Orders at the end

DELIVERED: 300  

Times in milliseconds (p50, p99, max)

READY until a rider saw the offer: 14326, 30008, 31751 (300 times)  
accept: 3613, 9198, 10390 (600 times)  
change status: 3514, 9876, 13459 (1200 times)  
create order: 3692, 9674, 10976 (300 times)  
decline: 3495, 8913, 8913 (38 times)  
list offers: 553, 5750, 19193 (13018 times)  
pay: 3683, 9321, 10167 (300 times)  
ping: 545, 4276, 8550 (6166 times)  
read order: 418, 3072, 3689 (313 times)  

Other counts

offers declined: 38  
offers ignored: 43  

Live stream events

eta: 331  
handover_otp: 50  
position: 331  
status: 333  
streams ended by the server: 50  

Problems: 0

Orders accepted by more than one rider (must be 0)

0

Riders whose stored count differs from their open orders (must be 0)

0

Riders over capacity (must be 0)

0

Finished orders that still have a live offer or a waiting job (must be 0)

0

Offers by status

## ACCEPTED 308

## DECLINED 39

## EXPIRED 43

Milliseconds from the deadline of an ignored offer until the next offer

43 10902 22779 23201

Milliseconds from READY until the first offer

308 10754 21093 21502

## SIXTH ROUND: TWO ORDERS ON ONE TRIP, 2026-12-26

Shared trips on or off, 100 riders and 300 orders in 2 minutes each, laptop.

Kilometres are straight lines from the outlet to the customers.

Normal traffic, 10 outlets, food collected after 3 to 8 seconds

On:  6 trips (12 orders), 7.8 km saved of 750 (1 percent), longest extra way 977 m  
Off: no trips  

Busy lunch, 3 outlets, food collected after 3 to 40 seconds

On:  31 trips (62 orders), 47.4 km saved of 754 (6 percent), longest extra way 866 m  
Off: no trips  

All four runs: 300 of 300 delivered, no double assignment, nobody over capacity.

A rider typically saw the offer after 0.52 to 0.59 s, with and without the feature.

What it means: a trip is shared only when the second order is ready before the rider

has collected the first one. With few orders per outlet this is rare.

## FULL OUTPUT

##### normal-true

Riders 100, orders 300, placed over 120 s, run time 164 s

Requests 22609, 138 per second

Orders at the end

DELIVERED: 300  

Times in milliseconds (p50, p99, max)

READY until a rider saw the offer: 554, 999, 1014 (300 times)  
accept: 9, 26, 35 (600 times)  
change status: 7, 18, 64 (1200 times)  
create order: 8, 18, 130 (300 times)  
decline: 5, 15, 15 (24 times)  
list offers: 3, 9, 43 (16316 times)  
pay: 5, 13, 18 (300 times)  
ping: 2, 7, 41 (3281 times)  
read order: 2, 5, 9 (588 times)  

Other counts

offers declined: 24  
offers ignored: 34  

Live stream events

eta: 253  
handover_otp: 50  
position: 253  
status: 349  
streams ended by the server: 50  

Problems: 0

simulator exit 0

Orders accepted by more than one rider (must be 0)

count

0  

Riders whose stored count differs from their open orders (must be 0)

count

0  

Riders over capacity (must be 0)

count

0  

Finished orders that still have a live offer or a waiting job (must be 0)

count

0  

Offers by status

```text
  status  | count
```

----------+-------

ACCEPTED |   300

DECLINED |    24

EXPIRED  |    34

Milliseconds from the deadline of an ignored offer until the next offer

count | p50 | p99 | max

-------+-----+-----+-----

```text
    34 |  11 |  49 |  60
```

Milliseconds from READY until the first offer

count | p50 | p99 | max

-------+-----+-----+-----

```text
   300 |  14 |  46 |  99
```

Shared trips, orders on them, and kilometres saved after pickup (straight lines)

trips | orders | km_saved | longest_extra_way_m

-------+--------+----------+---------------------

```text
     6 |     12 |      7.8 |                 977
```

Kilometres from the outlet to every customer, one by one

km  

750.3

Order 1 is for a customer 3 km north. Rider 1 accepted it.

Now rider 1 is 1.4 km from the restaurant, and rider 2 only 100 m.

Order 2 is for a customer 3.4 km north. Rider 1 got the offer and accepted it.

Order 1: {"status":"READY","rider_id":"e38c2cec-fe01-44d8-9e13-195bb1e4ef37","trip":{"id":"94a53792-d8c9-47a6-9996-7bb3b9ec8cc4","stop":1,"stops":2}}

Order 2: {"status":"READY","rider_id":"e38c2cec-fe01-44d8-9e13-195bb1e4ef37","trip":{"id":"94a53792-d8c9-47a6-9996-7bb3b9ec8cc4","stop":2,"stops":2}}

Both collected together and delivered: DELIVERED, DELIVERED

##### normal-false

Riders 100, orders 300, placed over 120 s, run time 197 s

Requests 26576, 135 per second

Orders at the end

DELIVERED: 300  

Times in milliseconds (p50, p99, max)

READY until a rider saw the offer: 525, 1005, 1017 (300 times)  
accept: 8, 52, 244 (600 times)  
change status: 7, 55, 437 (1200 times)  
create order: 8, 112, 468 (300 times)  
decline: 6, 83, 83 (45 times)  
list offers: 3, 9, 37 (19542 times)  
pay: 5, 100, 124 (300 times)  
ping: 2, 7, 32 (3924 times)  
read order: 2, 4, 6 (665 times)  

Other counts

offers declined: 45  
offers ignored: 45  

Live stream events

eta: 250  
handover_otp: 50  
position: 250  
status: 347  
streams ended by the server: 50  

Problems: 0

simulator exit 0

Orders accepted by more than one rider (must be 0)

count

0  

Riders whose stored count differs from their open orders (must be 0)

count

0  

Riders over capacity (must be 0)

count

0  

Finished orders that still have a live offer or a waiting job (must be 0)

count

0  

Offers by status

```text
  status  | count
```

----------+-------

ACCEPTED |   300

DECLINED |    45

EXPIRED  |    45

Milliseconds from the deadline of an ignored offer until the next offer

count | p50 | p99 | max

-------+-----+-----+-----

```text
    45 |  11 |  46 |  63
```

Milliseconds from READY until the first offer

count | p50 | p99 | max

-------+-----+-----+-----

```text
   300 |  11 | 130 | 316
```

Shared trips, orders on them, and kilometres saved after pickup (straight lines)

trips | orders | km_saved | longest_extra_way_m

-------+--------+----------+---------------------

```text
     0 |      0 |          |
```

Kilometres from the outlet to every customer, one by one

km  

785.9

##### lunch-true

Riders 100, orders 300, placed over 120 s, run time 209 s

Requests 28663, 137 per second

Orders at the end

DELIVERED: 300  

Times in milliseconds (p50, p99, max)

READY until a rider saw the offer: 591, 1019, 1025 (300 times)  
accept: 9, 32, 36 (600 times)  
change status: 8, 15, 36 (1200 times)  
create order: 8, 30, 114 (300 times)  
decline: 7, 17, 17 (41 times)  
list offers: 3, 9, 37 (20803 times)  
pay: 5, 13, 21 (300 times)  
ping: 2, 7, 30 (4182 times)  
read order: 2, 4, 7 (1237 times)  

Other counts

offers declined: 41  
offers ignored: 39  

Live stream events

eta: 425  
handover_otp: 50  
position: 425  
status: 367  
streams ended by the server: 50  

Problems: 0

simulator exit 0

Orders accepted by more than one rider (must be 0)

count

0  

Riders whose stored count differs from their open orders (must be 0)

count

0  

Riders over capacity (must be 0)

count

0  

Finished orders that still have a live offer or a waiting job (must be 0)

count

0  

Offers by status

```text
  status  | count
```

----------+-------

ACCEPTED |   300

DECLINED |    41

EXPIRED  |    39

Milliseconds from the deadline of an ignored offer until the next offer

count | p50 | p99 | max

-------+-----+-----+-----

```text
    39 |  11 |  20 |  21
```

Milliseconds from READY until the first offer

count | p50 | p99 | max

-------+-----+-----+-----

```text
   300 |  13 |  54 | 130
```

Shared trips, orders on them, and kilometres saved after pickup (straight lines)

trips | orders | km_saved | longest_extra_way_m

-------+--------+----------+---------------------

```text
    31 |     62 |     47.4 |                 866
```

Kilometres from the outlet to every customer, one by one

km  

753.5

##### lunch-false

Riders 100, orders 300, placed over 120 s, run time 197 s

Requests 27139, 138 per second

Orders at the end

DELIVERED: 300  

Times in milliseconds (p50, p99, max)

READY until a rider saw the offer: 545, 1014, 1022 (300 times)  
accept: 8, 156, 243 (600 times)  
change status: 7, 225, 656 (1200 times)  
create order: 8, 156, 427 (300 times)  
decline: 6, 12, 12 (32 times)  
list offers: 3, 9, 55 (19592 times)  
pay: 5, 20, 133 (300 times)  
ping: 2, 7, 46 (3934 times)  
read order: 2, 5, 14 (1181 times)  

Other counts

offers declined: 32  
offers ignored: 35  

Live stream events

eta: 397  
handover_otp: 50  
position: 397  
status: 347  
streams ended by the server: 50  

Problems: 0

simulator exit 0

Orders accepted by more than one rider (must be 0)

count

0  

Riders whose stored count differs from their open orders (must be 0)

count

0  

Riders over capacity (must be 0)

count

0  

Finished orders that still have a live offer or a waiting job (must be 0)

count

0  

Offers by status

```text
  status  | count
```

----------+-------

ACCEPTED |   300

DECLINED |    32

EXPIRED  |    35

Milliseconds from the deadline of an ignored offer until the next offer

count | p50 | p99 | max

-------+-----+-----+-----

```text
    35 |  12 | 181 | 184
```

Milliseconds from READY until the first offer

count | p50 | p99 | max

-------+-----+-----+-----

```text
   300 |  14 | 269 | 465
```

Shared trips, orders on them, and kilometres saved after pickup (straight lines)

trips | orders | km_saved | longest_extra_way_m

-------+--------+----------+---------------------

```text
     0 |      0 |          |
```

Kilometres from the outlet to every customer, one by one

km  

784.0

## ALL DONE
