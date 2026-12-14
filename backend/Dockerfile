FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./

RUN attempt=1; \
    until ./mvnw dependency:go-offline -B; do \
      if [ "$attempt" -ge 3 ]; then \
        echo "Maven dependency resolution failed after 3 attempts." >&2; \
        exit 1; \
      fi; \
      attempt=$((attempt + 1)); \
      sleep 2; \
    done

COPY src ./src
RUN ./mvnw package -DskipTests -B

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]