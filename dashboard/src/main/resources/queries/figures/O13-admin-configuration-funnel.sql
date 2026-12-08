-- title: Admin configuration funnel (services per step)
-- kind: direct
-- Step 1 counts templates viewed per account (no service exists yet). Template, categories, form and workflow
-- count a service that reached them or any later step, since the console allows no skipping.
SELECT step, services FROM (
    SELECT 1 AS n, 'Template viewed' AS step,
           count(DISTINCT if(event = 'Template viewed', concat(account_id, '|', coalesce(template_type, '')), NULL)) AS services
    FROM tm_s WHERE app = 'admin'
    UNION ALL
    SELECT 2 AS n, 'Template added' AS step, countIf(furthest >= 1) AS services FROM {furthest_setup_step}
    UNION ALL
    SELECT 3 AS n, 'Categories configured' AS step, countIf(furthest >= 2) AS services FROM {furthest_setup_step}
    UNION ALL
    SELECT 4 AS n, 'Form configured' AS step, countIf(furthest >= 3) AS services FROM {furthest_setup_step}
    UNION ALL
    SELECT 5 AS n, 'Workflow configured' AS step, countIf(furthest >= 4) AS services FROM {furthest_setup_step}
    UNION ALL
    SELECT indexOf([{setup_steps}], event) + 1 AS n,
           event AS step, count(DISTINCT concat(account_id, '|', service_id)) AS services
    FROM tm_s
    WHERE app = 'admin' AND service_id IS NOT NULL
      AND event IN ('Checklist configured', 'Go live checklist started', 'Go live checklist completed', 'Service published')
    GROUP BY event
) WHERE n = 1 OR services > 0 ORDER BY n
LIMIT 10000
