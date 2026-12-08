-- title: Citizen self-service rate
-- kind: direct
SELECT account_id, countIf(app = 'citizen') AS citizen, countIf(app = 'employee') AS counter_assisted,
       round(citizen / count(), 4) AS self_service_rate
FROM tm_s WHERE event = 'Form submitted' AND app IN ('citizen', 'employee')
GROUP BY account_id ORDER BY account_id
LIMIT 10000
