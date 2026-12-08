-- title: Onboarding funnel (accounts by furthest step)
-- kind: partial
-- Step 'provisioned' has no event. Services taken live outside the admin console skip steps 3-4.
SELECT multiIf(first_certificate_at IS NOT NULL, '6 first certificate',
               first_application_at IS NOT NULL, '5 first application',
               first_published_at IS NOT NULL, '4 service published',
               first_template_added_at IS NOT NULL, '3 first service added',
               first_admin_at IS NOT NULL, '2 onboarding confirmed',
               created_at IS NOT NULL, '1 created', '0 no create event') AS furthest_step,
       count() AS accounts
FROM tm_steps GROUP BY furthest_step ORDER BY furthest_step
LIMIT 10000
