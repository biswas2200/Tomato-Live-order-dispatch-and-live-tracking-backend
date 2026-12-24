FROM eclipse-temurin:25-jdk AS build
WORKDIR /app
COPY .mvn .mvn
COPY mvnw pom.xml lombok.config ./
RUN ./mvnw -q -B dependency:go-offline
COPY src src
RUN ./mvnw -q -B -DskipTests package && cp target/tomato-live-backend-*.jar app.jar

FROM eclipse-temurin:25-jre
WORKDIR /app
RUN useradd --system app
COPY --from=build /app/app.jar app.jar
USER app
# Any profile but dev, so that a missing secret stops the start.
ENV SPRING_PROFILES_ACTIVE=prod
EXPOSE 8080
# Leaves room for the memory Java uses outside its heap, also with 512 MB in total.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=50", "-XX:+UseSerialGC", "-jar", "app.jar"]
