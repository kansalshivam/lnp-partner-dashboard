-- title: Accounts without history
-- kind: exact
SELECT account_id FROM tm_accounts WHERE created_at IS NULL ORDER BY account_id
LIMIT 10000
