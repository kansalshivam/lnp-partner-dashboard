-- title: Template reuse
-- kind: partial
SELECT account_id, template_type, count(DISTINCT service_id) AS services FROM tm_s
WHERE app = 'admin' AND event = 'Template added' AND template_type IS NOT NULL AND service_id IS NOT NULL
GROUP BY account_id, template_type HAVING services >= 2 ORDER BY account_id, template_type
LIMIT 10000
