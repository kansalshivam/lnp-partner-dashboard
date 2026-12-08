-- Problems seen in the data, one row each.
SELECT account_id, issue_type, application_key, detected_at FROM (
    -- latest status of each application is 'payment set-up pending'
    SELECT account_id, 'payment_setup_pending' AS issue_type, application_key,
           argMax(if(event = 'application_submitted', initial_status, status), ts) AS latest, min(ts) AS detected_at
    FROM tm_b
    WHERE event IN ('application_submitted', 'application_status_changed', 'certificate_issued')
      AND application_key IS NOT NULL
    GROUP BY account_id, certificate_type_code, application_key  -- an application number is unique only within a service
    HAVING latest = 'payment_setup_pending'
    UNION ALL
    -- certificate issued while documents were still pending (never seen cleared)
    SELECT account_id, 'issued_without_documents' AS issue_type, application_key, NULL AS latest, ts AS detected_at
    FROM tm_b WHERE event = 'certificate_issued' AND documents_complete = 'false'
    UNION ALL
    -- payment with no later move of the same application
    SELECT p.account_id AS account_id, 'payment_without_following_move' AS issue_type, p.application_key AS application_key,
           NULL AS latest, p.ts AS detected_at
    FROM (SELECT account_id, replaceOne(business_service_code, '_RENEWAL', '') AS service, application_key, max(ts) AS ts FROM tm_b
          WHERE event = 'payment_completed' GROUP BY account_id, service, application_key) AS p
    LEFT JOIN (SELECT account_id, certificate_type_code AS service, application_key, toNullable(max(ts)) AS moved_at FROM tm_b
               WHERE event IN ('application_status_changed', 'certificate_issued')
               GROUP BY account_id, service, application_key) AS m
      ON p.account_id = m.account_id AND p.service = m.service AND p.application_key = m.application_key
    WHERE m.moved_at IS NULL OR m.moved_at < p.ts
)
