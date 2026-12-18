package dev.iconfigly.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

@JsonIgnoreProperties(ignoreUnknown = true)
public record RuntimeBundle(
        @JsonProperty("service_id") String serviceId,
        @JsonProperty("environment_id") String environmentId,
        @JsonProperty("project_slug") String projectSlug,
        @JsonProperty("service_slug") String serviceSlug,
        @JsonProperty("environment_slug") String environmentSlug,
        @JsonProperty("etag") String etag,
        @JsonProperty("version_vector") VersionVector versionVector,
        @JsonProperty("configs") Map<String, Object> configs,
        @JsonProperty("resources") Map<String, Map<String, Object>> resources,
        @JsonProperty("secrets") Map<String, String> secrets,
        @JsonProperty("flat_env") Map<String, String> flatEnv,
        @JsonProperty("generated_at") Instant generatedAt
) {
    public RuntimeBundle {
        versionVector = versionVector == null ? new VersionVector(0, Map.of(), Map.of()) : versionVector;
        configs = copyNullableValueMap(configs);
        resources = copyNestedResources(resources);
        secrets = secrets == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(secrets));
        flatEnv = flatEnv == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(flatEnv));
    }

    private static Map<String, Object> copyNullableValueMap(Map<String, Object> source) {
        if (source == null || source.isEmpty()) {
            return Map.of();
        }
        return Collections.unmodifiableMap(new LinkedHashMap<>(source));
    }

    private static Map<String, Map<String, Object>> copyNestedResources(Map<String, Map<String, Object>> source) {
        if (source == null || source.isEmpty()) {
            return Map.of();
        }
        Map<String, Map<String, Object>> copied = new LinkedHashMap<>(source.size());
        for (Map.Entry<String, Map<String, Object>> entry : source.entrySet()) {
            copied.put(entry.getKey(), copyNullableValueMap(entry.getValue()));
        }
        return Collections.unmodifiableMap(copied);
    }
}
