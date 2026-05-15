
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace

COPY blockchain-module/tron-sidecar/gradlew blockchain-module/tron-sidecar/gradlew
COPY blockchain-module/tron-sidecar/gradle blockchain-module/tron-sidecar/gradle
COPY blockchain-module/tron-sidecar/build.gradle blockchain-module/tron-sidecar/settings.gradle blockchain-module/tron-sidecar/

COPY infra/proto infra/proto

RUN chmod +x blockchain-module/tron-sidecar/gradlew \
 && cd blockchain-module/tron-sidecar \
 && ./gradlew --no-daemon dependencies > /dev/null 2>&1 || true

COPY blockchain-module/tron-sidecar/src blockchain-module/tron-sidecar/src

RUN cd blockchain-module/tron-sidecar && ./gradlew --no-daemon bootJar -x test

FROM eclipse-temurin:21-jre AS runtime
WORKDIR /app

COPY --from=build /workspace/blockchain-module/tron-sidecar/build/libs/tron-sidecar.jar app.jar

EXPOSE 8089 50051
ENTRYPOINT ["java","-jar","/app/app.jar"]
