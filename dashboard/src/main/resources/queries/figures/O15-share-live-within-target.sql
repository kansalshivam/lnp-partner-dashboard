-- title: Share live within target
-- kind: partial
-- Target in business days from the product success metrics.
SELECT countIf(d <= {target_business_days}) AS within_target, count() AS gone_live,
       if(gone_live = 0, NULL, round(within_target / gone_live, 4)) AS share
FROM (SELECT {business_days: created_at to coalesce(first_published_at, first_application_at)} AS d FROM tm_steps
      WHERE created_at IS NOT NULL
        AND coalesce(first_published_at, first_application_at) >= {period_start}
        AND coalesce(first_published_at, first_application_at) < now())
LIMIT 10000
