-- title: Live accounts
-- kind: exact
SELECT count(DISTINCT account_id) AS live_accounts FROM tm_b
WHERE event = 'application_submitted' AND ts >= now() - toIntervalDay({dormant_days})
LIMIT 10000
