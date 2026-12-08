-- title: Feature set-up rate
-- kind: partial
-- Notifications, sign-in, password reset, languages and credentials not visible.
SELECT feature, round(count(DISTINCT account_id) / (SELECT count() FROM tm_accounts), 4) AS share,
       count(DISTINCT account_id) AS accounts
FROM (
    SELECT account_id, multiIf(event = 'Boundary confirmed', 'boundaries', event = 'Theme confirmed', 'theme',
                               'counter-assisted') AS feature
    FROM tm_s WHERE (app = 'admin' AND event IN ('Boundary confirmed', 'Theme confirmed'))
                 OR (app = 'employee' AND event = 'Form submitted')
    UNION ALL
    SELECT account_id, 'payments' AS feature FROM tm_b WHERE event = 'payment_completed'
) GROUP BY feature ORDER BY feature
LIMIT 10000
