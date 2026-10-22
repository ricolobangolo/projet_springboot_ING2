# syntax=docker/dockerfile:1

# Image generique pour les six microservices.
# Le module Maven est choisi au build :
#   docker build --build-arg MODULE=philosopher-service -t dining/philosopher-service .
ARG MODULE=philosopher-service

FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY . .
RUN mvn -B -ntp -q -pl ${MODULE} -am -DskipTests package

FROM eclipse-temurin:21-jre
ARG MODULE
WORKDIR /app
COPY --from=build /workspace/${MODULE}/target/${MODULE}-1.0.0.jar app.jar

# Le port interne depend du service (8090 pour les philosophes, 8081-8084 pour les autres).
# Il est expose a titre indicatif ; Kubernetes et Compose utilisent la configuration Spring.
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-XX:+ExitOnOutOfMemoryError", "-jar", "/app/app.jar"]
