-- title: Go-live checklist completion, per account
-- kind: direct
SELECT account_id,
       count(DISTINCT if(event = 'Go live checklist started', service_id, NULL)) AS started,
       count(DISTINCT if(event = 'Go live checklist completed', service_id, NULL)) AS completed,
       if(started = 0, NULL, round(completed / started, 4)) AS completion
FROM tm_s WHERE app = 'admin' AND event IN ('Go live checklist started', 'Go live checklist completed')
GROUP BY account_id ORDER BY account_id
LIMIT 10000
