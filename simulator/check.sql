-- Independent check of the database after a simulator run. Read only.
\pset footer off

\echo Orders accepted by more than one rider (must be 0)
SELECT count(*) FROM (SELECT order_id FROM offers WHERE status = 'ACCEPTED' GROUP BY order_id HAVING count(*) > 1) twice;

\echo Riders whose stored count differs from their open orders (must be 0)
SELECT count(*) FROM riders r
WHERE r.active_count <> (SELECT count(*) FROM orders o WHERE o.rider_id = r.id AND o.status IN ('READY', 'PICKED_UP'));

\echo Riders over capacity (must be 0)
SELECT count(*) FROM riders WHERE active_count > capacity;

\echo Finished orders that still have a live offer or a waiting job (must be 0)
SELECT count(*) FROM orders o WHERE o.status IN ('DELIVERED', 'CANCELLED')
AND (EXISTS (SELECT 1 FROM offers f WHERE f.order_id = o.id AND f.status = 'OFFERED')
     OR EXISTS (SELECT 1 FROM dispatch_jobs j WHERE j.order_id = o.id AND j.status = 'PENDING'));

\echo Offers by status
SELECT status, count(*) FROM offers GROUP BY status ORDER BY status;

\echo Milliseconds from the deadline of an ignored offer until the next offer
SELECT count(*), round(percentile_cont(0.5) WITHIN GROUP (ORDER BY late)) AS p50,
       round(percentile_cont(0.99) WITHIN GROUP (ORDER BY late)) AS p99, round(max(late)) AS max
FROM (SELECT status, extract(epoch FROM lead(created_at) OVER (PARTITION BY order_id ORDER BY created_at) - expires_at)
             * 1000 AS late FROM offers) pairs
WHERE status = 'EXPIRED' AND late IS NOT NULL;

\echo Milliseconds from READY until the first offer
SELECT count(*), round(percentile_cont(0.5) WITHIN GROUP (ORDER BY wait)) AS p50,
       round(percentile_cont(0.99) WITHIN GROUP (ORDER BY wait)) AS p99, round(max(wait)) AS max
FROM (SELECT extract(epoch FROM min(f.created_at) - o.ready_at) * 1000 AS wait
      FROM orders o JOIN offers f ON f.order_id = o.id GROUP BY o.id) firsts;

\echo Shared trips, orders on them, and kilometres saved after pickup (straight lines)
SELECT count(*) AS trips, 2 * count(*) AS orders,
       round((sum(ST_Distance(u.location, b.dropoff_point) - ST_Distance(a.dropoff_point, b.dropoff_point)) / 1000)::numeric, 1) AS km_saved,
       round(max(ST_Distance(u.location, a.dropoff_point) + ST_Distance(a.dropoff_point, b.dropoff_point)
                 - ST_Distance(u.location, b.dropoff_point))) AS longest_extra_way_m
FROM orders a JOIN orders b ON b.trip_id = a.trip_id AND a.trip_stop = 1 AND b.trip_stop = 2
JOIN outlets u ON u.id = a.outlet_id
WHERE a.status = 'DELIVERED' AND b.status = 'DELIVERED';

\echo Kilometres from the outlet to every customer, one by one
SELECT round((sum(ST_Distance(u.location, o.dropoff_point)) / 1000)::numeric, 1) AS km
FROM orders o JOIN outlets u ON u.id = o.outlet_id WHERE o.status = 'DELIVERED';
