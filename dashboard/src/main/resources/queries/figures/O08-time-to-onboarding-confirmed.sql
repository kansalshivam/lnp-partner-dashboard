-- title: Time to onboarding confirmed (business days)
-- kind: partial
-- Approximate: the first admin console event marks confirmation.
SELECT account_id, {business_days: created_at to first_admin_at} AS business_days
FROM tm_steps WHERE created_at IS NOT NULL AND first_admin_at IS NOT NULL ORDER BY account_id
LIMIT 10000
