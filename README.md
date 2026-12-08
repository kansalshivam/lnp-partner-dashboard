# Partner onboarding dashboard

Shows how far each LnP account has come: signed up, set up a service, went live, got its first application and
certificate, and where it is stuck. It only reads; it never changes anything in LnP. There is no database.

```
LnP's Kafka  →  cleaner  →  Kafka (clean events)  →  forwarder  →  PostHog  →  dashboard  →  pages
LnP's screens  ───────────────────────────────────────────────→  PostHog
```

| Part | What it does |
|---|---|
| **cleaner** | reads LnP's Kafka messages, keeps only the allowed fields (no names, phones or emails), writes clean events back to Kafka |
| **forwarder** | sends every clean event to PostHog, and tries again if PostHog is down |
| **dashboard** | signs people in with Keycloak, asks PostHog, serves the pages |

The LnP apps also send screen events ("Service published", "Form submitted") from the browser straight to PostHog.

## What does it show?

| Page | It answers |
|---|---|
| **Overview** | Who needs help? How many accounts are live or stuck? |
| **Accounts** | How far has each account come, where is it stuck, and for how many days? |
| **Going live** | How long does it take to go live? Which set-up step slows accounts down? |
| **Use after going live** | Are applications coming in? Are offices working on them? |
| **Citizen journey** | Where do citizens drop off? Do they download and check their licences? |
| **Services and templates** | Which templates do accounts pick? What do they change? |
| **Data health** | Is data arriving, and how fresh is it? |

On every card, "How is this counted?" explains the number in plain words.

## Where is everything?

| I want | Open |
|---|---|
| To see the pages right now | download [preview.html](preview.html) and open it in a browser (made-up data, nothing to install) |
| The code of the pages (React) | [dashboard-ui/src/screens](dashboard-ui/src/screens) |
| The APIs (Swagger) | [api/openapi.yaml](api/openapi.yaml), paste it into [editor.swagger.io](https://editor.swagger.io) |
| The code of the APIs | [ApiController.java](dashboard/src/main/java/org/egov/telemetry/dashboard/ApiController.java) |
| How a number is counted | [queries/figures](dashboard/src/main/resources/queries/figures), one small file per number |
| Which Kafka messages are read, and which fields are kept | [EventMapper.java](cleaner/src/main/java/org/egov/telemetry/cleaner/EventMapper.java) |
| The sending to PostHog | [forwarder](forwarder/src/main/java/org/egov/telemetry/forwarder) |
| The sign-in | [SecurityConfig.java](dashboard/src/main/java/org/egov/telemetry/dashboard/SecurityConfig.java), [deploy/keycloak-realm.json](deploy/keycloak-realm.json) |
| The code the services share (Kafka login, settings check) | [common](common/src/main/java/org/egov/telemetry/common) |
| To deploy it | [deploy/kubernetes.yaml](deploy/kubernetes.yaml) |
| To add a new number | [ADD-A-NUMBER.md](ADD-A-NUMBER.md) |

## Set it up in 5 steps

**Collect these first:**

| What | Example | Goes to |
|---|---|---|
| Website of the LnP apps | `sandbox.example.org` | `DASHBOARD_INSTANCES`, so screen events are matched to this installation |
| Kafka address | `kafka:9092` | `KAFKA_BOOTSTRAP_SERVERS` |
| PostHog **project key** | `phc_...` | `TELEMETRY_PROJECT_KEY`: the forwarder **sends** with it |
| PostHog **project id** | `123456` | `POSTHOG_PROJECT_ID`: the project the dashboard **reads** |
| PostHog **personal key**, scope "Query: Read" | `phx_...` | `POSTHOG_PERSONAL_API_KEY`: the dashboard **reads** with it |
| Keycloak address | `https://your-host/keycloak` | `KEYCLOAK_ISSUER_URI` |
| Two long random texts you make up | | `TELEMETRY_INSTANCE_SECRET`, `KEYCLOAK_CLIENT_SECRET` |

Normally each installation has its own PostHog project. It must be **the same project its LnP apps send their screen events to**.
The PostHog addresses in the files (`POSTHOG_HOST`, `TELEMETRY_DESTINATION_URL`) are for its US cloud; for the
EU cloud, write `eu` in place of `us`. The forwarder and the dashboard must be allowed to reach PostHog over the internet.

**1. PostHog: create the stored copies.** The dashboard reads three small copies of the events, so pages are fast.
Needs Python 3.9+ and a personal API key with the scopes "Query: Read" and "Data warehouse view: Write"
([more](posthog/README.md)).

```
POSTHOG_HOST=https://us.posthog.com POSTHOG_PROJECT_ID=your-id POSTHOG_PERSONAL_API_KEY=your-key python posthog/create_views.py
```

**2. Kafka: create the topics.**

```
BOOTSTRAP=your-kafka:9092 REPLICATION=3 bash deploy/create-topics.sh
```

The cleaner also makes three topics of its own, named `digit-telemetry-cleaner-matching-...`. If your Kafka has permissions,
let it create those.

**3. Keycloak: add the sign-in.** In `deploy/keycloak-realm.json` replace `${DASHBOARD_URL}` (for example
`https://your-host/partner-dashboard`) and `${DASHBOARD_CLIENT_SECRET}`, then import the file as a new realm. Add a user for each
person and give them the role `egov-viewer`.

**4. Build the three images.**

```
docker build -f cleaner/Dockerfile   -t your-registry/telemetry-cleaner:1.0.0 .
docker build -f forwarder/Dockerfile -t your-registry/telemetry-forwarder:1.0.0 .
docker build -f dashboard/Dockerfile -t your-registry/telemetry-dashboard:1.0.0 .
```

**5. Deploy.** Replace every `CHANGE_ME` in `deploy/kubernetes.yaml`, then:

```
kubectl apply -f deploy/kubernetes.yaml
```

**Check it:** open `https://your-host/partner-dashboard/` and sign in. Then take one test account from sign-up to a downloaded licence
and watch its numbers move (allow about 30 minutes).

**On one computer instead:** copy `.env.example` to `.env`, fill it in, do step 1, then `docker compose up --build`. It brings
its own Kafka and Keycloak. Add your user at http://keycloak.localhost:8080 (realm `partner-dashboard`, role `egov-viewer`),
then open http://localhost:8099.

## If something doesn't work

| You see | Check |
|---|---|
| A service doesn't start | its log names the setting that is missing or wrong |
| Data health says the instance is silent | the forwarder's log, the Kafka address, the project key |
| Applications or accounts don't show | the counters at `/stats` of the cleaner (port 8081) and the forwarder (port 8082): how many events were written, dropped and delivered |
| An old account has no "created" date | it was created before the oldest message Kafka still holds; the cleaner starts from that one |
| Events in the topic `digit-product-telemetry-dlt` | PostHog was down for more than 13 hours. Copy them back into `digit-product-telemetry`; nothing is counted twice |
| Applications show, but set-up steps and downloads stay empty | the website in `DASHBOARD_INSTANCES`; the LnP apps must send to the same PostHog project |
| Every number shows an error | step 1 was not done, or the personal key or project id is wrong |
| "Your login doesn't include any partner instance yet" | the user needs the role `egov-viewer` |

## What happens to one event?

Example: **a citizen applies for a licence.**

1. LnP writes a message to Kafka, as it already does today. LnP needs no change.
2. The cleaner reads it and keeps only the account, the service, the status and a scrambled application number. The rest is dropped.
3. The forwarder sends this small event to PostHog. If PostHog is down, it keeps trying for about 13 hours, then keeps the event in a
   separate topic, for as long as Kafka keeps messages.
4. PostHog stores it. Every 15 minutes it refreshes the stored copies the dashboard reads.
5. The dashboard sends its queries to PostHog, **PostHog does the counting**, and the dashboard keeps the answers in memory.
6. The page shows "Applications: 1 more".

## What data leaves LnP through Kafka?

| About | LnP's topic | Sent to PostHog |
|---|---|---|
| an account | `account-create-tenant`, `account-update-tenant`, `account-delete-tenant` | its code; created, switched on or off, deleted |
| an application | `certificate-lifecycle-events` | the account, the service, the status, a scrambled application number, whether an officer or a payment moved it |
| a certificate | `certificate-lifecycle-events` | the account, the service, whether the documents are complete, the scrambled application number |
| a payment | `billing-create-payment` | the account, the service, paid (online or offline) or cancelled, the scrambled application number. **No amount.** |

Every event also carries its time and the installation it came from. Every 5 minutes the forwarder adds a sign of life, with how many
events it sent and how many are waiting.

Names, phones, emails, addresses, form answers and documents are never sent. The list `ALLOWED` in `EventMapper.java` enforces this:
what isn't in it doesn't go out. Screen events are sent by the LnP apps themselves, not by this code.

## Why is it built this way?

| Question | Answer |
|---|---|
| Why two services, cleaner and forwarder? | If PostHog is down, only the sending waits. And only the cleaner ever sees LnP's full messages. |
| Why no database? | PostHog already stores the events and does the counting. Logins are in Keycloak. The dashboard holds only answers and sign-ins, in memory. |
| Why stored copies in PostHog? | Reading all raw events for every number is slow and uses up PostHog's reading limit. |
| Why its own Keycloak realm? | LnP logins belong to one account. This dashboard shows all accounts, so it needs separate logins. |
| Does it slow LnP down? | It doesn't call LnP's APIs or database. It only reads Kafka, like any other consumer. |
| What if there are many more events? | Run more cleaner and forwarder pods, up to the number of partitions (3 in `create-topics.sh`). The dashboard stays at one pod, because sign-ins are in its memory. |
| What if there are many more accounts? | A query returns at most 10,000 rows. Applications per day gets there first: it has one row per service for each day with applications. Before that, raise `LIMIT` in [its file](dashboard/src/main/resources/queries/figures/U01-applications-submitted-per-account.sql), or its count comes out too low. |
| Can one dashboard show several installations? | Yes. Let them all send to one PostHog project, each with its own cleaner and forwarder, and list them in `DASHBOARD_INSTANCES`. |

## The APIs

The pages call these for you. All of them only read.

| API | What it gives |
|---|---|
| `GET /v1/me` | who is signed in, and what they may see |
| `GET /v1/settings` | the day limits, such as "stuck after 10 days" |
| `GET /v1/figures` | the list of numbers |
| `GET /v1/figures/{id}` | one number |
| `GET /v1/details/{id}` | the accounts, services or set-up steps behind the numbers |
| `GET /v1/status` | how the reading from PostHog is going (role `egov-viewer` only) |

[api/openapi.yaml](api/openapi.yaml) has every field and error, sign-out and the health checks.

## Add a new number later

New information can come from Kafka or from a screen. This is what changes:

| It comes from | Cleaner | Forwarder | PostHog files | Dashboard |
|---|---|---|---|---|
| **Kafka** | let it through | no change | add its name | add a query and a card |
| **a screen** (browser to PostHog) | no change | no change | only for a new page or detail | add a query and a card |

[ADD-A-NUMBER.md](ADD-A-NUMBER.md) shows every step with code to copy, from the Kafka message to the card on the page.

## Who can see what?

| Login | Sees |
|---|---|
| role `egov-viewer` | everything |
| user attribute `instances` (for example `sandbox`) | only those instances |
| neither | nothing |

## Settings

You only fill in the `CHANGE_ME` values. A service with a missing or wrong setting doesn't start, and its log says which one.

**What counts as stuck, live or late** (already filled in):

| Setting | Value | Meaning |
|---|---|---|
| `DASHBOARD_STALL_DAYS` | `10` | no progress for this many days: the account is **stuck** |
| `DASHBOARD_DORMANT_DAYS` | `30` | an application in the last this many days: the account is **live** |
| `DASHBOARD_TARGET_BUSINESS_DAYS` | `5` | target for going live, in business days |
| `DASHBOARD_FRESHNESS_WINDOW_MINUTES` | `15` | no sign of life for this long: the instance is **silent** |
| `DASHBOARD_FRESHNESS_TARGET_MINUTES` | `60` | data older than this is **late** |

**Which installation this is** (already filled in for a sandbox, except the website):

| Setting | Value | Meaning |
|---|---|---|
| `TELEMETRY_INSTANCE_ID` | `sandbox` | the installation's name, on every event |
| `TELEMETRY_PARTNER_ID` | `egov` | who runs it |
| `TELEMETRY_ENVIRONMENT` | `sandbox` | `sandbox`, `uat` or `production` |
| `DASHBOARD_INSTANCES` | <code>sandbox&#124;egov&#124;sandbox&#124;website</code> | the same three, then the website; put `;` between two installations |
| `DASHBOARD_HEADLINE_ENVIRONMENT` | `sandbox` | the environment the numbers count; must be one in `DASHBOARD_INSTANCES` |
| `DASHBOARD_EXCLUDED_ACCOUNTS` | `BASETENANT` | accounts left out of every number, such as LnP's own; put `,` between two |

<details>
<summary><b>All other settings</b> (leave them as they are unless you need one)</summary>

| Cleaner and forwarder | Default | Meaning |
|---|---|---|
| `TELEMETRY_ENABLED` | `true` | `false` pauses both |
| `TELEMETRY_TOPIC_CERTIFICATE` | `certificate-lifecycle-events` | LnP's topic for applications and certificates |
| `TELEMETRY_TOPIC_PAYMENT` | `billing-create-payment` | LnP's topic for payments |
| `TELEMETRY_TOPIC_ACCOUNT` | filled in | LnP's three topics for accounts |
| `TELEMETRY_TOPIC_OUT` | `digit-product-telemetry` | the topic for clean events |
| `TELEMETRY_LICENCE_BUSINESS_SERVICES` | empty | empty: a payment counts only if it belongs to a licence application |
| `TELEMETRY_PAYMENT_MATCH_WAIT_MINUTES` | `10` | how long a payment waits for its application |
| `TELEMETRY_RETRY_SCHEDULE_MS` | 5 min, 1 h, 2 h, 10 h | waits before each new try, in milliseconds; one `-retry-` topic per wait |
| `TELEMETRY_RETRY_MAX_WAIT_MS` | `300000` | longest pause when PostHog asks to slow down |
| `TELEMETRY_HEARTBEAT_MS` | `300000` | how often the forwarder sends a sign of life |
| `TELEMETRY_KEY_CHECK` | `true` | check the PostHog project key at start |
| `TELEMETRY_PRODUCT_VERSION` | `unknown` | LnP's version, on every event |
| `TELEMETRY_APPLICATION_ID` | `digit-telemetry-cleaner` | the cleaner's name in Kafka |
| `TELEMETRY_GROUP_ID` | `digit-telemetry-forwarder` | the forwarder's name in Kafka |
| `TELEMETRY_STATE_DIR` | the temp folder | the cleaner's working files; Kafka keeps a copy |
| `TELEMETRY_DESTINATION_AUTH` | empty | only if a gateway in front of PostHog wants a fixed `Authorization` header |
| `TELEMETRY_AUTH_TOKEN_URL`, `TELEMETRY_AUTH_CLIENT_ID`, `TELEMETRY_AUTH_CLIENT_SECRET`, `TELEMETRY_AUTH_SCOPE` | empty | only if that gateway wants a Keycloak login |
| `KAFKA_SECURITY_PROTOCOL`, `KAFKA_SASL_MECHANISM`, `KAFKA_SASL_USERNAME`, `KAFKA_SASL_PASSWORD` | no login | only if Kafka needs a login |
| `KAFKA_SSL_TRUSTSTORE_LOCATION`, `KAFKA_SSL_TRUSTSTORE_PASSWORD`, `KAFKA_SSL_TRUSTSTORE_TYPE` | empty; type `PKCS12` | only if Kafka uses a private certificate |
| `CLEANER_PORT`, `FORWARDER_PORT` | `8081`, `8082` | |

| Dashboard | Default | Meaning |
|---|---|---|
| `DASHBOARD_CONTEXT_PATH` | empty | the path it is served under, for example `/partner-dashboard` |
| `DASHBOARD_FORWARD_HEADERS` | `none` | `framework` behind an ingress, so sign-in returns to the right address |
| `DASHBOARD_EGOV_ROLE` | `egov-viewer` | the role that sees everything |
| `KEYCLOAK_CLIENT_ID` | filled in: `partner-dashboard` | the client in `keycloak-realm.json` |
| `DASHBOARD_REFRESH_MINUTES` | `15` | how often numbers are read again from PostHog |
| `DASHBOARD_LIVE_REFRESH_MINUTES` | `5` | the same for the Data health numbers that must be up to the minute |
| `DASHBOARD_KEEP_WARM_HOURS` | `24` | a number nobody opened for this long is no longer refreshed |
| `DASHBOARD_WARM_AT_START` | `true` | read all numbers at start, so the first visitor doesn't wait |
| `DASHBOARD_QUERY_WAIT_SECONDS` | `120` | longest wait for one answer from PostHog |
| `DASHBOARD_POSTHOG_CONCURRENCY` | `3` | queries at the same time (PostHog's limit is 3) |
| `DASHBOARD_POSTHOG_REQUESTS_PER_HOUR` | `1800` | refreshing pauses at this many (PostHog's limit is 2,400) |
| `DASHBOARD_BUDGET_FLOOR_MB` | `2000` | refreshing pauses when less than this is left of PostHog's hourly reading limit |
| `DASHBOARD_PORT` | `8099` | |

</details>

## Run the tests

Java 25, Maven and Node 24:

```
cd dashboard-ui && npm ci && npm test && npm run build && cd ..
mvn test
```

After a change to the pages, `npm run build:preview` makes `preview.html` again.
