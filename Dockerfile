FROM maven:3.9.9-eclipse-temurin-17 AS build

WORKDIR /workspace
COPY . .

ARG SERVICE_MODULE
RUN test -n "$SERVICE_MODULE" \
    && mvn -B -DskipTests -pl "$SERVICE_MODULE" -am package

FROM eclipse-temurin:17-jre

RUN apt-get update \
    && apt-get install -y --no-install-recommends curl iproute2 docker.io \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app
ARG SERVICE_MODULE
ARG SERVICE_PORT=8080
ENV SERVICE_PORT=${SERVICE_PORT}
COPY --from=build /workspace/${SERVICE_MODULE}/target/${SERVICE_MODULE}-1.0.0-SNAPSHOT.jar app.jar
EXPOSE ${SERVICE_PORT}
HEALTHCHECK --interval=10s --timeout=3s --start-period=45s --retries=12 \
    CMD ["/bin/sh", "-c", "curl -fsS \"http://localhost:${PORT:-${SERVICE_PORT}}/actuator/health\" || exit 1"]
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
