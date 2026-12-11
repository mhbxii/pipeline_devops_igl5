package tn.esprit.eventsproject.chaos;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChaosModeDTO {
    @Builder.Default
    private ChaosType type = ChaosType.NONE;
    @Builder.Default
    private long latencyMs = 6000L;
    @Builder.Default
    private double errorRate = 1.0;
    private String instanceId;
    private Integer port;
}
