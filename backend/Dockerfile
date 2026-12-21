FROM maven:3.10-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml ./

RUN mvn -B dependency:go-offline

COPY src ./src
RUN mvn -B package -DskipTests

FROM eclipse-temurin:21-jre
RUN apt-get update \
    && apt-get install -y --no-install-recommends --only-upgrade \
       libc-bin libc-gconv-modules-extra libc6 locales \
    && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
