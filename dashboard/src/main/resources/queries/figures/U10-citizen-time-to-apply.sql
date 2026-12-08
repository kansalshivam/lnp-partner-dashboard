-- title: Citizen time to apply (seconds)
-- kind: direct
SELECT quantile(0.5)(seconds) AS median_seconds, quantile(0.9)(seconds) AS p90_seconds, count() AS cases
FROM (SELECT session,
             dateDiff('second', minIf(ts, event = 'Application started'), minIf(ts, event = 'Form submitted')) AS seconds
      FROM tm_s WHERE app = 'citizen' AND event IN ('Application started', 'Form submitted')
      GROUP BY session
      HAVING countIf(event = 'Application started') > 0 AND countIf(event = 'Form submitted') > 0 AND seconds >= 0)
LIMIT 10000
