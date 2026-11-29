# syntax=docker/dockerfile:1
# Production image: one jar with the API, WebSocket and the compiled Angular apps. Local development uses
# dev/compose.yml, not this file.

# --- Build: Maven installs the pinned Node and pnpm, builds Angular and packages the jar --------------------------
FROM eclipse-temurin:25-jdk AS build
WORKDIR /src
ENV pnpm_config_store_dir=/root/.local/share/pnpm/store

# Maven dependencies first: cached while pom.xml does not change
COPY backend/mvnw backend/pom.xml backend/
COPY backend/.mvn/ backend/.mvn/
RUN --mount=type=cache,target=/root/.m2 cd backend && ./mvnw -B -q -DskipFrontend dependency:go-offline

COPY frontend/ frontend/
COPY backend/src/ backend/src/
# Tests run in CI (they need Postgres). Node, pnpm's store and ~/.m2 live in BuildKit caches, not in the image
RUN --mount=type=cache,target=/root/.m2 \
    --mount=type=cache,target=/src/frontend/node \
    --mount=type=cache,target=/root/.local/share/pnpm/store \
    cd backend && ./mvnw -B -q package -DskipTests

# --- Runtime: JRE only, non-root -------------------------------------------------------------------------------
FROM eclipse-temurin:25-jre
RUN groupadd --system app && useradd --system --gid app --no-create-home app
WORKDIR /app
COPY --from=build /src/backend/target/relay-*.jar app.jar
USER app

ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
