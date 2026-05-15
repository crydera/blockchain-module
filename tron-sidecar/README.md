# TRON Sidecar

Сайдкар-сервис для работы с TRON

## Запуск Gradle

```bash
./gradlew bootRun
```

## Запуск Docker

```bash
docker build -f blockchain-module/tron-sidecar/Dockerfile -t crydera-tron-sidecar .
```

Пример запуска:

```bash
docker run --rm -p 50051:50051 \
  -e TRON_DB_URL=jdbc:postgresql://host.docker.internal:5432/tron_sidecar \
  -e TRON_DB_USER=tron \
  -e TRON_DB_PASSWORD=tron \
  -e KAFKA_BOOTSTRAP=host.docker.internal:9092 \
  -e TRON_GRID_URL=https://nile.trongrid.io \
  -e TRON_GRID_API_KEY=<key> \
  # тестнет контракт
  -e TRON_USDT_CONTRACT=TXYZopYRdj2D9XRtbG411XZZ3kM5VkAeBf \
  crydera-tron-sidecar
```

gRPC `:50051`
