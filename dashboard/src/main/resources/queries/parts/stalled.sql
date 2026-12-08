-- Accounts with no application yet, and the date of their last set-up step.
SELECT account_id, {last_step} AS last_step_at, dateDiff('day', last_step_at, now()) AS days_since_step
FROM tm_steps
WHERE first_application_at IS NULL
