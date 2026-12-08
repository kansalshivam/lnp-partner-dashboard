-- title: Accounts with their furthest step
SELECT s.account_id AS account_id, s.instance_id AS instance_id, a.country AS country,
       multiIf(s.first_certificate_at IS NOT NULL, '6 first certificate',
               s.first_application_at IS NOT NULL, '5 first application',
               s.first_published_at IS NOT NULL, '4 service published',
               s.first_template_added_at IS NOT NULL, '3 first service added',
               s.first_admin_at IS NOT NULL, '2 onboarding confirmed',
               s.created_at IS NOT NULL, '1 created', '0 no create event') AS furthest_step,
       s.created_at AS created_at, s.first_admin_at AS first_admin_at,
       s.first_template_added_at AS first_template_added_at, s.last_step_at AS last_step_at,
       if(s.first_application_at IS NULL, dateDiff('day', s.last_step_at, now()), NULL) AS days_at_step,
       s.first_published_at AS first_published_at, s.first_application_at AS first_application_at,
       s.first_certificate_at AS first_certificate_at, s.last_application_at AS last_application_at,
       if(s.last_application_at IS NULL, NULL, dateDiff('day', s.last_application_at, now()))
           AS days_since_last_application,
       c.applications AS applications, c.certificates AS certificates,
       s.first_application_at IS NULL AND s.last_step_at > toDateTime('1970-01-01 00:00:00')
           AND s.last_step_at < now() - toIntervalDay({stall_days}) AS stalled,
       s.last_application_at IS NOT NULL
           AND s.last_application_at < now() - toIntervalDay({dormant_days}) AS dormant
FROM (SELECT *, {last_step} AS last_step_at FROM tm_steps) AS s
LEFT JOIN (SELECT account_id, country FROM tm_accounts) AS a ON a.account_id = s.account_id
LEFT JOIN (SELECT account_id, countIf(event = 'application_submitted') AS applications,
                  countIf(event = 'certificate_issued') AS certificates
           FROM tm_b GROUP BY account_id) AS c ON c.account_id = s.account_id
WHERE {account_filter}
ORDER BY s.account_id
LIMIT 10000
