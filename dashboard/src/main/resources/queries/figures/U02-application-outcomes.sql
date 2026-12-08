-- title: Application outcomes
-- kind: direct
SELECT outcome, count() AS applications FROM (
    SELECT if(event = 'certificate_issued', 'approved', status) AS outcome FROM tm_b
    WHERE event = 'certificate_issued'
       OR (event = 'application_status_changed' AND status IN ('approved', 'rejected', 'suspended', 'revoked'))
    UNION ALL
    SELECT 'reinstated' AS outcome FROM tm_b WHERE event = 'application_status_changed' AND lifecycle_event = 'reinstated'
    UNION ALL
    SELECT 'moved on' AS outcome FROM tm_b
    WHERE event = 'application_status_changed' AND status IN ('in_progress', 'payment_setup_pending')
      AND lifecycle_event = 'transitioned'
) GROUP BY outcome ORDER BY outcome
LIMIT 10000
