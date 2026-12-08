-- title: Published services per account
-- kind: direct
SELECT account_id, count(DISTINCT service_id) AS published_services FROM tm_s
WHERE app = 'admin' AND event = 'Service published' AND service_id IS NOT NULL
GROUP BY account_id ORDER BY account_id
LIMIT 10000
