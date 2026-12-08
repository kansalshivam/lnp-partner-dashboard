# The stored copies in PostHog

The dashboard reads three small copies of the events instead of all of PostHog's raw events. PostHog refreshes them every 15
minutes.

| Copy | What it holds |
|---|---|
| `lnp_backend_events` | the events from Kafka |
| `lnp_screen_events` | the events from the LnP screens |
| `lnp_event_ids` | every event's id, to count events that arrived twice |

Create them once per PostHog project, before the dashboard starts, and again after a change to a `.sql` file here:

```
POSTHOG_HOST=https://us.posthog.com POSTHOG_PROJECT_ID=your-id POSTHOG_PERSONAL_API_KEY=your-key python create_views.py
```

The key needs the scopes "Query: Read" and "Data warehouse view: Write". It is only for this step; the dashboard has its own key with
"Query: Read". Running it again is safe. Add `--check` to only look.

After a change to `lnp_backend_events.sql` or `lnp_screen_events.sql`, also build the dashboard again: the figures that must be up to
the minute use these files too.

If a copy is missing, the dashboard says so in its log when it starts, and its figures show an error.
