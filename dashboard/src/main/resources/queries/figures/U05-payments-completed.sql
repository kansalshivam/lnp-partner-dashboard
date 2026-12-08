-- title: Payments completed (count only)
-- kind: direct
SELECT account_id, payment_mode, count() AS payments FROM tm_b WHERE event = 'payment_completed'
GROUP BY account_id, payment_mode ORDER BY account_id, payment_mode
LIMIT 10000
