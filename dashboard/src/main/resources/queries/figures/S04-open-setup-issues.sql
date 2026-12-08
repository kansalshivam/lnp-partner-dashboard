-- title: Open setup issues, by type
-- kind: partial
-- Dead letters are reported by the heartbeat (events_dead_lettered), not per account. Open = no later move yet;
-- no age threshold is applied.
SELECT issue_type, count() AS open_issues, count(DISTINCT account_id) AS accounts
FROM ({open_issues}) GROUP BY issue_type ORDER BY issue_type
LIMIT 10000
