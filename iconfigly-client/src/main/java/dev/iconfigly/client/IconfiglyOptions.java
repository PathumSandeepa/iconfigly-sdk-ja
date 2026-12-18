package dev.iconfigly.client;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

public final class IconfiglyOptions {

    private static final String DEFAULT_CLIENT_VERSION = "1.0.0";
    private static final Duration DEFAULT_HEARTBEAT_INTERVAL = Duration.ofSeconds(30);
    private static final Duration DEFAULT_REQUEST_TIMEOUT = Duration.ofSeconds(10);

    private final String apiUrl;
    private final String token;
    private final String project;
    private final String service;
    private final String environment;
    private final boolean resolveSecrets;
    private final String instanceId;
    private final String hostname;
    private final String clientVersion;
    private final String deploymentVersion;
    private final Duration heartbeatInterval;
    private final Duration requestTimeout;
    private final boolean shutdownHookEnabled;
    private final Consumer<RuntimeBundle> onBundleUpdate;
    private final Consumer<HeartbeatResponse> onDriftDetected;
    private final Consumer<Throwable> onError;

    private IconfiglyOptions(Builder builder) {
        this.apiUrl = normalizeBaseUrl(builder.apiUrl);
        this.token = requireNonBlank(builder.token, "token");
        this.project = requireNonBlank(builder.project, "project");
        this.service = requireNonBlank(builder.service, "service");
        this.environment = requireNonBlank(builder.environment, "environment");
        this.resolveSecrets = builder.resolveSecrets;
        this.instanceId = hasText(builder.instanceId) ? builder.instanceId.trim() : UUID.randomUUID().toString();
        this.hostname = hasText(builder.hostname) ? builder.hostname.trim() : resolveLocalHostname();
        this.clientVersion = hasText(builder.clientVersion) ? builder.clientVersion.trim() : DEFAULT_CLIENT_VERSION;
        this.deploymentVersion = builder.deploymentVersion == null ? "" : builder.deploymentVersion.trim();
        this.heartbeatInterval = builder.heartbeatInterval == null ? DEFAULT_HEARTBEAT_INTERVAL : builder.heartbeatInterval;
        this.requestTimeout = builder.requestTimeout == null ? DEFAULT_REQUEST_TIMEOUT : builder.requestTimeout;
        this.shutdownHookEnabled = builder.shutdownHookEnabled;
        this.onBundleUpdate = builder.onBundleUpdate;
        this.onDriftDetected = builder.onDriftDetected;
        this.onError = builder.onError;

        if (this.heartbeatInterval.isNegative()) {
            throw new IllegalArgumentException("heartbeatInterval must not be negative");
        }
        if (this.requestTimeout.isNegative() || this.requestTimeout.isZero()) {
            throw new IllegalArgumentException("requestTimeout must be positive");
        }
    }

    public static Builder builder() {
        return new Builder();
    }

    public String apiUrl() {
        return apiUrl;
    }

    public String token() {
        return token;
    }

    public String project() {
        return project;
    }

    public String service() {
        return service;
    }

    public String environment() {
        return environment;
    }

    public boolean resolveSecrets() {
        return resolveSecrets;
    }

    public String instanceId() {
        return instanceId;
    }

    public String hostname() {
        return hostname;
    }

    public String clientVersion() {
        return clientVersion;
    }

    public String deploymentVersion() {
        return deploymentVersion;
    }

    public Duration heartbeatInterval() {
        return heartbeatInterval;
    }

    public Duration requestTimeout() {
        return requestTimeout;
    }

    public boolean shutdownHookEnabled() {
        return shutdownHookEnabled;
    }

    public Consumer<RuntimeBundle> onBundleUpdate() {
        return onBundleUpdate;
    }

    public Consumer<HeartbeatResponse> onDriftDetected() {
        return onDriftDetected;
    }

    public Consumer<Throwable> onError() {
        return onError;
    }

    private static String normalizeBaseUrl(String raw) {
        String trimmed = requireNonBlank(raw, "apiUrl");
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    private static String requireNonBlank(String value, String field) {
        if (!hasText(value)) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value.trim();
    }

    private static boolean hasText(String value) {
        return Objects.nonNull(value) && !value.isBlank();
    }

    private static String resolveLocalHostname() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (UnknownHostException ex) {
            return "unknown";
        }
    }

    public static final class Builder {

        private String apiUrl;
        private String token;
        private String project;
        private String service;
        private String environment;
        private boolean resolveSecrets = true;
        private String instanceId;
        private String hostname;
        private String clientVersion = DEFAULT_CLIENT_VERSION;
        private String deploymentVersion = "";
        private Duration heartbeatInterval = DEFAULT_HEARTBEAT_INTERVAL;
        private Duration requestTimeout = DEFAULT_REQUEST_TIMEOUT;
        private boolean shutdownHookEnabled = true;
        private Consumer<RuntimeBundle> onBundleUpdate;
        private Consumer<HeartbeatResponse> onDriftDetected;
        private Consumer<Throwable> onError;

        private Builder() {
        }

        public Builder apiUrl(String apiUrl) {
            this.apiUrl = apiUrl;
            return this;
        }

        public Builder token(String token) {
            this.token = token;
            return this;
        }

        public Builder project(String project) {
            this.project = project;
            return this;
        }

        public Builder service(String service) {
            this.service = service;
            return this;
        }

        public Builder environment(String environment) {
            this.environment = environment;
            return this;
        }

        public Builder resolveSecrets(boolean resolveSecrets) {
            this.resolveSecrets = resolveSecrets;
            return this;
        }

        public Builder instanceId(String instanceId) {
            this.instanceId = instanceId;
            return this;
        }

        public Builder hostname(String hostname) {
            this.hostname = hostname;
            return this;
        }

        public Builder clientVersion(String clientVersion) {
            this.clientVersion = clientVersion;
            return this;
        }

        public Builder deploymentVersion(String deploymentVersion) {
            this.deploymentVersion = deploymentVersion;
            return this;
        }

        public Builder heartbeatInterval(Duration heartbeatInterval) {
            this.heartbeatInterval = heartbeatInterval;
            return this;
        }

        public Builder requestTimeout(Duration requestTimeout) {
            this.requestTimeout = requestTimeout;
            return this;
        }

        public Builder shutdownHookEnabled(boolean shutdownHookEnabled) {
            this.shutdownHookEnabled = shutdownHookEnabled;
            return this;
        }

        public Builder onBundleUpdate(Consumer<RuntimeBundle> onBundleUpdate) {
            this.onBundleUpdate = onBundleUpdate;
            return this;
        }

        public Builder onDriftDetected(Consumer<HeartbeatResponse> onDriftDetected) {
            this.onDriftDetected = onDriftDetected;
            return this;
        }

        public Builder onError(Consumer<Throwable> onError) {
            this.onError = onError;
            return this;
        }

        public IconfiglyOptions build() {
            return new IconfiglyOptions(this);
        }
    }
}
