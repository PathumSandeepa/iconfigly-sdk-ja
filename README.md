# iconfigly-sdk-ja

Official **Java 21** client and **Spring Boot 3.4 Starter** SDK for **iconfigly** — load atomic runtime configuration bundles with conditional HTTP `ETag` (`304 Not Modified`), report jittered instance heartbeats with automatic JVM shutdown deregistration, and bind properties directly into Spring's `Environment`.

---

## Modules

| Artifact | Coordinates | Description |
| :--- | :--- | :--- |
| **`iconfigly-client`** | `dev.iconfigly:iconfigly-client:1.0.0` | Core Java 21 client using `java.net.http.HttpClient`, `AtomicReference<RuntimeBundle>`, Jackson, and `HeartbeatScheduler`. |
| **`iconfigly-spring-boot-starter`** | `dev.iconfigly:iconfigly-spring-boot-starter:1.0.0` | Spring Boot 3.4 starter registering `IconfiglyEnvironmentPostProcessor`, `IconfiglyPropertySource`, and `IconfiglyAutoConfiguration`. |

---

## Requirements

- **Java**: `21` LTS
- **Maven**: `3.9+`
- **Spring Boot** (starter module): `3.4.3`

---

## Quick Start: Spring Boot 3.4 Starter

Add the dependency:

```xml
<dependency>
    <groupId>dev.iconfigly</groupId>
    <artifactId>iconfigly-spring-boot-starter</artifactId>
    <version>1.0.0</version>
</dependency>
```

Configure `application.yml`:

```yaml
iconfigly:
  enabled: true
  api-url: http://localhost:8080
  token: ${ICONFIGLY_TOKEN}
  project: core-banking
  service: payment-service
  environment: uat
  resolve-secrets: true
  deployment-version: 2.8.4
  heartbeat-interval: 30s
  request-timeout: 10s
```

`IconfiglyEnvironmentPostProcessor` loads the runtime bundle before Spring beans initialize and adds `IconfiglyPropertySource` to the `Environment`, normalizing dot/kebab-case names (e.g. `payment.retry-count`) to `UPPER_SNAKE_CASE` (`PAYMENT_RETRY_COUNT`) so `@Value` and `@ConfigurationProperties` bind automatically.

### Spring Boot Properties (`iconfigly.*`)

| Property | Default | Description |
| :--- | :--- | :--- |
| `iconfigly.enabled` | `true` | Enable or disable auto-configuration |
| `iconfigly.api-url` | — | iconfigly API base URL |
| `iconfigly.token` | — | Personal Access Token (`icfg_pat_...`) |
| `iconfigly.project` | — | Project slug |
| `iconfigly.service` | — | Service slug |
| `iconfigly.environment` | — | Environment slug (`dev`, `qa`, `uat`, `prod`) |
| `iconfigly.resolve-secrets` | `true` | Resolve attached KV v2 secrets from OpenBao |
| `iconfigly.instance-id` | random UUID | Optional instance identifier |
| `iconfigly.hostname` | local hostname | Reported hostname |
| `iconfigly.deployment-version` | `""` | Application version / Git SHA |
| `iconfigly.heartbeat-interval` | `30s` | Heartbeat interval |
| `iconfigly.request-timeout` | `10s` | HTTP connect & request timeout |

---

## Quick Start: Pure Java 21 Client

```xml
<dependency>
    <groupId>dev.iconfigly</groupId>
    <artifactId>iconfigly-client</artifactId>
    <version>1.0.0</version>
</dependency>
```

```java
import dev.iconfigly.client.IconfiglyClient;
import dev.iconfigly.client.IconfiglyOptions;
import java.time.Duration;

IconfiglyOptions options = IconfiglyOptions.builder()
        .apiUrl("http://localhost:8080")
        .token(System.getenv("ICONFIGLY_TOKEN"))
        .project("core-banking")
        .service("payment-service")
        .environment("uat")
        .resolveSecrets(true)
        .deploymentVersion("2.8.4")
        .heartbeatInterval(Duration.ofSeconds(30))
        .requestTimeout(Duration.ofSeconds(10))
        .onBundleUpdate(bundle -> System.out.println("Updated ETag: " + bundle.etag()))
        .onDriftDetected(hb -> System.out.println("Drift detected: " + hb.driftReasons()))
        .onError(Throwable::printStackTrace)
        .build();

try (IconfiglyClient client = new IconfiglyClient(options)) {
    String logLevel = client.getString("LOG_LEVEL", "info");
    int retries = client.getInt("PAYMENT_RETRY_COUNT", 3);
    boolean enabled = client.getBoolean("ENABLE_INSTANT_REFUNDS", false);
    String dbPassword = client.getSecret("DB_PASSWORD").orElse("");
}
```

`IconfiglyClient` implements `Closeable` and registers a JVM shutdown hook by default (`shutdownHookEnabled(true)`) to stop the scheduler and call `POST /api/v1/telemetry/deregister`.

---

## Build & Test

```bash
mvn -B verify
```

Or run inside Docker from `iconfigly-infra`:

```bash
docker compose --profile tools run --rm sdk-test
```

---

## Repository Structure

```text
pom.xml                                  # Parent Maven POM (Java 21, Jackson 2.18, JUnit 5, Spring Boot 3.4.3)
iconfigly-client/                        # Pure Java 21 client module
iconfigly-spring-boot-starter/           # Spring Boot 3.4 AutoConfiguration & EnvironmentPostProcessor
.github/workflows/release.yml            # CI verification & GitHub Release workflow
```

---

## License

MIT License.
