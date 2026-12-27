# Stage 1: build the Angular UI
FROM node:22-alpine AS ui
WORKDIR /ui
COPY web/ .
RUN npm ci && npm run build

# Stage 2: build the Spring Boot jar with the UI bundled as static files.
# Tests are not run here: they need Docker (Testcontainers). Run `mvn verify` on the host instead.
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src src
COPY --from=ui /ui/dist/desk/browser src/main/resources/static
RUN mvn -B -q package -DskipTests

# Stage 3: small runtime image, non-root user
FROM eclipse-temurin:21-jre
COPY --from=build /app/target/finledger.jar /app.jar
USER 10001
EXPOSE 8080
CMD ["java", "-Xmx384m", "-jar", "/app.jar"]
