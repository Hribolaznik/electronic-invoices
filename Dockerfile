# Build
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B package -DskipTests

# Run
FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --system --uid 10001 eroute && mkdir -p /app/data && chown eroute /app/data
COPY --from=build /src/target/eroute-prototype-*.jar /app/app.jar
USER eroute
EXPOSE 8080
ENV EROUTE_STORAGE_PAYLOAD_DIR=/app/data/payloads
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
