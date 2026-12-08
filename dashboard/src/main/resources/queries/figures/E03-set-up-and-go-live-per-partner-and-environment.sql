-- title: Set-up and go-live per partner and environment
-- kind: partial
-- An account counts once per environment it is seen in, under the partner of its production instance. Accounts
-- are matched across environments by account code.
SELECT coalesce(ap.partner_id, p.partner_id) AS partner, x.environment AS environment, count() AS accounts,
       countIf(x.published > 0) AS accounts_published, countIf(x.applied > 0) AS accounts_with_applications
FROM (SELECT account_id, instance_id, environment,
             countIf(event = 'Service published') AS published, countIf(event = 'application_submitted') AS applied
      FROM (SELECT account_id, instance_id, environment, event FROM tm_screen
            WHERE account_id IS NOT NULL AND instance_id IS NOT NULL
            UNION ALL
            SELECT account_id, instance_id, environment, event FROM tm_backend
            WHERE event != 'telemetry_heartbeat' AND account_id != 'unknown_account')
      WHERE account_id NOT IN (SELECT account_id FROM excluded_accounts)
        AND account_id IN (SELECT account_id FROM tm_accounts)  -- deleted accounts left out, as everywhere
      GROUP BY account_id, instance_id, environment) AS x
INNER JOIN (SELECT DISTINCT instance_id, partner_id FROM instance_registry) AS p ON x.instance_id = p.instance_id
LEFT JOIN ({account_partner}) AS ap ON x.account_id = ap.account_id
GROUP BY partner, environment ORDER BY partner, environment
LIMIT 10000
