package dev.iconfigly.spring;

import dev.iconfigly.client.IconfiglyClient;
import dev.iconfigly.client.IconfiglyOptions;
import java.time.Duration;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MutablePropertySources;

public class IconfiglyEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    private static final String PREFIX = "iconfigly.";

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        Boolean enabled = environment.getProperty(PREFIX + "enabled", Boolean.class);
        if (Boolean.FALSE.equals(enabled)) {
            return;
        }
        String apiUrl = environment.getProperty(PREFIX + "api-url");
        String token = environment.getProperty(PREFIX + "token");
        if (enabled == null && (isBlank(apiUrl) || isBlank(token))) {
            return;
        }
        MutablePropertySources propertySources = environment.getPropertySources();
        if (propertySources.contains(IconfiglyPropertySource.PROPERTY_SOURCE_NAME)) {
            return;
        }

        IconfiglyOptions.Builder builder = IconfiglyOptions.builder()
                .apiUrl(apiUrl)
                .token(token)
                .project(environment.getProperty(PREFIX + "project"))
                .service(environment.getProperty(PREFIX + "service"))
                .environment(environment.getProperty(PREFIX + "environment"))
                .resolveSecrets(environment.getProperty(PREFIX + "resolve-secrets", Boolean.class, true))
                .deploymentVersion(environment.getProperty(PREFIX + "deployment-version", ""));

        String instanceId = environment.getProperty(PREFIX + "instance-id");
        if (!isBlank(instanceId)) {
            builder.instanceId(instanceId);
        }
        String hostname = environment.getProperty(PREFIX + "hostname");
        if (!isBlank(hostname)) {
            builder.hostname(hostname);
        }
        Duration heartbeatInterval = parseDuration(environment.getProperty(PREFIX + "heartbeat-interval"));
        if (heartbeatInterval != null) {
            builder.heartbeatInterval(heartbeatInterval);
        }
        Duration requestTimeout = parseDuration(environment.getProperty(PREFIX + "request-timeout"));
        if (requestTimeout != null) {
            builder.requestTimeout(requestTimeout);
        }

        IconfiglyClient client = createClient(builder.build());
        propertySources.addFirst(new IconfiglyPropertySource(IconfiglyPropertySource.PROPERTY_SOURCE_NAME, client));
    }

    protected IconfiglyClient createClient(IconfiglyOptions options) {
        return new IconfiglyClient(options);
    }

    private static Duration parseDuration(String raw) {
        if (isBlank(raw)) {
            return null;
        }
        return DurationStyle.detectAndParse(raw.trim());
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
