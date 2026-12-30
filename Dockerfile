# ---------- Stage 1: build the jar with Maven ----------
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
# Copy pom.xml first: dependencies are downloaded in their own layer and cached until pom.xml changes.
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B package -DskipTests

# ---------- Stage 2: small runtime image (JRE only, no Maven, no source code) ----------
FROM eclipse-temurin:21-jre
WORKDIR /app
# Run as a non-root user: if the app is compromised, the attacker is not root in the container.
RUN groupadd --system app && useradd --system --gid app app
COPY --from=build /build/target/fintech-*.jar app.jar
USER app
EXPOSE 8080
# Use up to 75% of the container's memory limit for the heap.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-Duser.timezone=UTC", "-jar", "/app/app.jar"]
