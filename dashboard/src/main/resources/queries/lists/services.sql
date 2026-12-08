-- title: Services of each account
SELECT k.account_id AS account_id, k.service_id AS service_id, sv.template_type AS template_type,
       sv.added_at AS added_at, sv.published_at AS published_at,
       b.applications AS applications, b.certificates AS certificates, b.last_application_at AS last_application_at
FROM (SELECT DISTINCT account_id, service_id FROM (
          SELECT account_id, service_id FROM tm_s WHERE app = 'admin' AND service_id IS NOT NULL
          UNION ALL
          SELECT account_id, certificate_type_code AS service_id FROM tm_b WHERE certificate_type_code IS NOT NULL)) AS k
LEFT JOIN (SELECT account_id, service_id, any(template_type) AS template_type,
                  if(countIf(event IN ({setup_steps})) = 0, NULL, minIf(ts, event IN ({setup_steps}))) AS added_at,
                  if(countIf(event = 'Service published') = 0, NULL, minIf(ts, event = 'Service published')) AS published_at
           FROM tm_s WHERE app = 'admin' AND service_id IS NOT NULL GROUP BY account_id, service_id) AS sv
       ON sv.account_id = k.account_id AND sv.service_id = k.service_id
LEFT JOIN (SELECT account_id, certificate_type_code AS service_id,
                  countIf(event = 'application_submitted') AS applications,
                  countIf(event = 'certificate_issued') AS certificates,
                  if(countIf(event = 'application_submitted') = 0, NULL, maxIf(ts, event = 'application_submitted')) AS last_application_at
           FROM tm_b WHERE certificate_type_code IS NOT NULL GROUP BY account_id, service_id) AS b
       ON b.account_id = k.account_id AND b.service_id = k.service_id
WHERE {account_filter}
ORDER BY k.account_id, k.service_id
LIMIT 10000
