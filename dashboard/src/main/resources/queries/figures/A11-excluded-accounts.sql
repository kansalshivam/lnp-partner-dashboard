-- title: Excluded accounts
-- kind: entered
SELECT e.account_id AS account_id, e.reason AS reason, sum(if(b.account_id = e.account_id, 1, 0)) AS events_seen
FROM excluded_accounts AS e LEFT JOIN tm_backend AS b ON b.account_id = e.account_id
GROUP BY account_id, reason ORDER BY account_id
LIMIT 10000
