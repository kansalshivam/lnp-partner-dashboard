-- title: Outreach status
-- kind: entered
SELECT status, count() AS items FROM outreach GROUP BY status ORDER BY status
LIMIT 10000
