FROM eclipse-temurin:25-jdk-noble AS build
WORKDIR /workspace
COPY gradlew ./
COPY gradle/wrapper/ ./gradle/wrapper/
COPY backend/ ./backend/
RUN chmod +x gradlew && ./gradlew -p backend bootJar --no-daemon

FROM eclipse-temurin:25-jre-noble
WORKDIR /app
COPY --from=build /workspace/backend/build/libs/mpaz-backend-*.jar ./mpaz.jar
USER 10001:10001
ENV SERVER_ADDRESS=0.0.0.0 SERVER_PORT=10000
EXPOSE 10000
ENTRYPOINT ["java", "-jar", "/app/mpaz.jar"]
