-- title: Form drop-off by step
-- kind: direct
-- Assumes `step` is a step number; to check on real data.
SELECT step_no, sessions,
       sessions - coalesce(next_sessions, 0) AS dropped_before_next
FROM (SELECT toInt(step) AS step_no, count(DISTINCT session) AS sessions FROM tm_s
      WHERE app = 'citizen' AND event = 'Form step completed' AND step IS NOT NULL GROUP BY step_no) AS a
LEFT JOIN (SELECT toInt(step) - 1 AS prev_no, count(DISTINCT session) AS next_sessions FROM tm_s
           WHERE app = 'citizen' AND event = 'Form step completed' AND step IS NOT NULL GROUP BY prev_no) AS b
  ON a.step_no = b.prev_no
ORDER BY step_no
LIMIT 10000
