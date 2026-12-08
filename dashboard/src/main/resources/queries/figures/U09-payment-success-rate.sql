-- title: Payment success rate (citizens)
-- kind: direct
SELECT account_id, countIf(event = 'Payment attempted') AS attempted, countIf(event = 'Payment completed') AS completed,
       if(attempted = 0, NULL, round(completed / attempted, 4)) AS success_rate
FROM tm_s WHERE app = 'citizen' AND event IN ('Payment attempted', 'Payment completed')
GROUP BY account_id ORDER BY account_id
LIMIT 10000
