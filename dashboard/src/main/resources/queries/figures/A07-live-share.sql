-- title: Live share
-- kind: partial
-- Divides by known accounts, not by active accounts.
SELECT (SELECT count(DISTINCT account_id) FROM tm_b
        WHERE event = 'application_submitted' AND ts >= now() - toIntervalDay({dormant_days})) AS live,
       (SELECT count() FROM tm_accounts) AS accounts,
       round(live / accounts, 4) AS live_share
LIMIT 10000
