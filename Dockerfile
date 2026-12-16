FROM eclipse-temurin:17-jdk-jammy
WORKDIR /build/mod
COPY . .
RUN ./gradlew --no-daemon build
CMD ["./gradlew", "--no-daemon", "runGameTestServer"]
