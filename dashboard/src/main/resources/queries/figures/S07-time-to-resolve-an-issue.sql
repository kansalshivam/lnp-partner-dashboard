-- title: Time to resolve an issue (payment set-up pending)
-- kind: partial
-- Only payment set-up pending is ever seen cleared.
SELECT quantile(0.5)(days) AS median_days, quantile(0.9)(days) AS p90_days, count() AS cases
FROM (
    SELECT application_key, {business_days: detected_at to cleared_at} AS days
    FROM (SELECT account_id, certificate_type_code, application_key,
                 if(countIf(if(event = 'application_submitted', initial_status, status) = 'payment_setup_pending') = 0, NULL,
                    minIf(ts, if(event = 'application_submitted', initial_status, status) = 'payment_setup_pending')) AS detected_at,
                 if(countIf(event != 'application_submitted' AND status != 'payment_setup_pending') = 0, NULL,
                    minIf(ts, event != 'application_submitted' AND status != 'payment_setup_pending')) AS raw_cleared,
                 if(raw_cleared > detected_at, raw_cleared, NULL) AS cleared_at
          FROM tm_b
          WHERE application_key IS NOT NULL
            AND event IN ('application_submitted', 'application_status_changed', 'certificate_issued')
          GROUP BY account_id, certificate_type_code, application_key)
    WHERE detected_at IS NOT NULL AND cleared_at IS NOT NULL
)
LIMIT 10000
