-- title: Instances by lifecycle stage
-- kind: exact
SELECT instance_id,
       multiIf(last_event < now() - toIntervalDay({dormant_days}), 'dormant',
               live_accounts > 0, 'has a live account',
               accounts > 0, 'has accounts', 'first seen') AS stage,
       first_event, last_event, accounts, live_accounts
FROM (SELECT instance_id, min(ts) AS first_event, max(ts) AS last_event,
             count(DISTINCT if(event != 'telemetry_heartbeat' AND account_id != 'unknown_account'
                               AND account_id NOT IN (SELECT account_id FROM excluded_accounts), account_id, NULL)) AS accounts,
             count(DISTINCT if(event = 'application_submitted' AND ts >= now() - toIntervalDay({dormant_days})
                               AND account_id != 'unknown_account'
                               AND account_id NOT IN (SELECT account_id FROM excluded_accounts), account_id, NULL)) AS live_accounts
      FROM tm_backend GROUP BY instance_id)
ORDER BY instance_id
LIMIT 10000
