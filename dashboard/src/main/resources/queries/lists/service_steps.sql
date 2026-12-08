-- title: Admin set-up steps reached, per service
SELECT account_id, service_id, event AS step, min(ts) AS first_at
FROM tm_s WHERE app = 'admin' AND service_id IS NOT NULL AND {account_filter}
GROUP BY account_id, service_id, event
ORDER BY account_id, service_id, first_at
LIMIT 10000
