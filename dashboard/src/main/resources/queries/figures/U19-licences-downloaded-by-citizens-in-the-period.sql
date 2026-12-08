-- title: Licences downloaded by citizens in the period
-- kind: direct
-- Payment receipts and other documents are left out.
SELECT account_id, count(DISTINCT document_ref) AS licences, count() AS downloads, count(DISTINCT person) AS citizens
FROM tm_s WHERE app = 'citizen' AND event = 'Document downloaded' AND document_type = 'CERTIFICATE'
  AND ts >= {period_start} AND ts < now()
GROUP BY account_id ORDER BY account_id
LIMIT 10000
