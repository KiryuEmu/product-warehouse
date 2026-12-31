# syntax=docker/dockerfile:1

# ---------- build stage ----------
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build

# Resolve dependencies in a separate layer so source-only changes rebuild faster.
COPY backend/pom.xml ./pom.xml
RUN mvn -B -ntp -q dependency:go-offline

COPY backend/src ./src
RUN mvn -B -ntp -q -DskipTests package

# ---------- runtime stage ----------
FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S app && adduser -S -G app -h /app app \
    && mkdir -p /app/data/uploads \
    && chown -R app:app /app/data
WORKDIR /app

COPY --from=build --chown=app:app /build/target/product-warehouse-backend-0.22.0.jar /app/app.jar

USER app
EXPOSE 8080
ENV TZ=UTC
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-Duser.timezone=UTC", "-jar", "/app/app.jar"]
