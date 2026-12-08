-- title: Attention list
-- kind: partial
-- live: true
-- Ranks 2, 5 and 6 are kept for failing steps, migration failures and release lag; no events exist for them yet.
SELECT rank, item, subject FROM (
    SELECT 1 AS rank, 'stalled' AS item, account_id AS subject FROM ({stalled})
    WHERE (last_step_at > toDateTime('1970-01-01 00:00:00') AND last_step_at < now() - toIntervalDay({stall_days}))
    UNION ALL
    SELECT 3 AS rank, 'needs eGov' AS item, marked_account AS subject FROM (
        SELECT DISTINCT o.account_id AS marked_account FROM ({open_issues}) AS o
        INNER JOIN issue_marks AS m ON o.account_id = m.account_id AND o.issue_type = m.issue_type
                                   AND o.application_key = m.application_key)
    UNION ALL
    SELECT 4 AS rank, 'instance silent' AS item, r.instance_id AS subject
    FROM (SELECT DISTINCT instance_id FROM instance_registry) AS r
    LEFT JOIN (SELECT instance_id, toNullable(max(ts)) AS hb FROM tm_backend WHERE event = 'telemetry_heartbeat'
               GROUP BY instance_id) AS h ON r.instance_id = h.instance_id
    WHERE (h.hb IS NULL AND r.instance_id NOT IN (SELECT DISTINCT instance_id FROM tm_screen WHERE instance_id IS NOT NULL))
       OR h.hb < now() - toIntervalMinute({freshness_window_minutes})
) ORDER BY rank, subject
LIMIT 10000
