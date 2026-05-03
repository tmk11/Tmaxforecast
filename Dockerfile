# Bước 1: Build ứng dụng
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /app
COPY pom.xml .
COPY src ./src
# Build ra file .jar và bỏ qua unit test để tiết kiệm thời gian
RUN mvn clean package -DskipTests

# Bước 2: Chạy ứng dụng
FROM eclipse-temurin:25-jre-alpine
WORKDIR /app
COPY --from=build /app/target/demo-0.0.1-SNAPSHOT.jar app.jar

# Mở port 8080 (port mặc định của Spring Boot)
EXPOSE 8080

# Chạy file jar
ENTRYPOINT ["java", "-jar", "app.jar"]
