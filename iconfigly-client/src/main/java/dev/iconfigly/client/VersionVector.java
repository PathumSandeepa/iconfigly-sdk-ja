package dev.iconfigly.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Collections;
import java.util.Map;

@JsonIgnoreProperties(ignoreUnknown = true)
public record VersionVector(
        @JsonProperty("config_version") int configVersion,
        @JsonProperty("resource_versions") Map<String, Integer> resourceVersions,
        @JsonProperty("secret_versions") Map<String, Integer> secretVersions
) {
    public VersionVector {
        resourceVersions = resourceVersions == null ? Map.of() : Collections.unmodifiableMap(Map.copyOf(resourceVersions));
        secretVersions = secretVersions == null ? Map.of() : Collections.unmodifiableMap(Map.copyOf(secretVersions));
    }
}
