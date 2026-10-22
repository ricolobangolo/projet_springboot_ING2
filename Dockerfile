# syntax=docker/dockerfile:1

# Image generique pour les cinq microservices executables.
# Le module Maven et le port HTTP sont choisis au build :
#   docker build --build-arg MODULE=philosopher-service --build-arg PORT=8090 \
#                -t dining/philosopher-service:1.0.0 .
#
# Les ARG declares avant le premier FROM ne sont pas visibles dans les etapes :
# ils doivent etre re-declares dans chaque stage qui les utilise.
ARG MODULE=philosopher-service
ARG PORT=8080

FROM maven:3.9.9-eclipse-temurin-21 AS build
ARG MODULE
WORKDIR /workspace
COPY . .
RUN mvn -B -ntp -q -pl "${MODULE}" -am -DskipTests package

FROM eclipse-temurin:21-jre
ARG MODULE
ARG PORT
WORKDIR /app
COPY --from=build /workspace/${MODULE}/target/${MODULE}-1.0.0.jar app.jar

# Port informatif : Compose et Kubernetes publient le port configure par Spring.
EXPOSE ${PORT}
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-XX:+ExitOnOutOfMemoryError", "-jar", "/app/app.jar"]
