package tn.esprit.reservationservice.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChaosTestResultDTO {
    private String scenario;
    private int httpStatus;
    private String status;
    private boolean fallbackUsed;
    private String message;
    private Object result;
    private int attempts;
    private String circuitBreakerBefore;
    private String circuitBreakerAfter;
    private long durationMs;
    private String instanceId;
    private Integer port;
}
