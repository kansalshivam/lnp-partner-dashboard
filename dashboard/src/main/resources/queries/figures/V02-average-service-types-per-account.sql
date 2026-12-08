-- title: Average service types per account
-- kind: partial
-- Over accounts with at least one service.
SELECT round(avg(services), 4) AS mean_services, quantile(0.5)(services) AS median_services, count() AS accounts
FROM (SELECT account_id, count() AS services FROM ({services}) GROUP BY account_id)
LIMIT 10000
