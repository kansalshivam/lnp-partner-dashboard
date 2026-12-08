-- title: Stalled accounts
-- kind: partial
SELECT account_id, last_step_at FROM ({stalled})
WHERE (last_step_at > toDateTime('1970-01-01 00:00:00') AND last_step_at < now() - toIntervalDay({stall_days})) ORDER BY account_id
LIMIT 10000
