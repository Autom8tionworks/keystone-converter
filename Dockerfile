# ---- build stage: compile the fat jar (Maven pulls MPXJ + deps here) ----
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
# warm the dependency cache (optional; speeds rebuilds)
RUN mvn -q -B dependency:go-offline || true
COPY src ./src
RUN mvn -q -B -DskipTests package

# ---- run stage: small JRE image running the jar ----
FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /app/target/converter.jar /app/converter.jar
# Render/Railway/Cloud Run inject PORT; default to 8080 locally
ENV PORT=8080
EXPOSE 8080
CMD ["java", "-jar", "/app/converter.jar"]
