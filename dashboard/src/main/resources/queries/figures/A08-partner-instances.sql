-- title: Partner instances, reporting or silent
-- kind: entered
-- live: true
-- "screens only": the apps send screen events, but no heartbeat has ever come from a forwarder there.
SELECT r.instance_id AS instance_id, r.environment AS environment, h.last_heartbeat AS last_heartbeat,
       multiIf(h.last_heartbeat IS NOT NULL
               AND h.last_heartbeat >= now() - toIntervalMinute({freshness_window_minutes}), 'reporting',
               h.last_heartbeat IS NULL AND r.instance_id IN (SELECT DISTINCT instance_id FROM tm_screen WHERE instance_id IS NOT NULL),
               'screens only', 'silent') AS state,
       r.partner_id AS partner_id
FROM (SELECT DISTINCT instance_id, environment, partner_id FROM instance_registry) AS r
LEFT JOIN (SELECT instance_id, toNullable(max(ts)) AS last_heartbeat FROM tm_backend WHERE event = 'telemetry_heartbeat'
           GROUP BY instance_id) AS h ON r.instance_id = h.instance_id
ORDER BY instance_id
LIMIT 10000
