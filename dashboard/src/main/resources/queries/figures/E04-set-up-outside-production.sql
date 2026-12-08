-- title: Set up outside production, not live in production
-- kind: partial
-- Published a service in a sandbox or UAT, and no application in production yet. Matched by account code.
SELECT coalesce(ap.partner_id, p.partner_id) AS partner, x.account_id AS account_id, x.environment AS environment,
       x.first_published_at AS first_published_at
FROM (SELECT account_id, instance_id, environment, min(ts) AS first_published_at FROM tm_screen
      WHERE event = 'Service published' AND environment != 'production' AND account_id IS NOT NULL
        AND account_id NOT IN (SELECT account_id FROM excluded_accounts)
      GROUP BY account_id, instance_id, environment) AS x
INNER JOIN (SELECT DISTINCT instance_id, partner_id FROM instance_registry) AS p ON x.instance_id = p.instance_id
LEFT JOIN ({account_partner}) AS ap ON x.account_id = ap.account_id
WHERE x.account_id NOT IN (SELECT account_id FROM tm_b WHERE event = 'application_submitted')
ORDER BY partner, account_id, environment
LIMIT 10000
