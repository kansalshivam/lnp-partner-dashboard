-- The furthest set-up step each service reached (1 = the first in setup_steps.sql).
(SELECT concat(account_id, '|', service_id) AS svc, max(indexOf([{setup_steps}], event)) AS furthest
 FROM tm_s
 WHERE app = 'admin' AND service_id IS NOT NULL AND event IN ({setup_steps})
 GROUP BY svc)
