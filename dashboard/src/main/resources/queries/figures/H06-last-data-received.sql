-- title: Last data received, per instance and data type
-- kind: exact
-- live: true
-- Uses event time; arrival time is close for product events and heartbeats.
SELECT instance_id, data_type, max(ts) AS last_received,
       dateDiff('minute', last_received, now()) AS minutes_ago FROM (
    SELECT instance_id, event AS data_type, ts FROM tm_backend
    UNION ALL
    SELECT instance_id, concat('screen: ', app) AS data_type, ts FROM tm_screen WHERE instance_id IS NOT NULL
) GROUP BY instance_id, data_type ORDER BY instance_id, data_type
LIMIT 10000
