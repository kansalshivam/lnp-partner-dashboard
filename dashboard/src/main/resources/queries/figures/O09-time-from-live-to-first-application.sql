-- title: Time from live to first application (business days)
-- kind: partial
SELECT account_id, {business_days: first_published_at to first_application_at} AS business_days
FROM tm_steps
WHERE first_published_at IS NOT NULL AND first_application_at IS NOT NULL AND first_application_at >= first_published_at
ORDER BY account_id
LIMIT 10000
