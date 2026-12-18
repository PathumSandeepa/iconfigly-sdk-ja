package dev.iconfigly.client;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.io.Closeable;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

public final class IconfiglyClient implements Closeable {

    private static final String CLIENT_TYPE = "SDK_JAVA";
    private static final String HEADER_AUTHORIZATION = "Authorization";
    private static final String HEADER_IF_NONE_MATCH = "If-None-Match";
    private static final String HEADER_CONTENT_TYPE = "Content-Type";
    private static final String HEADER_ACCEPT = "Accept";
    private static final String MEDIA_TYPE_JSON = "application/json";

    private final IconfiglyOptions options;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final AtomicReference<RuntimeBundle> bundleRef = new AtomicReference<>();
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final HeartbeatScheduler scheduler;

    public IconfiglyClient(IconfiglyOptions options) {
        this.options = Objects.requireNonNull(options, "options");
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(options.requestTimeout())
                .build();
        this.objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
        this.scheduler = new HeartbeatScheduler(
                options.heartbeatInterval(),
                this::sendHeartbeat,
                this::sendDeregister,
                options.onError(),
                options.shutdownHookEnabled()
        );
        loadInitialBundle();
        this.scheduler.start();
    }

    public RuntimeBundle getBundle() {
        return bundleRef.get();
    }

    public Optional<String> getString(String key) {
        return lookupRawValue(key).map(String::valueOf);
    }

    public String getString(String key, String defaultValue) {
        return getString(key).orElse(defaultValue);
    }

    public Optional<Integer> getInt(String key) {
        Optional<Object> raw = lookupRawValue(key);
        if (raw.isEmpty()) {
            return Optional.empty();
        }
        Object value = raw.get();
        if (value instanceof Number number) {
            return Optional.of(number.intValue());
        }
        return Optional.of(Integer.parseInt(String.valueOf(value).trim()));
    }

    public int getInt(String key, int defaultValue) {
        return getInt(key).orElse(defaultValue);
    }

    public Optional<Long> getLong(String key) {
        Optional<Object> raw = lookupRawValue(key);
        if (raw.isEmpty()) {
            return Optional.empty();
        }
        Object value = raw.get();
        if (value instanceof Number number) {
            return Optional.of(number.longValue());
        }
        return Optional.of(Long.parseLong(String.valueOf(value).trim()));
    }

    public long getLong(String key, long defaultValue) {
        return getLong(key).orElse(defaultValue);
    }

    public Optional<Double> getDouble(String key) {
        Optional<Object> raw = lookupRawValue(key);
        if (raw.isEmpty()) {
            return Optional.empty();
        }
        Object value = raw.get();
        if (value instanceof Number number) {
            return Optional.of(number.doubleValue());
        }
        return Optional.of(Double.parseDouble(String.valueOf(value).trim()));
    }

    public double getDouble(String key, double defaultValue) {
        return getDouble(key).orElse(defaultValue);
    }

    public Optional<Boolean> getBoolean(String key) {
        Optional<Object> raw = lookupRawValue(key);
        if (raw.isEmpty()) {
            return Optional.empty();
        }
        Object value = raw.get();
        if (value instanceof Boolean bool) {
            return Optional.of(bool);
        }
        String normalized = String.valueOf(value).trim().toLowerCase();
        if ("true".equals(normalized) || "1".equals(normalized) || "yes".equals(normalized)) {
            return Optional.of(true);
        }
        if ("false".equals(normalized) || "0".equals(normalized) || "no".equals(normalized)) {
            return Optional.of(false);
        }
        throw new IllegalArgumentException("Invalid boolean value for key " + key + ": " + value);
    }

    public boolean getBoolean(String key, boolean defaultValue) {
        return getBoolean(key).orElse(defaultValue);
    }

    public <T> Optional<T> getJson(String key, Class<T> targetType) {
        Objects.requireNonNull(targetType, "targetType");
        Optional<Object> raw = lookupRawValue(key);
        if (raw.isEmpty()) {
            return Optional.empty();
        }
        Object value = raw.get();
        try {
            if (value instanceof String json) {
                return Optional.ofNullable(objectMapper.readValue(json, targetType));
            }
            return Optional.ofNullable(objectMapper.convertValue(value, targetType));
        } catch (IOException | IllegalArgumentException ex) {
            throw new IconfiglyException("Failed to deserialize JSON key " + key, ex);
        }
    }

    public Optional<String> getSecret(String key) {
        if (key == null || key.isBlank()) {
            return Optional.empty();
        }
        RuntimeBundle bundle = bundleRef.get();
        if (bundle == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(bundle.secrets().get(key));
    }

    public Optional<Map<String, Object>> getResource(String slug) {
        if (slug == null || slug.isBlank()) {
            return Optional.empty();
        }
        RuntimeBundle bundle = bundleRef.get();
        if (bundle == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(bundle.resources().get(slug));
    }

    public boolean refresh() {
        RuntimeBundle current = bundleRef.get();
        String currentEtag = current == null ? null : current.etag();
        RuntimeBundle updated = fetchBundle(currentEtag);
        if (updated == null) {
            return false;
        }
        bundleRef.set(updated);
        if (options.onBundleUpdate() != null) {
            options.onBundleUpdate().accept(updated);
        }
        return true;
    }

    public HeartbeatResponse sendHeartbeat() {
        RuntimeBundle bundle = bundleRef.get();
        if (bundle == null || closed.get()) {
            return null;
        }
        VersionVector vv = bundle.versionVector();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("project", options.project());
        payload.put("service", options.service());
        payload.put("environment", options.environment());
        payload.put("instance_id", options.instanceId());
        payload.put("hostname", options.hostname());
        payload.put("client_type", CLIENT_TYPE);
        payload.put("client_version", options.clientVersion());
        payload.put("deployment_version", options.deploymentVersion());
        payload.put("active_config_version", vv.configVersion());
        payload.put("active_resource_versions", vv.resourceVersions());
        payload.put("active_secret_versions", vv.secretVersions());
        payload.put("bundle_checksum", bundle.etag());

        HttpResponse<String> response = executePost("/api/v1/telemetry/heartbeat", payload);
        HeartbeatResponse heartbeat = unwrapEnvelope(response.body(), HeartbeatResponse.class);
        if (heartbeat != null && "DRIFTED".equalsIgnoreCase(heartbeat.driftStatus())) {
            if (options.onDriftDetected() != null) {
                options.onDriftDetected().accept(heartbeat);
            }
        }
        if (heartbeat != null && heartbeat.reloadRequired()) {
            refresh();
        }
        return heartbeat;
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        scheduler.stop();
        sendDeregister();
    }

    private void loadInitialBundle() {
        RuntimeBundle bundle = fetchBundle(null);
        if (bundle == null) {
            throw new IconfiglyException("Received unexpected 304 Not Modified on initial bundle load");
        }
        bundleRef.set(bundle);
    }

    private RuntimeBundle fetchBundle(String ifNoneMatch) {
        String uri = String.format(
                "%s/api/v1/runtime/bundle?project=%s&service=%s&env=%s&resolve_secrets=%s",
                options.apiUrl(),
                encodeQueryParam(options.project()),
                encodeQueryParam(options.service()),
                encodeQueryParam(options.environment()),
                options.resolveSecrets()
        );
        HttpRequest.Builder requestBuilder = HttpRequest.newBuilder()
                .uri(URI.create(uri))
                .timeout(options.requestTimeout())
                .header(HEADER_AUTHORIZATION, "Bearer " + options.token())
                .header(HEADER_ACCEPT, MEDIA_TYPE_JSON)
                .GET();

        if (ifNoneMatch != null && !ifNoneMatch.isBlank()) {
            requestBuilder.header(HEADER_IF_NONE_MATCH, formatEtagHeader(ifNoneMatch));
        }

        HttpResponse<String> response = sendRequest(requestBuilder.build());
        if (response.statusCode() == 304) {
            return null;
        }
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw buildApiException(response.statusCode(), response.body());
        }
        return unwrapEnvelope(response.body(), RuntimeBundle.class);
    }

    private void sendDeregister() {
        if (bundleRef.get() == null) {
            return;
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("project", options.project());
        payload.put("service", options.service());
        payload.put("environment", options.environment());
        payload.put("instance_id", options.instanceId());
        try {
            executePost("/api/v1/telemetry/deregister", payload);
        } catch (RuntimeException ex) {
            if (options.onError() != null) {
                options.onError().accept(ex);
            }
        }
    }

    private HttpResponse<String> executePost(String path, Map<String, Object> payload) {
        String bodyJson = serializeJson(payload);
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(options.apiUrl() + path))
                .timeout(options.requestTimeout())
                .header(HEADER_AUTHORIZATION, "Bearer " + options.token())
                .header(HEADER_ACCEPT, MEDIA_TYPE_JSON)
                .header(HEADER_CONTENT_TYPE, MEDIA_TYPE_JSON)
                .POST(HttpRequest.BodyPublishers.ofString(bodyJson, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> response = sendRequest(request);
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw buildApiException(response.statusCode(), response.body());
        }
        return response;
    }

    private HttpResponse<String> sendRequest(HttpRequest request) {
        try {
            return httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IconfiglyException("iConfigly request interrupted", ex);
        } catch (IOException ex) {
            throw new IconfiglyException("iConfigly HTTP request failed: " + ex.getMessage(), ex);
        }
    }

    private String serializeJson(Map<String, Object> payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (IOException ex) {
            throw new IconfiglyException("Failed to serialize request payload", ex);
        }
    }

    private <T> T unwrapEnvelope(String body, Class<T> dataType) {
        if (body == null || body.isBlank()) {
            return null;
        }
        try {
            JsonNode root = objectMapper.readTree(body);
            JsonNode dataNode = root.has("data") ? root.get("data") : root;
            if (dataNode == null || dataNode.isNull()) {
                return null;
            }
            return objectMapper.treeToValue(dataNode, dataType);
        } catch (IOException ex) {
            throw new IconfiglyException("Failed to parse iConfigly JSON response", ex);
        }
    }

    private IconfiglyException buildApiException(int statusCode, String body) {
        if (body == null || body.isBlank()) {
            return new IconfiglyException(statusCode, "iConfigly API returned HTTP " + statusCode);
        }
        try {
            Map<String, Object> problem = objectMapper.readValue(body, new TypeReference<>() {
            });
            Object detail = problem.get("detail");
            if (detail != null && !String.valueOf(detail).isBlank()) {
                return new IconfiglyException(statusCode, String.valueOf(detail));
            }
            Object title = problem.get("title");
            if (title != null && !String.valueOf(title).isBlank()) {
                return new IconfiglyException(statusCode, String.valueOf(title));
            }
        } catch (IOException ignored) {
        }
        return new IconfiglyException(statusCode, "iConfigly API error (" + statusCode + "): " + body);
    }

    private Optional<Object> lookupRawValue(String key) {
        if (key == null || key.isBlank()) {
            return Optional.empty();
        }
        RuntimeBundle bundle = bundleRef.get();
        if (bundle == null) {
            return Optional.empty();
        }
        if (bundle.configs().containsKey(key)) {
            return Optional.ofNullable(bundle.configs().get(key));
        }
        if (bundle.flatEnv().containsKey(key)) {
            return Optional.ofNullable(bundle.flatEnv().get(key));
        }
        return Optional.empty();
    }

    private static String encodeQueryParam(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static String formatEtagHeader(String etag) {
        String trimmed = etag.trim();
        if (trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            return trimmed;
        }
        return "\"" + trimmed + "\"";
    }
}
