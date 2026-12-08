-- title: Dormant live accounts
-- kind: exact
SELECT account_id, last_application_at FROM tm_steps
WHERE last_application_at IS NOT NULL AND last_application_at < now() - toIntervalDay({dormant_days})
ORDER BY account_id
LIMIT 10000
