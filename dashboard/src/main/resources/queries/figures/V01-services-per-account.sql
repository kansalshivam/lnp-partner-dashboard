-- title: Services per account (active / inactive)
-- kind: partial
-- Lower bound.
SELECT account_id, count() AS services, sum(active) AS active_services, count() - sum(active) AS inactive_services
FROM ({services}) GROUP BY account_id ORDER BY account_id
LIMIT 10000
