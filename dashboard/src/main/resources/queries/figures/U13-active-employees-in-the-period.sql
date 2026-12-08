-- title: Active employees in the period
-- kind: direct
SELECT account_id, count(DISTINCT person) AS active_employees FROM tm_s
WHERE app = 'employee' AND ts >= {period_start} AND ts < now()
GROUP BY account_id ORDER BY account_id
LIMIT 10000
