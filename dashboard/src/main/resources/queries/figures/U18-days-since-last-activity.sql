-- title: Days since last activity
-- kind: direct
-- Known accounts only (deleted accounts left out).
SELECT account_id, dateDiff('day', max(ts), now()) AS days_since_last_activity FROM tm_activity
WHERE account_id IN (SELECT account_id FROM tm_accounts)
GROUP BY account_id ORDER BY account_id
LIMIT 10000
