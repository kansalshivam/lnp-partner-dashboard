-- title: What changed after going live, per service
-- kind: partial
-- Set-up steps saved again after the service first went live. The console says which step, not what was changed
-- inside it.
SELECT e.account_id AS account_id, e.service_id AS service_id, e.event AS change, count() AS times
FROM tm_s AS e
INNER JOIN (SELECT account_id, service_id, min(ts) AS first_published_at FROM tm_s
            WHERE app = 'admin' AND event = 'Service published' AND service_id IS NOT NULL
            GROUP BY account_id, service_id) AS p ON e.account_id = p.account_id AND e.service_id = p.service_id
WHERE e.app = 'admin' AND e.ts > p.first_published_at 
  AND e.event IN ({change_events})
GROUP BY account_id, service_id, change ORDER BY account_id, service_id, change
LIMIT 10000
