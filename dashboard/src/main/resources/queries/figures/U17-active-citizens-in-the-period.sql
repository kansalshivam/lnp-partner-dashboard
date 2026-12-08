-- title: Active citizens in the period
-- kind: direct
SELECT account_id, count(DISTINCT person) AS active_citizens FROM tm_s
WHERE app = 'citizen' AND ts >= {period_start} AND ts < now()
GROUP BY account_id ORDER BY account_id
LIMIT 10000
