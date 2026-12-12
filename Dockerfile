# 1) Build the React app
FROM node:22-alpine AS web
WORKDIR /web
COPY frontend/package*.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

# 2) Build the Spring Boot jar with the React build bundled as static files
FROM maven:3.9-eclipse-temurin-21 AS api
WORKDIR /app
COPY backend/pom.xml ./
RUN mvn -q -B dependency:go-offline
COPY backend/src ./src
COPY --from=web /web/dist ./src/main/resources/static
RUN mvn -q -B package -DskipTests

# 3) Run it
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=api /app/target/listily.jar ./listily.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/listily.jar"]
