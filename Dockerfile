# syntax=docker/dockerfile:1
FROM eclipse-temurin:21-jdk AS build
WORKDIR /app

# Gradle is fetched with curl instead of the wrapper's own downloader.
#
# The wrapper follows https://services.gradle.org -> GitHub Releases, and the
# JVM connects only to the first address DNS returns for the release-asset CDN.
# On networks where that address is blackholed the wrapper hangs and every
# build fails, while curl fails over to the next address. Same version as
# gradle/wrapper/gradle-wrapper.properties, verified against the published
# SHA-256.
ARG GRADLE_VERSION=8.10.2
ARG GRADLE_SHA256=31c55713e40233a8303827ceb42ca48a47267a0ad4bab9177123121e71524c26
RUN set -eux; \
    curl -fsSL --retry 8 --retry-all-errors --retry-delay 2 \
        -o /tmp/gradle.zip \
        "https://services.gradle.org/distributions/gradle-${GRADLE_VERSION}-bin.zip"; \
    echo "${GRADLE_SHA256}  /tmp/gradle.zip" | sha256sum -c -; \
    mkdir -p /opt/gradle; \
    (cd /opt/gradle && jar xf /tmp/gradle.zip); \
    rm /tmp/gradle.zip; \
    chmod +x "/opt/gradle/gradle-${GRADLE_VERSION}/bin/gradle"; \
    ln -sf "/opt/gradle/gradle-${GRADLE_VERSION}/bin/gradle" /usr/local/bin/gradle; \
    gradle --version

# --- cacheable layer: build scripts only -----------------------------------
# Editing Java sources must not re-run dependency resolution, so the build
# files get their own layer ahead of the sources.
COPY settings.gradle.kts build.gradle.kts gradle.properties ./
COPY limiter-core/build.gradle.kts ./limiter-core/
COPY gateway/build.gradle.kts ./gateway/
COPY benchmarks/build.gradle.kts ./benchmarks/
RUN gradle --no-daemon :gateway:dependencies --quiet || true

# --- compile ----------------------------------------------------------------
COPY limiter-core ./limiter-core
COPY gateway ./gateway
RUN ok=0 \
    && for i in 1 2 3; do \
         if gradle :gateway:bootJar --no-daemon -x test; then ok=1; break; fi; \
         echo "gradle build attempt $i failed, retrying"; sleep 5; \
       done \
    && [ "$ok" = "1" ]

FROM eclipse-temurin:21-jre
RUN apt-get update && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY --from=build /app/gateway/build/libs/gateway.jar ./gateway.jar
EXPOSE 8080
ENTRYPOINT ["java","-jar","/app/gateway.jar"]
