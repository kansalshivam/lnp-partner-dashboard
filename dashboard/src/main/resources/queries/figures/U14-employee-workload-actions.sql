-- title: Employee workload actions
-- kind: direct
SELECT account_id, event AS action, count() AS actions FROM tm_s
WHERE app = 'employee' AND event IN ('Workflow action completed', 'Application viewed', 'Search done')
GROUP BY account_id, event ORDER BY account_id, action
LIMIT 10000
