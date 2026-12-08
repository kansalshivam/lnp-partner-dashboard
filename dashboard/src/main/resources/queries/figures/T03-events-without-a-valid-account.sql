-- title: Events without a valid account
-- kind: direct
-- Validator events carry no account by design and are left out.
SELECT source, countIf(bad) AS without_account, count() AS events, round(without_account / events, 4) AS share FROM (
    SELECT 'product' AS source, account_id IS NULL OR account_id = 'unknown_account' AS bad FROM tm_backend
    WHERE event != 'telemetry_heartbeat'
    UNION ALL
    SELECT concat('screen: ', app) AS source, account_id IS NULL AS bad FROM tm_screen WHERE app != 'validator'
) GROUP BY source ORDER BY source
LIMIT 10000
