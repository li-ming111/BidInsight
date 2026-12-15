FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
COPY bidguard-common/pom.xml bidguard-common/
COPY bidguard-auth/pom.xml bidguard-auth/
COPY bidguard-ai/pom.xml bidguard-ai/
COPY bidguard-business/pom.xml bidguard-business/
RUN mvn -q -B dependency:go-offline
COPY . .
RUN mvn -q -B -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /build/bidguard-business/target/bidguard-business-*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
