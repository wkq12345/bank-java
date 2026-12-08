FROM eclipse-temurin:27-jdk AS build
WORKDIR /app
COPY backend/pom.xml backend/mvnw ./
COPY backend/.mvn ./.mvn
COPY backend/src ./src
RUN sh ./mvnw -B -ntp -Dmaven.test.skip=true package

FROM eclipse-temurin:27-jre
WORKDIR /app
COPY --from=build /app/target/bank-java-backend-0.1.0-SNAPSHOT.jar ./bank-java.jar
USER 10001:10001
ENTRYPOINT ["java", "-jar", "/app/bank-java.jar"]
