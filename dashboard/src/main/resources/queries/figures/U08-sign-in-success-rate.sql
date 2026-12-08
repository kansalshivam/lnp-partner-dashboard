-- title: Sign-in success rate (employees)
-- kind: partial
-- The citizen app sends no sign-in result.
SELECT account_id, countIf(event = 'Employee login successful') AS successful,
       countIf(event = 'Employee login failed') AS failed,
       round(successful / (successful + failed), 4) AS success_rate
FROM tm_s WHERE app = 'employee' AND event IN ('Employee login successful', 'Employee login failed')
GROUP BY account_id ORDER BY account_id
LIMIT 10000
