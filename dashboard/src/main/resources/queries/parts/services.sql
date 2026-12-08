-- Every service of every account; active = published, or has an application.
SELECT account_id, service_id, max(active) AS active FROM (
    SELECT account_id, service_id, if(event = 'Service published', 1, 0) AS active FROM tm_s
    WHERE app = 'admin' AND event IN ('Template added', 'Service published') AND service_id IS NOT NULL
    UNION ALL
    SELECT account_id, certificate_type_code AS service_id, 1 AS active FROM tm_b WHERE event = 'application_submitted'
) GROUP BY account_id, service_id
