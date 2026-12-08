-- title: Total accounts, by environment and country
-- kind: partial
-- Product events only; an account is counted once per environment. There is
-- no event that tells active from disabled.
SELECT environment, country, count() AS accounts
FROM (
    SELECT account_id, environment,
           any(if(event = 'account_created', org_country_code, NULL)) AS country,
           countIf(event = 'account_deleted') AS deletes,
           maxIf(ts, event = 'account_deleted') AS last_delete, maxIf(ts, event = 'account_created') AS last_create
    FROM tm_backend
    WHERE event != 'telemetry_heartbeat' AND account_id != 'unknown_account'
      AND account_id NOT IN (SELECT account_id FROM excluded_accounts)
    GROUP BY account_id, environment
)
WHERE deletes = 0 OR last_create > last_delete
GROUP BY environment, country
ORDER BY environment, country
LIMIT 10000
