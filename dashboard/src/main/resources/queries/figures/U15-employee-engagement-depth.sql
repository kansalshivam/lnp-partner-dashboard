-- title: Employee engagement depth (events per active employee per week)
-- kind: direct
SELECT account_id, toStartOfWeek(ts, 1) AS week, round(count() / count(DISTINCT person), 4) AS events_per_employee
FROM tm_s WHERE app = 'employee' GROUP BY account_id, week ORDER BY account_id, week
LIMIT 10000
