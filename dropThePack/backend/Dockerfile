# syntax=docker/dockerfile:1

# ---- build ---------------------------------------------------------------
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -B -q dependency:go-offline
COPY src ./src
# Tests need Docker (Testcontainers) and run in CI, not in the image build.
RUN --mount=type=cache,target=/root/.m2 mvn -B -q package -DskipTests \
 && cp target/dropthepack-backend-*.jar /app.jar

# ---- run -----------------------------------------------------------------
FROM eclipse-temurin:21-jre
# The health check needs curl; the runtime runs as an unprivileged user.
RUN apt-get update \
 && apt-get install -y --no-install-recommends curl \
 && apt-get clean \
 && groupadd --system dtp \
 && useradd --system --gid dtp --home /app dtp \
 && mkdir -p /app/data/media \
 && chown -R dtp:dtp /app
WORKDIR /app
COPY --from=build /app.jar /app/app.jar
USER dtp
ENV DTP_LOCAL_STORAGE_DIR=/app/data/media
EXPOSE 8080
HEALTHCHECK --interval=15s --timeout=5s --start-period=60s --retries=5 \
  CMD curl -fsS http://localhost:8080/actuator/health || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-XX:+ExitOnOutOfMemoryError", "-jar", "/app/app.jar"]
