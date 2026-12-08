# Build from the repository's main folder: docker build -f forwarder/Dockerfile -t telemetry-forwarder .
FROM --platform=$BUILDPLATFORM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /src
COPY pom.xml .
COPY cleaner/pom.xml cleaner/
COPY dashboard/pom.xml dashboard/
COPY common common
COPY forwarder forwarder
RUN mvn -q -B -pl forwarder -am package

FROM eclipse-temurin:25-jre
RUN apt-get update && apt-get -y upgrade && rm -rf /var/lib/apt/lists/* /usr/bin/pebble
WORKDIR /app
COPY --from=build /src/forwarder/target/forwarder.jar app.jar
USER 10001
EXPOSE 8082
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
