-- title: Certificates issued per account and service
-- kind: exact
SELECT account_id, certificate_type_code, count() AS certificates FROM tm_b WHERE event = 'certificate_issued'
GROUP BY account_id, certificate_type_code ORDER BY account_id, certificate_type_code
LIMIT 10000
