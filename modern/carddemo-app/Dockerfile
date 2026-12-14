# syntax=docker/dockerfile:1

FROM maven:3.9-eclipse-temurin-21-alpine AS build
WORKDIR /workspace
COPY modern ./modern
RUN mvn -f modern/pom.xml -pl carddemo-app -am -DskipTests -B package

FROM eclipse-temurin:21-jre-alpine AS runtime
WORKDIR /app
RUN addgroup -S carddemo && adduser -S carddemo -G carddemo \
    && mkdir -p /var/carddemo/gdg \
    && chown -R carddemo:carddemo /app /var/carddemo
COPY --from=build /workspace/modern/carddemo-app/target/carddemo-app-*-exec.jar /app/carddemo-app.jar
USER carddemo
EXPOSE 8080
ENV SERVER_PORT=8080 \
    CARDDEMO_BATCH_GDG_BASE_DIR=/var/carddemo/gdg
ENTRYPOINT ["java", "-jar", "/app/carddemo-app.jar"]
