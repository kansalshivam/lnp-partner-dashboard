-- title: Time from sandbox or UAT to production (days)
-- kind: partial
-- Only if an account keeps the same account code in both.
SELECT account_id, dateDiff('day', first_before, first_production) AS days
FROM (SELECT account_id, minIf(ts, environment != 'production') AS first_before,
             minIf(ts, environment = 'production') AS first_production
      FROM (SELECT account_id, environment, ts FROM tm_backend WHERE event != 'telemetry_heartbeat'
            UNION ALL SELECT account_id, environment, ts FROM tm_s)
      WHERE account_id != 'unknown_account' AND account_id NOT IN (SELECT account_id FROM excluded_accounts)
      GROUP BY account_id
      HAVING countIf(environment != 'production') > 0 AND countIf(environment = 'production') > 0)
ORDER BY account_id
LIMIT 10000
