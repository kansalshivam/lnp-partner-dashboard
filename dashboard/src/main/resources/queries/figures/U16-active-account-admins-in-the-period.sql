-- title: Active account admins in the period
-- kind: direct
SELECT account_id, count(DISTINCT person) AS active_admins FROM tm_s
WHERE app = 'admin' AND ts >= {period_start} AND ts < now()
GROUP BY account_id ORDER BY account_id
LIMIT 10000
