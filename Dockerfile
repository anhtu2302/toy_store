FROM maven:3.9.9-eclipse-temurin-21-alpine AS build
WORKDIR /workspace
COPY pom.xml .
COPY src ./src
RUN mvn -B -DskipTests package

FROM eclipse-temurin:21-jre-alpine
VOLUME /tmp /app/uploads
COPY --from=build /workspace/target/toystore-1.0.0.jar /app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-Xmx512m", "-Duser.timezone=Asia/Ho_Chi_Minh", "-Djava.security.egd=file:/dev/./urandom", "-jar", "/app.jar"]
