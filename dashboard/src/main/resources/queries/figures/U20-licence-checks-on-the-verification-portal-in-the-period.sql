-- title: Licence checks on the verification portal in the period
-- kind: direct
-- The portal is public: nobody signs in and no account is recorded, so checks are counted per instance.
SELECT instance_id, countIf(event = 'Verification started') AS checks_started,
       countIf(event = 'QR code scan completed') AS codes_read, countIf(event = 'QR code scan failed') AS codes_failed,
       countIf(event = 'Verification result viewed') AS results_shown
FROM tm_screen WHERE app = 'validator' AND environment = '{use_environment}' AND ts >= {period_start} AND ts < now()
GROUP BY instance_id ORDER BY instance_id
LIMIT 10000
