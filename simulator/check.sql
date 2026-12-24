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
