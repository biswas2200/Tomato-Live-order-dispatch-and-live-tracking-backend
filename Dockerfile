FROM eclipse-temurin:25-jdk AS build
WORKDIR /app
COPY .mvn .mvn
COPY mvnw pom.xml lombok.config ./
RUN ./mvnw -q -B dependency:go-offline
COPY src src
RUN ./mvnw -q -B -DskipTests package \
    && java -Djarmode=tools -jar target/tomato-live-backend-*.jar extract --destination out --application-filename app.jar

FROM eclipse-temurin:25-jre
WORKDIR /app
RUN useradd --system app
COPY --from=build /app/out ./
# Any profile but dev, so that a missing secret stops the start.
ENV SPRING_PROFILES_ACTIVE=prod
# Sized for a free host with 512 MB and a tenth of a CPU. On a larger one, set JAVA_OPTIONS.
ENV JAVA_OPTIONS="-Xms180m -Xmx180m -XX:TieredStopAtLevel=1 -XX:ReservedCodeCacheSize=64m -XX:MaxDirectMemorySize=16m -Xss512k"
# Starts once without a database and stores the loaded classes, which makes later starts faster.
# The values are placeholders and are not kept in the image.
RUN DATABASE_URL=jdbc:postgresql://none/none DATABASE_USERNAME=none DATABASE_PASSWORD=none \
    TOKEN_SECRET=placeholder-placeholder-placeholder HANDOVER_SECRET=placeholder-placeholder-placeholder \
    PAYMENT_WEBHOOK_SECRET=placeholder \
    java -XX:+UseSerialGC $JAVA_OPTIONS -XX:AOTCacheOutput=app.aot -Dspring.context.exit=onRefresh \
    -Dspring.flyway.enabled=false -Dspring.jpa.hibernate.ddl-auto=none -Dbackground.enabled=false \
    -Dspring.jpa.properties.hibernate.boot.allow_jdbc_metadata_access=false \
    -Dspring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect -jar app.jar
USER app
EXPOSE 8080
ENTRYPOINT ["sh", "-c", "exec java -XX:+UseSerialGC $JAVA_OPTIONS -XX:AOTCache=app.aot -jar app.jar"]
