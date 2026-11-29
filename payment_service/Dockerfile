# Stage 1: Build layered Spring Boot JAR & minimal custom JRE
FROM eclipse-temurin:21-jdk-alpine AS builder
WORKDIR /app

RUN apk add --no-cache binutils

COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw dependency:go-offline -B

COPY src/ src/
RUN ./mvnw package -Dmaven.test.skip=true -B \
    && java -Djarmode=tools -jar target/*.jar extract --layers --application-filename app.jar --destination /app/extracted

RUN { jdeps --ignore-missing-deps -q \
        --multi-release 21 \
        --recursive \
        --print-module-deps \
        --class-path '/app/extracted/dependencies/lib/*' \
        /app/extracted/application/app.jar || true; \
      printf '%s\n' "java.base,java.compiler,java.desktop,java.instrument,java.logging,java.management,java.naming,java.net.http,java.rmi,java.scripting,java.security.jgss,java.security.sasl,java.sql,java.transaction.xa,java.xml,jdk.crypto.cryptoki,jdk.crypto.ec,jdk.management,jdk.naming.dns,jdk.unsupported,jdk.zipfs"; } \
    | tr ',' '\n' | sed '/^$/d' | sort -u | tr '\n' ',' | sed 's/,$//' > /tmp/modules.txt \
    && jlink \
      --add-modules "$(cat /tmp/modules.txt)" \
      --strip-debug \
      --no-man-pages \
      --no-header-files \
      --compress=zip-6 \
      --output /opt/jre

# Stage 2: Minimal Alpine runtime with custom JRE & layered application
FROM alpine:3.21
WORKDIR /app

RUN apk add --no-cache ca-certificates \
    && addgroup -S app \
    && adduser -S app -G app

ENV JAVA_HOME=/opt/jre \
    PATH="/opt/jre/bin:${PATH}" \
    JAVA_OPTS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0 -Djava.security.egd=file:/dev/./urandom"

COPY --from=builder /opt/jre /opt/jre
COPY --from=builder --chown=app:app /app/extracted/dependencies/ ./
COPY --from=builder --chown=app:app /app/extracted/spring-boot-loader/ ./
COPY --from=builder --chown=app:app /app/extracted/snapshot-dependencies/ ./
COPY --from=builder --chown=app:app /app/extracted/application/ ./

USER app
EXPOSE 8080

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
