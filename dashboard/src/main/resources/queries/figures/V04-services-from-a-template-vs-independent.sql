-- title: Services from a template vs independent
-- kind: partial
-- An independent service has its own code as its template, or no template.
SELECT countIf(from_template) AS template_services, countIf(NOT from_template) AS independent_services,
       round(template_services / count(), 4) AS template_share
FROM (SELECT account_id, service_id,
             max(template_type IS NOT NULL AND template_type != service_id) AS from_template
      FROM tm_s WHERE app = 'admin' AND event = 'Template added' AND service_id IS NOT NULL
      GROUP BY account_id, service_id)
LIMIT 10000
