FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --chmod=0444 target/ticket-manager-*.jar /app/ticket-manager.jar
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/ticket-manager.jar"]
