-- title: Time to first certificate (business days)
-- kind: exact
SELECT account_id, {business_days: created_at to first_certificate_at} AS business_days
FROM tm_steps WHERE created_at IS NOT NULL AND first_certificate_at IS NOT NULL ORDER BY account_id
LIMIT 10000
