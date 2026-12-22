# Tomato Live: Order Dispatch & Live Tracking Backend

Spring Boot backend for order dispatch and live delivery tracking.

## Stack

- Java 25
- Spring Boot 4.2.1 (Web MVC, Validation, Actuator)
- Maven (wrapper included)
- Lombok, DevTools

## Run locally

```bash
./mvnw spring-boot:run
```

The app starts on `http://localhost:8080` with the `dev` profile active by default.
Set `SERVER_PORT` to use a different port.

Health check:

```bash
curl http://localhost:8080/actuator/health
```

## Build & test

```bash
./mvnw clean verify          # compile + run tests
java -jar target/tomato-live-backend-0.0.1-SNAPSHOT.jar
```

## Project layout

```
src/main/java/com/tomatolive/backend   # application code
src/main/resources/application.yml     # shared config
src/main/resources/application-dev.yml # local dev overrides
```
