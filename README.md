# Payment Gateway

Spring Boot API that lets a merchant process a card payment through a (simulated) bank and retrieve it later.

## Run
```bash
docker-compose up       # to start the bank simulator
./gradlew bootRun       # to start the gateway in a second terminal
./gradlew clean test    # to run the tests
```
- Swagger: http://localhost:8090/swagger-ui/index.html
- Health: http://localhost:8090/actuator/health
- Metrics: http://localhost:8090/actuator/prometheus

## API
| Endpoint | Notes |
|---|---|
| `POST /payment` | Requires `Idempotency-Key` header |
| `GET /payment/{id}` | Returns the stored payment if it exists |

| Status | Meaning |
|---|---|
| `201` | Bank responded: `Authorized` or `Declined` |
| `400` | `Rejected`: invalid request, never sent to the bank |
| `404` | Payment not found |
| `409` | Idempotency key already used (completed or still in progress) |
| `502` / `503` / `504` | Bank bad response / unavailable / timed out |

## Key decisions
- **Fail fast:** we validate requests coming in and if the POST requests contain idempotency-key
- **Idempotency:** atomic `putIfAbsent` on a Caffeine cache with 30s TTL before calling the bank, so concurrent duplicates can't double-charge. Duplicates get `409` with the original payment ID. I have implemented a safety measure where the key is released on failure so the client can retry.
- **Card data:** the card number is never stored or logged, we only store the last 4 digits. You will notice I have removed the provided toString to avoid accidentally logging the card number or the last four digits
- **Amounts** are integers and decimals are rejected.


## Trade-offs
- I chose to implement an in-memory storage, which means that if I restart my local app it will lose all the payment information, however for the scope of this exercise it's sufficient.
- I configured the TTL to 30 seconds to cover only quick retries. We can increase it to however we want. 
- After a `504` the bank may have charged the card, so a retry could double-charge. The fix would be to query the bank for the status, which the simulator doesn't support.

## Observability
- `http_server_requests_seconds`: latency and throughput per endpoint.
- `bank_authorize_duration_seconds`: bank latency (histogram for p95/p99).
- `payments_processed_total{status}`: authorized vs declined.

## Tests
- Unit tests for basic flow
- Mock tests for status codes
- One simple concurrency test

## Next steps (how I have envisioned it)
- Instead of the PaymentsRepository we can implement a DB, that way we can scale our app up safely, app restarts won't lose data
- Instead of the IdempotencyRepository, we can implement an external cache and have the recent transaction idempotency map live there
- Merchant auth and secured actuator endpoints.
- Alerting based on the app health, metrics, p99s
- More detailed tests (integration, load, end-to-end)

