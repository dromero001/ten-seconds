# The base images are pinned to their digest; Dependabot proposes the new one when the tag moves
FROM eclipse-temurin:25-jdk@sha256:a3004be8af9de358fb952d3535a3c3475d16d32430b9dff29f91a6fb8f9c8677 AS build
# Node, which builds the web app, needs it
RUN apt-get update && apt-get install -y --no-install-recommends libatomic1 && rm -rf /var/lib/apt/lists/*
WORKDIR /src
COPY . .
# Gradle's and Node's downloads live in caches that the next build finds again, instead of in the image
RUN --mount=type=cache,target=/root/.gradle --mount=type=cache,target=/src/web/.gradle --mount=type=cache,target=/src/web/node_modules \
    ./gradlew --no-daemon :apps:installDist

FROM eclipse-temurin:25-jre@sha256:daac5882d913911e9e6a8636545b89fa774963a97a2f18f57825d288246ff15a
COPY --from=build /src/apps/build/install/apps/lib /app/lib
USER 1000
# compose.yaml says which of the two programs to run
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=70", "-cp", "/app/lib/*"]
