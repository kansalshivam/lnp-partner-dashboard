-- title: Catalogue adoption (accounts per template)
-- kind: partial
SELECT template_type, count(DISTINCT account_id) AS accounts FROM tm_s
WHERE app = 'admin' AND event = 'Template added' AND template_type IS NOT NULL
GROUP BY template_type ORDER BY template_type
LIMIT 10000
