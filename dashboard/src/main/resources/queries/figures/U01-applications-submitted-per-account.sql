-- title: Applications submitted per account, service, day
-- kind: direct
SELECT account_id, certificate_type_code, toDate(ts) AS day, count() AS applications FROM tm_b
WHERE event = 'application_submitted' GROUP BY account_id, certificate_type_code, day
ORDER BY account_id, certificate_type_code, day
LIMIT 10000
