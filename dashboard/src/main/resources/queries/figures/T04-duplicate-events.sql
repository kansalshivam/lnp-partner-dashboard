-- title: Duplicate events
-- kind: exact
SELECT count() AS received, count(DISTINCT uuid) AS distinct_events,
       received - distinct_events AS duplicates_removed, round(duplicates_removed / received, 4) AS duplicate_share
FROM {event_ids}
LIMIT 10000
