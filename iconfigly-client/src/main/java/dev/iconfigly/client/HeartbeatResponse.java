package dev.iconfigly.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record HeartbeatResponse(
        @JsonProperty("instance_id") String instanceId,
        @JsonProperty("drift_status") String driftStatus,
        @JsonProperty("drift_reasons") List<DriftReason> driftReasons,
        @JsonProperty("latest_etag") String latestEtag,
        @JsonProperty("reload_required") boolean reloadRequired
) {
    public HeartbeatResponse {
        driftReasons = driftReasons == null ? List.of() : List.copyOf(driftReasons);
    }
}
