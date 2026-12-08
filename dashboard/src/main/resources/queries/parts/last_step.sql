-- The latest date an account moved on in set-up. (PostHog's greatest() takes exactly two values.)
greatest(greatest(coalesce(created_at, toDateTime('1970-01-01 00:00:00')), coalesce(first_admin_at, toDateTime('1970-01-01 00:00:00'))),
         greatest(greatest(coalesce(first_template_added_at, toDateTime('1970-01-01 00:00:00')), coalesce(first_published_at, toDateTime('1970-01-01 00:00:00'))),
                  coalesce(last_setup_at, toDateTime('1970-01-01 00:00:00'))))
