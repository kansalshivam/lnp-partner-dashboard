# Build from the repository's main folder: docker build -f cleaner/Dockerfile -t telemetry-cleaner .
FROM --platform=$BUILDPLATFORM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /src
COPY pom.xml .
COPY forwarder/pom.xml forwarder/
COPY dashboard/pom.xml dashboard/
COPY common common
COPY cleaner cleaner
RUN mvn -q -B -pl cleaner -am package

# Not Alpine: Kafka Streams needs a library (RocksDB) that does not run there.
FROM eclipse-temurin:25-jre
RUN apt-get update && apt-get -y upgrade && rm -rf /var/lib/apt/lists/* /usr/bin/pebble
WORKDIR /app
COPY --from=build /src/cleaner/target/cleaner.jar app.jar
USER 10001
EXPOSE 8081
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
