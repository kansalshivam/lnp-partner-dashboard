-- title: Issues needing eGov
-- kind: entered
SELECT o.issue_type AS issue_type, count() AS open_issues
FROM ({open_issues}) AS o
INNER JOIN issue_marks AS m ON o.account_id = m.account_id AND o.issue_type = m.issue_type
                           AND o.application_key = m.application_key
GROUP BY issue_type ORDER BY issue_type
LIMIT 10000
