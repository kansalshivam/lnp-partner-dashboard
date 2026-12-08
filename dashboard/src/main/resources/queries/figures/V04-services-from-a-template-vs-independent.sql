-- title: Services from a template vs independent
-- kind: partial
-- Whether 'Template added' separates independent services is to be checked in PostHog data.
SELECT countIf(from_template) AS template_services, countIf(NOT from_template) AS independent_services,
       round(template_services / count(), 4) AS template_share
FROM (SELECT account_id, service_id,
             max(template_type IS NOT NULL AND template_type != service_id) AS from_template
      FROM tm_s WHERE app = 'admin' AND event = 'Template added' AND service_id IS NOT NULL
      GROUP BY account_id, service_id)
LIMIT 10000
