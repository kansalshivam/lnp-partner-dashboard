-- title: Verification portal usage (platform)
-- kind: partial
-- Validator events carry no account.
SELECT countIf(event = 'QR code scan completed') AS completed, countIf(event = 'QR code scan failed') AS failed,
       if(completed + failed = 0, NULL, round(completed / (completed + failed), 4)) AS success_rate
FROM tm_screen WHERE app = 'validator' AND environment = '{use_environment}'
LIMIT 10000
