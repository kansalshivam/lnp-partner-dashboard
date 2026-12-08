-- title: Accounts without telemetry in the period
-- kind: partial
-- Known accounts (not active accounts).
SELECT account_id FROM tm_accounts
WHERE account_id NOT IN (SELECT account_id FROM tm_activity
                         WHERE ts >= {period_start} AND ts < now() AND event != 'account_created')
ORDER BY account_id
LIMIT 10000
