# The Java API. Build it from the project folder: docker build -f docker/backend/Dockerfile .

# Step 1: build the app with the full JDK.
FROM eclipse-temurin:25-jdk AS build
WORKDIR /build
COPY mvnw pom.xml ./
COPY .mvn .mvn
# The libraries are a separate layer, so a code change does not download them again.
RUN ./mvnw -B -ntp -q dependency:go-offline
COPY src/main src/main
# The frontend image has the pages.
RUN rm -r src/main/resources/static \
    && ./mvnw -B -ntp -q package -DskipTests \
    && java -Djarmode=tools -jar target/*.jar extract --layers --launcher --destination layers

# Step 2: only the Java runtime and the app.
FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=build /build/layers/dependencies/ ./
COPY --from=build /build/layers/spring-boot-loader/ ./
COPY --from=build /build/layers/snapshot-dependencies/ ./
COPY --from=build /build/layers/application/ ./
ENV SERVER_ADDRESS=0.0.0.0 \
    JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=70
# Not root.
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
