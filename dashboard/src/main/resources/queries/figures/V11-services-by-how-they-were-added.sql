-- title: Services by how they were added: template, own in the console, outside the console
-- kind: partial
-- Outside the console counts only services that received an application; one made through the API and never used
-- is not seen.
SELECT how, count() AS services, count(DISTINCT account_id) AS accounts FROM (
    SELECT account_id, service_id,
           multiIf(max(console) = 0, 'outside the console', max(from_template) = 1, 'from a template', 'own, in the console') AS how
    FROM (SELECT account_id, service_id, 1 AS console,
                 if(template_type IS NOT NULL AND template_type != service_id, 1, 0) AS from_template
          FROM tm_s WHERE app = 'admin' AND event = 'Template added' AND service_id IS NOT NULL
          UNION ALL
          SELECT account_id, certificate_type_code AS service_id, 0 AS console, 0 AS from_template
          FROM tm_b WHERE event = 'application_submitted' AND certificate_type_code IS NOT NULL)
    GROUP BY account_id, service_id)
GROUP BY how ORDER BY how
LIMIT 10000
