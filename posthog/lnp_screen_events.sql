-- Screen events: the ones the LnP apps send from the browser. Only pages under /license/ are kept.
-- An address looks like /license/<app>/<account>/...: part 3 is the app, part 4 the account. Page names that can stand
-- where the account does (login, inbox, ...) are listed below so that they are not taken for an account.
-- columns: uuid, event, timestamp, created_at, person, session, host, app, account_id, service_id, template_type, step, document_type, document_ref, instance_id
SELECT uuid, event, timestamp, created_at, person, session, host, seg3 AS app,
       if(match(ifNull(acct, ''), '^[a-zA-Z_][a-zA-Z0-9_]{0,62}$')
          AND acct NOT IN ('login', 'inbox', 'home', 'services', 'applications', 'search', 'dashboard', 'documents',
                           'profile', 'apply', 'reports', 'my-applications', 'accounts', 'user', 'onboarding', 'setup',
                           'config', 'audit-log', 'notifications', 'approvals', 'inspections', 'change-password'),
          acct, NULL) AS account_id,
       service_id, template_type, step, document_type, document_ref, instance_id
FROM (
    SELECT toString(uuid) AS uuid, event, timestamp, created_at,
           distinct_id AS person,
           properties.$session_id AS session,
           properties.$host AS host,
           splitByChar('/', coalesce(properties.$pathname, ''))[3] AS seg3,
           if(splitByChar('/', coalesce(properties.$pathname, ''))[3] = 'citizen'
              OR (splitByChar('/', coalesce(properties.$pathname, ''))[4]
                  NOT IN ('login', 'inbox', 'home', 'services', 'applications', 'search', 'dashboard', 'documents',
                          'profile', 'apply', 'reports', 'my-applications', 'accounts', 'user', 'onboarding', 'setup',
                          'config', 'audit-log', 'notifications', 'approvals', 'inspections', 'change-password')
                  AND splitByChar('/', coalesce(properties.$pathname, ''))[4] != ''),
              splitByChar('/', coalesce(properties.$pathname, ''))[4],
              toString(properties.account_id)) AS acct,
           coalesce(properties.service_id, properties.certificateTypeCode, properties.service_code) AS service_id,
           properties.template_type AS template_type,
           toString(properties.step) AS step,
           properties.document_type AS document_type,
           properties.application_id AS document_ref,
           properties.instance_id AS instance_id
    FROM events
    WHERE event NOT IN ('application_submitted', 'application_status_changed', 'certificate_issued', 'payment_completed',
                        'payment_cancelled', 'account_created', 'account_deleted', 'telemetry_heartbeat')
      AND properties.$pathname LIKE '/license/%'
      -- {only_newer}
)
