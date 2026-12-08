-- title: Time to go live (business days)
-- kind: partial
SELECT account_id, {business_days: created_at to coalesce(first_published_at, first_application_at)} AS business_days,
       if(first_published_at IS NOT NULL, 'published', 'upper bound: first application') AS basis
FROM tm_steps
WHERE created_at IS NOT NULL AND (first_published_at IS NOT NULL OR first_application_at IS NOT NULL)
ORDER BY account_id
LIMIT 10000
