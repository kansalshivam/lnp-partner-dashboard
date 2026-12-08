-- title: Accounts with an open issue
-- kind: partial
SELECT count(DISTINCT account_id) AS accounts_with_open_issue FROM ({open_issues})
LIMIT 10000
