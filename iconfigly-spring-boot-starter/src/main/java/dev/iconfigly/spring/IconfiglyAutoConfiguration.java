package dev.iconfigly.spring;

import dev.iconfigly.client.IconfiglyClient;
import dev.iconfigly.client.IconfiglyOptions;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.PropertySource;

@AutoConfiguration
@EnableConfigurationProperties(IconfiglyProperties.class)
@ConditionalOnProperty(prefix = "iconfigly", name = "enabled", havingValue = "true", matchIfMissing = true)
public class IconfiglyAutoConfiguration {

    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "iconfigly", name = {"api-url", "token"})
    public IconfiglyClient iconfiglyClient(
            ConfigurableEnvironment environment,
            IconfiglyProperties properties
    ) {
        PropertySource<?> existing = environment.getPropertySources()
                .get(IconfiglyPropertySource.PROPERTY_SOURCE_NAME);
        if (existing instanceof IconfiglyPropertySource iconfiglySource) {
            return iconfiglySource.getSource();
        }
        IconfiglyOptions.Builder builder = IconfiglyOptions.builder()
                .apiUrl(properties.getApiUrl())
                .token(properties.getToken())
                .project(properties.getProject())
                .service(properties.getService())
                .environment(properties.getEnvironment())
                .resolveSecrets(properties.isResolveSecrets())
                .deploymentVersion(properties.getDeploymentVersion())
                .heartbeatInterval(properties.getHeartbeatInterval())
                .requestTimeout(properties.getRequestTimeout());

        if (properties.getInstanceId() != null && !properties.getInstanceId().isBlank()) {
            builder.instanceId(properties.getInstanceId());
        }
        if (properties.getHostname() != null && !properties.getHostname().isBlank()) {
            builder.hostname(properties.getHostname());
        }
        return new IconfiglyClient(builder.build());
    }

    @Bean
    @ConditionalOnBean(IconfiglyClient.class)
    public ApplicationListener<ContextClosedEvent> iconfiglyShutdownListener(IconfiglyClient client) {
        return event -> client.close();
    }
}
