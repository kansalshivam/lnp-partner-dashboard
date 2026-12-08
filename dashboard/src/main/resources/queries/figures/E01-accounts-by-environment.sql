-- title: Accounts by environment
-- kind: exact
SELECT environment, count(DISTINCT account_id) AS accounts FROM tm_backend
WHERE event != 'telemetry_heartbeat' AND account_id != 'unknown_account'
  AND account_id NOT IN (SELECT account_id FROM excluded_accounts)
GROUP BY environment ORDER BY environment
LIMIT 10000
