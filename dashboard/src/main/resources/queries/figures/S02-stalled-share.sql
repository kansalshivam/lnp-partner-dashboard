-- title: Stalled share
-- kind: partial
SELECT countIf((last_step_at > toDateTime('1970-01-01 00:00:00') AND last_step_at < now() - toIntervalDay({stall_days}))) AS stalled, count() AS not_live,
       if(not_live = 0, NULL, round(stalled / not_live, 4)) AS share
FROM ({stalled})
LIMIT 10000
