<div align="center">

# iconfigly-sdk-ja

**Official Java 21 client and Spring Boot 3.4 Starter SDK for iconfigly.**

[![Release](https://img.shields.io/badge/release-v1.0.2-A7F175?style=flat-square&labelColor=0e1318)](https://github.com/PathumSandeepa/iconfigly-sdk-ja/releases)
[![Java](https://img.shields.io/badge/Java-21_LTS-ED8B00?style=flat-square&logo=openjdk&logoColor=white&labelColor=0e1318)](https://openjdk.org/)
[![Spring Boot](https://img.shields.io/badge/Spring_Boot-3.4.3-6DB33F?style=flat-square&logo=springboot&logoColor=white&labelColor=0e1318)](https://spring.io/projects/spring-boot)
[![Maven](https://img.shields.io/badge/Maven-multi--module-C71A36?style=flat-square&logo=apachemaven&logoColor=white&labelColor=0e1318)](https://maven.apache.org/)
[![License: MIT](https://img.shields.io/badge/license-MIT-white?style=flat-square&labelColor=0e1318)](https://opensource.org/licenses/MIT)

[Live Docs](https://pathumsandeepa.github.io/iconfigly-docs/docs#polyglot-sdks) | [Backend API](https://github.com/PathumSandeepa/iconfigly-api) | [Releases](https://github.com/PathumSandeepa/iconfigly-sdk-ja/releases)

</div>

---

## What It Does

`iconfigly-sdk-ja` connects Java 21 and Spring Boot 3.4 applications to **iconfigly** so services receive approved configs, bound resource metadata, and resolved secrets automatically while reporting live instance health back to the control plane.

- **Pure Java 21 client (`iconfigly-client`)**: Uses `java.net.http.HttpClient` and `AtomicReference<RuntimeBundle>` to fetch the bundle on startup, serve thread-safe typed lookups (`getString`, `getInt`, `getLong`, `getDouble`, `getBoolean`, `getJson`, `getSecret`, `getResource`), and refresh using conditional `If-None-Match` ETags (`304 Not Modified`).
- **Spring Boot 3.4 starter (`iconfigly-spring-boot-starter`)**: Registers `IconfiglyEnvironmentPostProcessor` so the bundle loads into Spring's `Environment` before beans initialize. It normalizes dot and kebab-case property names (such as `payment.retry-count`) to `UPPER_SNAKE_CASE` (`PAYMENT_RETRY_COUNT`), allowing `@Value` and `@ConfigurationProperties` to bind without custom lookup code.
- **Heartbeat scheduling & callbacks**: Runs a daemon `HeartbeatScheduler` that reports active version vectors to `iconfigly-api`, triggers `onDriftDetected` and `onBundleUpdate` callbacks, and refreshes automatically when `reloadRequired` is returned.
- **Automatic deregistration**: Implements `Closeable` and registers a JVM shutdown hook by default so exiting services call `POST /api/v1/telemetry/deregister` cleanly.

---

## Modules

| Artifact | Coordinates | Role |
| :--- | :--- | :--- |
| **`iconfigly-client`** | `dev.iconfigly:iconfigly-client:1.0.0` | Core Java 21 client using `HttpClient`, `AtomicReference<RuntimeBundle>`, Jackson, and `HeartbeatScheduler`. |
| **`iconfigly-spring-boot-starter`** | `dev.iconfigly:iconfigly-spring-boot-starter:1.0.0` | Spring Boot 3.4 auto-configuration registering `IconfiglyEnvironmentPostProcessor` and `IconfiglyPropertySource`. |

---

## Quick Start: Spring Boot 3.4 Starter

```xml
<dependency>
    <groupId>dev.iconfigly</groupId>
    <artifactId>iconfigly-spring-boot-starter</artifactId>
    <version>1.0.0</version>
</dependency>
```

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

### Properties Reference (`iconfigly.*`)

| Property | Default | Description |
| :--- | :--- | :--- |
| `iconfigly.enabled` | `true` | Enable/disable auto-configuration |
| `iconfigly.api-url` | (none) | iconfigly API base URL |
| `iconfigly.token` | (none) | Personal Access Token (`icfg_pat_...`) |
| `iconfigly.project` | (none) | Project slug |
| `iconfigly.service` | (none) | Service slug |
| `iconfigly.environment` | (none) | Environment slug (`dev`, `qa`, `uat`, `prod`) |
| `iconfigly.resolve-secrets` | `true` | Resolve OpenBao KV v2 secrets |
| `iconfigly.instance-id` | random UUID | Optional instance identifier |
| `iconfigly.hostname` | local host | Reported hostname |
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

---

## Build & Test

Requires **Java `21` LTS** and **Maven `3.9+`**:

```bash
mvn -B verify
```

Via Docker Compose (from `iconfigly-infra`):

```bash
docker compose --profile tools run --rm sdk-test
```

---

## Repository Structure

```text
pom.xml                         # Parent POM (Java 21, Jackson 2.18.2, JUnit 5.11.4, Boot 3.4.3)
iconfigly-client/               # Pure Java 21 client module
iconfigly-spring-boot-starter/  # Spring Boot 3.4 starter & EnvironmentPostProcessor
.github/workflows/release.yml   # Maven verify & GitHub Release workflow
```

---

## Ecosystem

| Repository | Role |
| :--- | :--- |
| [**iconfigly-sdk-ja**](https://github.com/PathumSandeepa/iconfigly-sdk-ja) | Java 21 & Spring Boot 3.4 Starter SDK (this repo) |
| [iconfigly-sdk-js](https://github.com/PathumSandeepa/iconfigly-sdk-js) | Zero-dependency Node.js / TypeScript SDK (`@iconfigly/sdk`) |
| [iconfigly-sdk-go](https://github.com/PathumSandeepa/iconfigly-sdk-go) | Zero-dependency Go SDK (`atomic.Pointer` snapshots) |
| [iconfigly-cli](https://github.com/PathumSandeepa/iconfigly-cli) | Cross-platform Go CLI (`iconfigly run` zero-disk injection) |
| [iconfigly-api](https://github.com/PathumSandeepa/iconfigly-api) | Go 1.27 modular monolith control-plane API |
| [iconfigly-web](https://github.com/PathumSandeepa/iconfigly-web) | Next.js 16 web console |
| [iconfigly-infra](https://github.com/PathumSandeepa/iconfigly-infra) | Docker Compose stack & tool runners |
| [iconfigly-docs](https://github.com/PathumSandeepa/iconfigly-docs) | Marketing site, docs & engineering blueprints |
| [iconfigly-operator](https://github.com/PathumSandeepa/iconfigly-operator) | Kubernetes Operator for `ServiceConfigBinding` CRDs |

---

## License

MIT License.
