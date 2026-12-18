package dev.iconfigly.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
public record DriftReason(
        @JsonProperty("type") String type,
        @JsonProperty("target") String target,
        @JsonProperty("expected") String expected,
        @JsonProperty("actual") String actual
) {
}
