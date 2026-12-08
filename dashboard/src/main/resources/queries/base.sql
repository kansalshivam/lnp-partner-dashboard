-- The steps every figure starts from. Each file in figures/ and lists/ is added after this one.
-- {name} is filled in by Figures.java: a setting, or the file parts/name.sql.
WITH
-- The instances from DASHBOARD_INSTANCES: instance_id, partner_id, environment, host.
{instance_list},

-- The accounts from DASHBOARD_EXCLUDED_ACCOUNTS.
excluded_accounts AS ({excluded_accounts}),

-- Two lists that eGov may keep by hand later. Empty today.
issue_marks AS (SELECT '' AS account_id, '' AS issue_type, '' AS application_key WHERE 1 = 0),
outreach AS (SELECT '' AS account_id, '' AS item, '' AS status WHERE 1 = 0),

-- Product events (from Kafka, through the cleaner and the forwarder). One row per event, even if it was sent twice.
tm_backend AS (
SELECT uuid, any(event) AS event, min(timestamp) AS ts,
       any(account_id) AS account_id, any(instance_id) AS instance_id, any(partner_id) AS partner_id,
       any(environment) AS environment, any(certificate_type_code) AS certificate_type_code, any(status) AS status,
       any(lifecycle_event) AS lifecycle_event, any(moved_by) AS moved_by, any(initial_status) AS initial_status,
       any(documents_complete) AS documents_complete, any(business_service_code) AS business_service_code,
       any(payment_mode) AS payment_mode, any(application_key) AS application_key,
       any(org_country_code) AS org_country_code, any(dead_lettered) AS dead_lettered
FROM {backend_events}
GROUP BY uuid
),

-- Screen events (from the LnP apps, straight to PostHog). The instance comes from the website's address.
tm_screen AS (
SELECT s.uuid AS uuid, s.event AS event, s.ts AS ts, s.person AS person, s.session AS session, s.host AS host,
       s.app AS app, s.account_id AS account_id, s.service_id AS service_id, s.template_type AS template_type,
       s.step AS step, s.document_type AS document_type, s.document_ref AS document_ref,
       r.instance_id AS instance_id, r.environment AS environment
FROM (
    SELECT uuid, any(event) AS event, min(timestamp) AS ts, any(person) AS person, any(session) AS session,
           any(host) AS host, any(app) AS app, any(account_id) AS account_id, any(service_id) AS service_id,
           any(template_type) AS template_type, any(step) AS step, any(document_type) AS document_type,
           any(document_ref) AS document_ref
    FROM {screen_events}
    GROUP BY uuid
) AS s
LEFT JOIN (SELECT host, toNullable(instance_id) AS instance_id, toNullable(environment) AS environment
           FROM instance_registry) AS r ON s.host = r.host
),

-- Product events that count: the chosen environment, customer accounts only. A payment counts only if it belongs to a licence application.
tm_b AS (
SELECT * FROM tm_backend
WHERE environment = '{use_environment}' AND event != 'telemetry_heartbeat' AND account_id != 'unknown_account'
  AND account_id NOT IN (SELECT account_id FROM excluded_accounts)
  AND (event NOT IN ('payment_completed', 'payment_cancelled')
       OR concat(account_id, '|', replaceOne(business_service_code, '_RENEWAL', ''), '|', application_key) IN (
          SELECT concat(account_id, '|', certificate_type_code, '|', application_key) FROM tm_backend
          WHERE event IN ('application_submitted', 'application_status_changed', 'certificate_issued')))
),

-- Screen events that count: set-up in the admin console from every environment, everything else from the chosen one.
tm_s AS (
SELECT * FROM tm_screen
WHERE (environment = '{use_environment}' OR (app = 'admin' AND environment IS NOT NULL)) AND account_id IS NOT NULL
  AND account_id NOT IN (SELECT account_id FROM excluded_accounts)
),

-- Accounts created and deleted, from every environment.
tm_account_events AS (
SELECT account_id, instance_id, environment, ts, event, org_country_code FROM tm_backend
WHERE event IN ('account_created', 'account_deleted') AND account_id != 'unknown_account'
  AND account_id NOT IN (SELECT account_id FROM excluded_accounts)
),

-- Every event that has an account, from both sources.
tm_activity AS (
SELECT account_id, instance_id, ts, event, 'product' AS source FROM tm_b
UNION ALL
SELECT account_id, instance_id, ts, event, app AS source FROM tm_s
),

-- One row per known account (not deleted).
tm_accounts AS (
SELECT account_id,
       if(countIf(environment = 'production') > 0, minIf(instance_id, environment = 'production'), min(instance_id)) AS instance_id,
       if(countIf(event = 'account_created') = 0, NULL, minIf(ts, event = 'account_created')) AS created_at,
       if(countIf(event = 'account_deleted') = 0, NULL, maxIf(ts, event = 'account_deleted')) AS deleted_at,
       any(if(event = 'account_created', org_country_code, NULL)) AS country
FROM (SELECT account_id, instance_id, environment, ts, event, org_country_code FROM tm_b WHERE event NOT IN ('account_created', 'account_deleted')
      UNION ALL SELECT account_id, instance_id, environment, ts, event, org_country_code FROM tm_account_events
      UNION ALL SELECT account_id, instance_id, environment, ts, event, NULL AS org_country_code FROM tm_s)
GROUP BY account_id
HAVING deleted_at IS NULL OR (created_at IS NOT NULL AND created_at > deleted_at)
),

-- When each account first reached each onboarding step.
tm_steps AS (
SELECT a.account_id AS account_id, a.instance_id AS instance_id, a.created_at AS created_at,
       f.first_admin_at AS first_admin_at, f.first_template_added_at AS first_template_added_at,
       f.first_published_at AS first_published_at, f.first_application_at AS first_application_at,
       f.first_certificate_at AS first_certificate_at, f.last_application_at AS last_application_at,
       f.last_setup_at AS last_setup_at
FROM tm_accounts AS a
LEFT JOIN (
    SELECT account_id,
           if(countIf(source = 'admin') = 0, NULL, minIf(ts, source = 'admin')) AS first_admin_at,
           if(countIf(source = 'admin' AND event IN ({setup_steps})) = 0, NULL, minIf(ts, source = 'admin' AND event IN ({setup_steps}))) AS first_template_added_at,
           if(countIf(event = 'Service published') = 0, NULL, minIf(ts, event = 'Service published')) AS first_published_at,
           if(countIf(source = 'admin' AND event IN ({setup_steps})) = 0, NULL, maxIf(ts, source = 'admin' AND event IN ({setup_steps}))) AS last_setup_at,
           if(countIf(event = 'application_submitted') = 0, NULL, minIf(ts, event = 'application_submitted')) AS first_application_at,
           if(countIf(event = 'certificate_issued') = 0, NULL, minIf(ts, event = 'certificate_issued')) AS first_certificate_at,
           if(countIf(event = 'application_submitted') = 0, NULL, maxIf(ts, event = 'application_submitted')) AS last_application_at
    FROM tm_activity GROUP BY account_id
) AS f ON a.account_id = f.account_id
)
