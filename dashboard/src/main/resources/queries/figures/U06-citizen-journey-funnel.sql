-- title: Citizen journey funnel (sessions per step)
-- kind: direct
SELECT indexOf(['Citizen url accessed', 'Auth flow started', 'Otp submitted', 'Application started',
                'Form submitted', 'Payment completed', 'Licence downloaded'], step) AS n, step,
       count(DISTINCT session) AS sessions
FROM (SELECT session, if(event = 'Document downloaded', 'Licence downloaded', event) AS step FROM tm_s
      WHERE app = 'citizen'
        AND (event IN ('Citizen url accessed', 'Auth flow started', 'Otp submitted', 'Application started',
                       'Form submitted', 'Payment completed')
             OR (event = 'Document downloaded' AND document_type = 'CERTIFICATE')))
GROUP BY step ORDER BY n
LIMIT 10000
