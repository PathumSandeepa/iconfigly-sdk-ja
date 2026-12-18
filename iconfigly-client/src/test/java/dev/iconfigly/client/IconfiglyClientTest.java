package dev.iconfigly.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IconfiglyClientTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private HttpServer server;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void loadsBundleAndReadsTypedValues() throws Exception {
        AtomicReference<String> authHeader = new AtomicReference<>();
        server = startServer(exchange -> {
            if ("/api/v1/runtime/bundle".equals(exchange.getRequestURI().getPath())) {
                authHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
                Map<String, Object> bundle = Map.of(
                        "data", Map.ofEntries(
                                Map.entry("service_id", "svc-1"),
                                Map.entry("environment_id", "env-1"),
                                Map.entry("project_slug", "payments"),
                                Map.entry("service_slug", "checkout"),
                                Map.entry("environment_slug", "prod"),
                                Map.entry("etag", "etag-v1"),
                                Map.entry("version_vector", Map.of(
                                        "config_version", 4,
                                        "resource_versions", Map.of("primary-db", 2),
                                        "secret_versions", Map.of("STRIPE_KEY", 3)
                                )),
                                Map.entry("configs", Map.of(
                                        "FEATURE_CHECKOUT", "true",
                                        "RETRY_LIMIT", 5,
                                        "RATE_FACTOR", 1.25,
                                        "METADATA", "{\"region\":\"us-east-1\"}"
                                )),
                                Map.entry("resources", Map.of(
                                        "primary-db", Map.of("host", "db.internal", "port", 5432)
                                )),
                                Map.entry("secrets", Map.of("STRIPE_KEY", "sk_live_123")),
                                Map.entry("flat_env", Map.of("PRIMARY_DB_HOST", "db.internal")),
                                Map.entry("generated_at", Instant.parse("2026-12-18T00:00:00Z").toString())
                        )
                );
                writeJson(exchange, 200, bundle);
                return;
            }
            if ("/api/v1/telemetry/deregister".equals(exchange.getRequestURI().getPath())) {
                exchange.sendResponseHeaders(204, -1);
                exchange.close();
                return;
            }
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
        });

        IconfiglyOptions options = IconfiglyOptions.builder()
                .apiUrl(baseUrl(server))
                .token("pat-secret")
                .project("payments")
                .service("checkout")
                .environment("prod")
                .heartbeatInterval(Duration.ZERO)
                .build();

        try (IconfiglyClient client = new IconfiglyClient(options)) {
            assertEquals("Bearer pat-secret", authHeader.get());
            assertEquals("true", client.getString("FEATURE_CHECKOUT").orElseThrow());
            assertTrue(client.getBoolean("FEATURE_CHECKOUT", false));
            assertEquals(5, client.getInt("RETRY_LIMIT", 0));
            assertEquals(1.25d, client.getDouble("RATE_FACTOR", 0.0d));
            assertEquals("db.internal", client.getString("PRIMARY_DB_HOST").orElseThrow());
            assertEquals("sk_live_123", client.getSecret("STRIPE_KEY").orElseThrow());
            assertEquals(5432, client.getResource("primary-db").orElseThrow().get("port"));

            MetadataSample meta = client.getJson("METADATA", MetadataSample.class).orElseThrow();
            assertEquals("us-east-1", meta.region());
        }
    }

    @Test
    void refreshHandlesNotModifiedAndReloadAndDeregistersOnClose() throws Exception {
        AtomicInteger bundleRequests = new AtomicInteger();
        AtomicReference<String> seenIfNoneMatch = new AtomicReference<>();
        AtomicBoolean deregistered = new AtomicBoolean(false);
        List<String> updatedEtags = new CopyOnWriteArrayList<>();
        List<String> driftedStatuses = new CopyOnWriteArrayList<>();

        server = startServer(exchange -> {
            String path = exchange.getRequestURI().getPath();
            if ("/api/v1/runtime/bundle".equals(path)) {
                int call = bundleRequests.incrementAndGet();
                String ifNoneMatch = exchange.getRequestHeaders().getFirst("If-None-Match");
                if (call == 1) {
                    writeJson(exchange, 200, bundlePayload("etag-1", 1, "initial"));
                    return;
                }
                seenIfNoneMatch.set(ifNoneMatch);
                if (call == 2) {
                    exchange.sendResponseHeaders(304, -1);
                    exchange.close();
                    return;
                }
                writeJson(exchange, 200, bundlePayload("etag-2", 2, "updated"));
                return;
            }
            if ("/api/v1/telemetry/heartbeat".equals(path)) {
                Map<?, ?> body = objectMapper.readValue(exchange.getRequestBody(), Map.class);
                assertEquals("SDK_JAVA", body.get("client_type"));
                writeJson(exchange, 200, Map.of(
                        "data", Map.of(
                                "instance_id", body.get("instance_id"),
                                "drift_status", "DRIFTED",
                                "drift_reasons", List.of(Map.of(
                                        "type", "CONFIG",
                                        "target", "APP_MODE",
                                        "expected", "2",
                                        "actual", "1"
                                )),
                                "latest_etag", "etag-2",
                                "reload_required", true
                        )
                ));
                return;
            }
            if ("/api/v1/telemetry/deregister".equals(path)) {
                deregistered.set(true);
                exchange.sendResponseHeaders(204, -1);
                exchange.close();
                return;
            }
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
        });

        IconfiglyOptions options = IconfiglyOptions.builder()
                .apiUrl(baseUrl(server))
                .token("pat-token")
                .project("payments")
                .service("checkout")
                .environment("staging")
                .heartbeatInterval(Duration.ZERO)
                .onBundleUpdate(bundle -> updatedEtags.add(bundle.etag()))
                .onDriftDetected(hb -> driftedStatuses.add(hb.driftStatus()))
                .build();

        IconfiglyClient client = new IconfiglyClient(options);
        assertEquals("initial", client.getString("APP_MODE").orElseThrow());

        assertFalse(client.refresh());
        assertEquals("\"etag-1\"", seenIfNoneMatch.get());

        HeartbeatResponse hb = client.sendHeartbeat();
        assertNotNull(hb);
        assertTrue(hb.reloadRequired());
        assertEquals("updated", client.getString("APP_MODE").orElseThrow());
        assertEquals(List.of("etag-2"), updatedEtags);
        assertEquals(List.of("DRIFTED"), driftedStatuses);

        client.close();
        assertTrue(deregistered.get());
    }

    @Test
    void throwsRfc9457ExceptionOnUnauthorized() throws Exception {
        server = startServer(exchange -> writeJson(exchange, 401, Map.of(
                "title", "Unauthorized",
                "status", 401,
                "detail", "PAT token expired"
        )));

        IconfiglyOptions options = IconfiglyOptions.builder()
                .apiUrl(baseUrl(server))
                .token("expired-token")
                .project("payments")
                .service("checkout")
                .environment("prod")
                .heartbeatInterval(Duration.ZERO)
                .build();

        IconfiglyException ex = assertThrows(IconfiglyException.class, () -> new IconfiglyClient(options));
        assertEquals(401, ex.statusCode());
        assertEquals("PAT token expired", ex.getMessage());
    }

    @Test
    void computesJitterWithinFifteenPercentBounds() {
        Duration base = Duration.ofSeconds(30);
        long minAllowed = Math.round(30_000L * 0.85d);
        long maxAllowed = Math.round(30_000L * 1.15d);
        for (int i = 0; i < 200; i++) {
            long delay = HeartbeatScheduler.computeJitteredDelayMillis(base);
            assertTrue(delay >= minAllowed && delay <= maxAllowed, "Delay out of bounds: " + delay);
        }
    }

    private Map<String, Object> bundlePayload(String etag, int configVersion, String mode) {
        return Map.of(
                "data", Map.ofEntries(
                        Map.entry("service_id", "svc-1"),
                        Map.entry("environment_id", "env-1"),
                        Map.entry("project_slug", "payments"),
                        Map.entry("service_slug", "checkout"),
                        Map.entry("environment_slug", "staging"),
                        Map.entry("etag", etag),
                        Map.entry("version_vector", Map.of(
                                "config_version", configVersion,
                                "resource_versions", Map.of(),
                                "secret_versions", Map.of()
                        )),
                        Map.entry("configs", Map.of("APP_MODE", mode)),
                        Map.entry("resources", Map.of()),
                        Map.entry("secrets", Map.of()),
                        Map.entry("flat_env", Map.of("APP_MODE", mode)),
                        Map.entry("generated_at", Instant.parse("2026-12-18T00:00:00Z").toString())
                )
        );
    }

    private HttpServer startServer(ExchangeHandler handler) throws IOException {
        HttpServer httpServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        httpServer.createContext("/", exchange -> {
            try {
                handler.handle(exchange);
            } catch (Exception ex) {
                exchange.sendResponseHeaders(500, -1);
                exchange.close();
            }
        });
        httpServer.start();
        return httpServer;
    }

    private void writeJson(HttpExchange exchange, int status, Object body) throws IOException {
        byte[] bytes = objectMapper.writeValueAsBytes(body);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static String baseUrl(HttpServer httpServer) {
        return "http://127.0.0.1:" + httpServer.getAddress().getPort();
    }

    @FunctionalInterface
    private interface ExchangeHandler {
        void handle(HttpExchange exchange) throws Exception;
    }

    public record MetadataSample(String region) {
    }
}
