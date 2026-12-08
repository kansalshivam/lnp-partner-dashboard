-- title: Configuration changes after go-live
-- kind: partial
SELECT account_id, service_id, count() - 1 AS changes_after_go_live FROM tm_s
WHERE app = 'admin' AND event = 'Service published' AND service_id IS NOT NULL
GROUP BY account_id, service_id HAVING changes_after_go_live > 0 ORDER BY account_id, service_id
LIMIT 10000
