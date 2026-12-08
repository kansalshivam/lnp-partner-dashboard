-- Every event's id, to count events that arrived twice.
SELECT uuid, created_at, properties.instance_id AS instance_id, properties.$host AS host
FROM events
