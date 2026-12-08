-- title: Freshness per data type against target
-- kind: exact
-- live: true
SELECT instance_id, data_type, dateDiff('minute', max(ts), now()) AS minutes_ago,
       if(minutes_ago <= {freshness_target_minutes}, 'within target', 'late') AS freshness
FROM (SELECT instance_id, event AS data_type, ts FROM tm_backend)
GROUP BY instance_id, data_type ORDER BY instance_id, data_type
LIMIT 10000
