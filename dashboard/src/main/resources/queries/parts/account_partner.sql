-- The partner of each account, taken from its production instance.
SELECT DISTINCT a.account_id AS account_id, toNullable(r.partner_id) AS partner_id
FROM (SELECT DISTINCT account_id, instance_id FROM (
        SELECT account_id, instance_id, environment FROM tm_screen WHERE account_id IS NOT NULL
        UNION ALL
        SELECT account_id, instance_id, environment FROM tm_backend WHERE event != 'telemetry_heartbeat')
      WHERE environment = 'production') AS a
INNER JOIN instance_registry AS r ON a.instance_id = r.instance_id
