# Build from the repository root: docker build -f agent-service/Dockerfile .
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY . .
RUN mvn -B -q -pl agent-service package -am -DskipTests

FROM eclipse-temurin:21-jre
RUN useradd --system app
USER app
COPY --from=build /src/agent-service/target/agent-service-*.jar /app.jar
ENTRYPOINT ["java", "-jar", "/app.jar"]
