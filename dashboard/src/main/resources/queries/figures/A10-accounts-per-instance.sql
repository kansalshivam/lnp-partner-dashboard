-- title: Accounts per instance
-- kind: exact
SELECT instance_id, count() AS accounts FROM tm_accounts GROUP BY instance_id ORDER BY instance_id
LIMIT 10000
