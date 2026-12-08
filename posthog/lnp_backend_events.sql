-- Product events: the ones the forwarder sends. To let figures use a new event, add its name to the list at the end.
-- To let them use a new field, add it to the SELECT, to the "columns" line below and to tm_backend in queries/base.sql.
-- columns: uuid, event, timestamp, created_at, account_id, instance_id, partner_id, environment, certificate_type_code, status, lifecycle_event, moved_by, initial_status, documents_complete, business_service_code, payment_mode, application_key, org_country_code, dead_lettered, host
SELECT toString(uuid) AS uuid, event, timestamp, created_at,
       properties.account_id AS account_id,
       properties.instance_id AS instance_id,
       properties.partner_id AS partner_id,
       properties.environment AS environment,
       properties.certificate_type_code AS certificate_type_code,
       properties.status AS status,
       properties.lifecycle_event AS lifecycle_event,
       properties.moved_by AS moved_by,
       properties.initial_status AS initial_status,
       toString(properties.is_documents_complete) AS documents_complete,
       properties.business_service_code AS business_service_code,
       properties.payment_mode AS payment_mode,
       properties.application_key AS application_key,
       properties.org_country_code AS org_country_code,
       toInt(properties.events_dead_lettered) AS dead_lettered,
       properties.$host AS host
FROM events
WHERE event IN ('application_submitted', 'application_status_changed', 'certificate_issued', 'payment_completed',
                'payment_cancelled', 'account_created', 'account_deleted', 'telemetry_heartbeat')
-- {only_newer}
