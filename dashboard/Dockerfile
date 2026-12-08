# Build from the repository's main folder: docker build -f dashboard/Dockerfile -t telemetry-dashboard .
FROM --platform=$BUILDPLATFORM node:24-bookworm-slim AS pages
WORKDIR /src/dashboard-ui
COPY dashboard-ui/package.json dashboard-ui/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY dashboard-ui ./
RUN npm run build

FROM --platform=$BUILDPLATFORM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /src
COPY pom.xml .
COPY cleaner/pom.xml cleaner/
COPY forwarder/pom.xml forwarder/
COPY common common
COPY posthog posthog
COPY dashboard dashboard
COPY --from=pages /src/dashboard-ui/dist dashboard-ui/dist
RUN mvn -q -B -pl dashboard -am package

FROM eclipse-temurin:25-jre
RUN apt-get update && apt-get -y upgrade && rm -rf /var/lib/apt/lists/* /usr/bin/pebble
WORKDIR /app
COPY --from=build /src/dashboard/target/dashboard.jar app.jar
USER 10001
EXPOSE 8099
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
