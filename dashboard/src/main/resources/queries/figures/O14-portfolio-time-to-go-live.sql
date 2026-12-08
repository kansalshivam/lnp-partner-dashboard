-- title: Portfolio time to go live (median, p90, cases)
-- kind: partial
SELECT if(grouping(instance_id) = 1, 'all instances', instance_id) AS scope,
       quantile(0.5)(d) AS median_days, quantile(0.9)(d) AS p90_days, count() AS cases
FROM (SELECT instance_id, {business_days: created_at to coalesce(first_published_at, first_application_at)} AS d FROM tm_steps
      WHERE created_at IS NOT NULL AND (first_published_at IS NOT NULL OR first_application_at IS NOT NULL))
GROUP BY ROLLUP(instance_id) ORDER BY scope
LIMIT 10000
