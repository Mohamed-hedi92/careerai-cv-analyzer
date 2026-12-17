# Backend image: build with the Maven wrapper, run on a slim JRE.
# Build:  docker build -t careerai-backend .

# ---- build stage ----
FROM eclipse-temurin:17-jdk AS build
WORKDIR /app

# Dependencies first, so they stay cached while only the code changes.
COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN chmod +x mvnw && ./mvnw -B -q dependency:go-offline

COPY src src
# Tests run in CI (Backend CI); the image build only packages.
RUN ./mvnw -B -q -DskipTests package && cp target/*.jar app.jar

# ---- runtime stage ----
FROM eclipse-temurin:17-jre
WORKDIR /app

# Do not run as root.
RUN useradd --system --uid 1001 careerai
USER careerai

COPY --from=build /app/app.jar app.jar

# Secrets (LLM_API_KEY, DB_PASSWORD) come from the environment at runtime,
# never from the image.
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
