package dev.iconfigly.spring;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.iconfigly.client.IconfiglyClient;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.mock.env.MockEnvironment;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IconfiglyStarterTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private HttpServer server;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void postProcessorInjectsPropertySourceAndNormalizesKeys() throws Exception {
        AtomicInteger bundleRequests = new AtomicInteger();
        AtomicInteger deregisterRequests = new AtomicInteger();
        server = startMockApi(bundleRequests, deregisterRequests);

        MockEnvironment environment = new MockEnvironment()
                .withProperty("iconfigly.enabled", "true")
                .withProperty("iconfigly.api-url", baseUrl(server))
                .withProperty("iconfigly.token", "pat-spring")
                .withProperty("iconfigly.project", "payments")
                .withProperty("iconfigly.service", "checkout")
                .withProperty("iconfigly.environment", "prod")
                .withProperty("iconfigly.heartbeat-interval", "0s");

        IconfiglyEnvironmentPostProcessor postProcessor = new IconfiglyEnvironmentPostProcessor();
        postProcessor.postProcessEnvironment(environment, new SpringApplication(SampleApp.class));

        assertEquals("3", environment.getProperty("payment.retry-count"));
        assertEquals("3", environment.getProperty("PAYMENT_RETRY_COUNT"));
        assertEquals("16", environment.getProperty("db.pool.max"));
        assertEquals("db.prod.internal", environment.getProperty("primary-db.host"));
        assertNull(environment.getProperty("missing.key"));

        IconfiglyPropertySource source = (IconfiglyPropertySource) environment.getPropertySources()
                .get(IconfiglyPropertySource.PROPERTY_SOURCE_NAME);
        assertNotNull(source);
        source.getSource().close();
        assertEquals(1, bundleRequests.get());
        assertEquals(1, deregisterRequests.get());
    }

    @Test
    void postProcessorSkipsWhenDisabled() throws Exception {
        AtomicInteger bundleRequests = new AtomicInteger();
        AtomicInteger deregisterRequests = new AtomicInteger();
        server = startMockApi(bundleRequests, deregisterRequests);

        MockEnvironment environment = new MockEnvironment()
                .withProperty("iconfigly.enabled", "false")
                .withProperty("iconfigly.api-url", baseUrl(server));

        IconfiglyEnvironmentPostProcessor postProcessor = new IconfiglyEnvironmentPostProcessor();
        postProcessor.postProcessEnvironment(environment, new SpringApplication(SampleApp.class));

        assertFalse(environment.getPropertySources().contains(IconfiglyPropertySource.PROPERTY_SOURCE_NAME));
        assertEquals(0, bundleRequests.get());
    }

    @Test
    void bindsValueAndConfigurationPropertiesAndDeregistersOnContextClose() throws Exception {
        AtomicInteger bundleRequests = new AtomicInteger();
        AtomicInteger deregisterRequests = new AtomicInteger();
        server = startMockApi(bundleRequests, deregisterRequests);

        SpringApplication app = new SpringApplication(SampleApp.class);
        app.setWebApplicationType(WebApplicationType.NONE);

        try (ConfigurableApplicationContext context = app.run(
                "--iconfigly.api-url=" + baseUrl(server),
                "--iconfigly.token=pat-spring",
                "--iconfigly.project=payments",
                "--iconfigly.service=checkout",
                "--iconfigly.environment=prod",
                "--iconfigly.heartbeat-interval=0s"
        )) {
            SampleApp bean = context.getBean(SampleApp.class);
            PaymentSettings settings = context.getBean(PaymentSettings.class);
            IconfiglyClient client = context.getBean(IconfiglyClient.class);

            assertNotNull(client);
            assertEquals(16, bean.dbPoolMax);
            assertEquals(3, settings.getRetryCount());
            assertEquals(1, bundleRequests.get());
        }

        assertEquals(1, deregisterRequests.get());
    }

    @Test
    void autoConfigurationSkipsClientWhenDisabledOrIncomplete() {
        new ApplicationContextRunner()
                .withUserConfiguration(IconfiglyAutoConfiguration.class)
                .run(context -> assertTrue(context.getBeansOfType(IconfiglyClient.class).isEmpty()));

        new ApplicationContextRunner()
                .withUserConfiguration(IconfiglyAutoConfiguration.class)
                .withPropertyValues("iconfigly.enabled=false")
                .run(context -> assertTrue(context.getBeansOfType(IconfiglyClient.class).isEmpty()));
    }

    private HttpServer startMockApi(AtomicInteger bundleRequests, AtomicInteger deregisterRequests) throws IOException {
        HttpServer httpServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        httpServer.createContext("/", exchange -> {
            try {
                String path = exchange.getRequestURI().getPath();
                if ("/api/v1/runtime/bundle".equals(path)) {
                    bundleRequests.incrementAndGet();
                    writeJson(exchange, 200, Map.of(
                            "data", Map.ofEntries(
                                    Map.entry("service_id", "svc-1"),
                                    Map.entry("environment_id", "env-1"),
                                    Map.entry("project_slug", "payments"),
                                    Map.entry("service_slug", "checkout"),
                                    Map.entry("environment_slug", "prod"),
                                    Map.entry("etag", "etag-spring-1"),
                                    Map.entry("version_vector", Map.of(
                                            "config_version", 7,
                                            "resource_versions", Map.of("primary-db", 1),
                                            "secret_versions", Map.of()
                                    )),
                                    Map.entry("configs", Map.of("PAYMENT_RETRY_COUNT", 3, "DB_POOL_MAX", 16)),
                                    Map.entry("resources", Map.of("primary-db", Map.of("host", "db.prod.internal"))),
                                    Map.entry("secrets", Map.of()),
                                    Map.entry("flat_env", Map.of(
                                            "PAYMENT_RETRY_COUNT", "3",
                                            "DB_POOL_MAX", "16",
                                            "PRIMARY_DB_HOST", "db.prod.internal"
                                    )),
                                    Map.entry("generated_at", Instant.parse("2026-12-18T00:00:00Z").toString())
                            )
                    ));
                    return;
                }
                if ("/api/v1/telemetry/deregister".equals(path)) {
                    deregisterRequests.incrementAndGet();
                    exchange.sendResponseHeaders(204, -1);
                    exchange.close();
                    return;
                }
                exchange.sendResponseHeaders(404, -1);
                exchange.close();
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

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @EnableConfigurationProperties(PaymentSettings.class)
    static class SampleApp {
        @Value("${db.pool.max}")
        int dbPoolMax;
    }

    @ConfigurationProperties(prefix = "payment")
    static class PaymentSettings {
        private int retryCount;

        public int getRetryCount() {
            return retryCount;
        }

        public void setRetryCount(int retryCount) {
            this.retryCount = retryCount;
        }
    }
}
