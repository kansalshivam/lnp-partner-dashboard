#!/bin/bash
# Creates the Kafka topics of the cleaner and the forwarder. Safe to run again.
#   BOOTSTRAP=your-kafka:9092 bash create-topics.sh
# Run it where Kafka's own scripts are (for example inside a Kafka pod). PARTITIONS and REPLICATION are optional.
set -e
kafka=$(command -v kafka-topics.sh || echo /opt/kafka/bin/kafka-topics.sh)

create() {
  "$kafka" --bootstrap-server "$BOOTSTRAP" --create --if-not-exists --topic "$1" \
    --partitions "${PARTITIONS:-3}" --replication-factor "${REPLICATION:-1}"
}

create digit-product-telemetry
for n in 0 1 2 3; do create "digit-product-telemetry-retry-$n"; done # one per wait in TELEMETRY_RETRY_SCHEDULE_MS
create digit-product-telemetry-dlt                                   # still failing after the last retry
create digit-product-telemetry-4xx-dlt                               # refused by PostHog as not valid

# LnP's own topics exist wherever LnP runs. Only a Kafka without LnP (docker-compose.yml) needs them made.
if [ "$WITH_LNP_TOPICS" = true ]; then
  for t in certificate-lifecycle-events billing-create-payment \
           account-create-tenant account-update-tenant account-delete-tenant; do create "$t"; done
fi
