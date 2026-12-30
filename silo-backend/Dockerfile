# Stage 1: Build executable Spring Boot JAR
FROM eclipse-temurin:21-jdk-alpine AS build

WORKDIR /app

# Copy Maven wrapper and POM first for dependency layer caching
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw dependency:go-offline -B

# Copy application source and package (tests run in CI)
COPY src/ src/
RUN ./mvnw package -DskipTests -B

# Stage 2: Lean JRE runtime
FROM eclipse-temurin:21-jre-alpine AS runtime

WORKDIR /app

# Create non-root user and group
RUN addgroup -S silo && adduser -S -G silo silo

# Copy only the packaged Spring Boot executable JAR (*.jar excludes *.jar.original)
COPY --from=build --chown=silo:silo /app/target/*.jar /app/app.jar

USER silo:silo

EXPOSE 8080

# Container-aware JVM defaults tuned for Render 512 MB RAM containers
ENV JAVA_OPTS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=70.0 -XX:MaxMetaspaceSize=128m -Djava.security.egd=file:/dev/./urandom"

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
