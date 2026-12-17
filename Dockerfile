# Stage 1: Builder stage
FROM gradle:jdk26-alpine@sha256:eb85a4140c3f50dea3898174ec1b4c78c1d3f90b127db0ed2e4cc6a61c416cfa AS builder

WORKDIR /build

COPY build.gradle.kts settings.gradle.kts gradle.properties ./
COPY src ./src

# Always build the fat JAR inside the container (no artifacts from the build context)
RUN gradle shadowJar --no-daemon \
    && cp "$(ls /build/build/libs/*.jar | grep -v 'plain' | tail -n 1)" /build/app.jar

# Detect required Java modules from the fat JAR
RUN jdeps \
    --ignore-missing-deps \
    --print-module-deps \
    --multi-release 26 \
    /build/app.jar 2>/dev/null \
    | tr ',' '\n' | sort -u | tr '\n' ',' | sed 's/,$//' \
    > /tmp/jdeps_modules.txt \
    && cat /tmp/jdeps_modules.txt

# Build a minimal custom JRE with jlink
# Extra modules: jdeps may miss these for Ktor CIO + Kotlin coroutines + TLS
RUN JDEPS_MODS=$(cat /tmp/jdeps_modules.txt) \
    && EXTRA_MODS="java.logging,java.naming,jdk.crypto.ec,jdk.crypto.cryptoki,jdk.unsupported,jdk.zipfs" \
    && ALL_MODS=$(printf '%s\n' $(echo "${JDEPS_MODS},${EXTRA_MODS}" | tr ',' '\n') | sort -u | tr '\n' ',' | sed 's/,$//') \
    && echo "Building JRE with modules: ${ALL_MODS}" \
    && jlink \
        --add-modules "${ALL_MODS}" \
        --strip-debug \
        --no-man-pages \
        --no-header-files \
        --compress=zip-6 \
        --output /opt/jre-minimal

# Stage 2: Runtime stage (minimal Alpine: no shell tools beyond busybox, no curl/python/git)
FROM alpine:3.25.1@sha256:deacde40308b959536d03736c06b3d40e090189155a25fe244ec5c606cf9dc2e

# Only the native libraries the JVM needs
RUN apk upgrade --no-cache \
    && apk add --no-cache libgcc libstdc++ zlib \
    && adduser -D -H -s /sbin/nologin -u 10001 horiz

COPY --from=builder /opt/jre-minimal /opt/java/openjdk

ENV JAVA_HOME=/opt/java/openjdk
ENV PATH="${JAVA_HOME}/bin:${PATH}"

WORKDIR /app

COPY --from=builder /build/app.jar /app/app.jar

USER horiz
EXPOSE 8080

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
