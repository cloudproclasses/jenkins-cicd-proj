# syntax=docker/dockerfile:1
#
# Packages the jar that Jenkins already built and tested (target/app.jar), so the image
# contains exactly the tested artifact. Build it first:  mvn -B package
#
# ---- extract: split the jar into layers, so dependency layers are cached between releases
FROM eclipse-temurin:25-jre-alpine AS extract
WORKDIR /build
COPY target/app.jar app.jar
RUN java -Djarmode=tools -jar app.jar extract --layers --launcher --destination extracted

# ---- runtime: small JRE image, non-root ---------------------------------------
FROM eclipse-temurin:25-jre-alpine

ARG APP_VERSION=dev
ARG APP_COMMIT=local
LABEL org.opencontainers.image.title="catalog-service" \
      org.opencontainers.image.source="https://github.com/cloudproclasses/jenkins-cicd-proj" \
      org.opencontainers.image.version="${APP_VERSION}" \
      org.opencontainers.image.revision="${APP_COMMIT}"

RUN addgroup -S -g 10001 app && adduser -S -u 10001 -G app -H -s /sbin/nologin app

WORKDIR /app
# Least-changing layers first: dependencies, then the loader, then our own classes.
COPY --from=extract /build/extracted/dependencies/ ./
COPY --from=extract /build/extracted/spring-boot-loader/ ./
COPY --from=extract /build/extracted/snapshot-dependencies/ ./
COPY --from=extract /build/extracted/application/ ./

ENV APP_VERSION=${APP_VERSION} \
    APP_COMMIT=${APP_COMMIT} \
    LOGGING_STRUCTURED_FORMAT_CONSOLE=ecs \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError -Djava.io.tmpdir=/tmp"

USER app
EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --start-interval=3s --retries=3 \
  CMD wget -qO- http://127.0.0.1:8080/actuator/health/liveness > /dev/null || exit 1

# exec form: Java is PID 1 and receives SIGTERM directly, for graceful shutdown.
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
