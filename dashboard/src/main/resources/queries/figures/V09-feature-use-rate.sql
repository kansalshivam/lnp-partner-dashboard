-- title: Feature use rate
-- kind: partial
SELECT (SELECT round(countIf(payment_mode = 'online') / count(), 4) FROM tm_b WHERE event = 'payment_completed') AS online_payment_share,
       (SELECT round(countIf(app = 'employee') / count(), 4) FROM tm_s
        WHERE event = 'Form submitted' AND app IN ('citizen', 'employee')) AS counter_assisted_share
LIMIT 10000
