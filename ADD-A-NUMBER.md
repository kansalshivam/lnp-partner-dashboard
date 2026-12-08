# Add a new number to the dashboard

New information reaches the dashboard in two ways. Find yours and follow the steps in order.

| Where does it come from? | Steps |
|---|---|
| **Kafka** (an LnP service sends a message) | 1, 2, 3, 4, 5 |
| **A screen** (the browser sends an event to PostHog) | 3 (only for a new page or detail), 4, 5 |

The forwarder is in no step: it sends on whatever the cleaner writes.

**Start sending early.** PostHog keeps events that no number uses yet, so they can be counted later. What was never sent can't be
counted.

**Never send personal details** (names, phones, emails). The cleaner blocks them for Kafka. Nothing checks screen events, so whoever
adds one must leave them out.

## The example

We want a card that says **how many governments and how many partners signed up**. Say LnP adds `"accountType": "GOVERNMENT"` (or
`"PARTNER"`) to the `data` part of its "account created" Kafka message.

## Step 1. Let the detail through (cleaner)

Open [EventMapper.java](cleaner/src/main/java/org/egov/telemetry/cleaner/EventMapper.java).

In the list `ALLOWED`, add the new detail, `account_type`, to its event. A detail that is not in this list is never sent.

```java
Map.entry("account_created", Set.of("account_id", "org_country_code", "account_type")),
```

In `mapAccount`, copy it from the message, above `String id = ...`:

```java
String accountType = upper(text(data, "accountType"));
if (name.equals("account_created") && Set.of("GOVERNMENT", "PARTNER").contains(accountType)) {
    p.put("account_type", accountType);
}
```

A new **event** works the same way: a new line in `ALLOWED`, and an `envelope("its_name", ...)` in the `map...` method of its topic.

## Step 2. Only for a new Kafka topic

Skip this if the cleaner already reads the topic, as in the example.

1. `EventMapper.java`: add a name to `Source`, a `case` for it in `map`, and its own `map...` method.
2. [TelemetrySettings.java](cleaner/src/main/java/org/egov/telemetry/cleaner/TelemetrySettings.java): add a setting for the topic's name,
   empty by default, like `topicAccount`.
3. [CleanerTopology.java](cleaner/src/main/java/org/egov/telemetry/cleaner/CleanerTopology.java): copy the loop for the account topics and
   put yours after it.
4. Set the topic's name where `TELEMETRY_TOPIC_ACCOUNT` is set. The topic must exist before the cleaner starts.

## Step 3. Let the numbers use it (PostHog)

**A new Kafka event:** add its name to the list at the end of [lnp_backend_events.sql](posthog/lnp_backend_events.sql).

**A new detail of a Kafka event** (the example):

1. In `lnp_backend_events.sql`, add a line above `properties.$host AS host`:

   ```sql
   properties.account_type AS account_type,
   ```

   and add `account_type, ` before `host` in the `-- columns:` line.
2. In [base.sql](dashboard/src/main/resources/queries/base.sql), in `tm_backend`, add it before `any(org_country_code)`:

   ```sql
   any(account_type) AS account_type,
   ```

**A new screen event:** nothing to do if its page is under `/license/`. For other pages, change the `LIKE '/license/%'` line in
[lnp_screen_events.sql](posthog/lnp_screen_events.sql). A new detail goes in that file (both `SELECT`s and the `-- columns:` line) and in
`tm_screen` in `base.sql` (both `SELECT`s).

## Step 4. Count it and show it (dashboard)

**The number.** Add a file `N01-who-signed-up.sql` to [queries/figures](dashboard/src/main/resources/queries/figures). `N01` is its id.

```sql
-- title: Who signed up
-- kind: direct
SELECT account_type, count(DISTINCT account_id) AS accounts
FROM tm_b WHERE event = 'account_created' AND account_type IS NOT NULL AND ts >= {period_start}
  AND account_id IN (SELECT account_id FROM tm_accounts)
GROUP BY account_type ORDER BY account_type
```

| Read from | It holds |
|---|---|
| `tm_b` | the Kafka events |
| `tm_s` | the screen events of people who are in an account |
| `tm_screen` | all screen events, also before an account exists |
| `tm_accounts` | one row per account, deleted ones left out |

**The card.** In [GoingLive.tsx](dashboard-ui/src/screens/GoingLive.tsx), add `<SignedUpCard />` inside `<FlowGrid>`, and at the end of the
file:

```tsx
function SignedUpCard() {
  const { t } = useTranslation();
  const n01 = useFigure("N01", "all");
  return (
    <Card question={t("signedUp.question")} figures={["N01"]}>
      <Ready queries={[n01]}>
        {() => {
          const bars = objects(n01.data).map((r) => ({ label: words(String(r.account_type)), value: num(r.accounts) ?? 0 }));
          return bars.length === 0 ? <Empty /> : <BarList label={t("signedUp.question")} unit="accounts" bars={bars} />;
        }}
      </Ready>
    </Card>
  );
}
```

**The words.** In [en.json](dashboard-ui/src/locales/en.json), add at the top, after the first `{`:

```json
"signedUp": { "question": "Who signed up?" },
```

and inside `"figure"`, how it is counted:

```json
"N01": "Accounts created and not deleted, by what they chose at sign-up: government or partner.",
```

## Step 5. Test and release

1. Run the tests (see the [README](README.md#run-the-tests)). One fails if a number has no card or no explanation.
2. If you did step 3, run `create_views.py` again ([how](posthog/README.md)).
3. Build and deploy the cleaner (only if you did step 1 or 2) and the dashboard. Leave the forwarder as it is.

The new number shows within about 15 minutes.
