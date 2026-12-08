-- title: Time to go live with a template, per service (business days)
-- kind: direct
SELECT account_id, service_id, {business_days: added_at to published_at} AS business_days
FROM (SELECT account_id, service_id, if(countIf(event = 'Template added') = 0, NULL, minIf(ts, event = 'Template added')) AS added_at,
             if(countIf(event = 'Service published') = 0, NULL, minIf(ts, event = 'Service published')) AS published_at
      FROM tm_s WHERE app = 'admin' AND service_id IS NOT NULL GROUP BY account_id, service_id)
WHERE added_at IS NOT NULL AND published_at IS NOT NULL
ORDER BY account_id, service_id
LIMIT 10000
