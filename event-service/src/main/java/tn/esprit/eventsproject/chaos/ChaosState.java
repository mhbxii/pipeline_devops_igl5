package tn.esprit.eventsproject.chaos;

import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Stocke en mémoire le mode de défaillance actif sur l'instance d'event-service.
 */
@Component
public class ChaosState {

    private final AtomicReference<ChaosModeDTO> currentMode = new AtomicReference<>(
            ChaosModeDTO.builder()
                    .type(ChaosType.NONE)
                    .latencyMs(6000L)
                    .errorRate(1.0)
                    .build()
    );

    public ChaosModeDTO getMode() {
        return currentMode.get();
    }

    public ChaosModeDTO updateMode(ChaosModeDTO newMode) {
        ChaosModeDTO sanitized = ChaosModeDTO.builder()
                .type(newMode.getType() != null ? newMode.getType() : ChaosType.NONE)
                .latencyMs(newMode.getLatencyMs() > 0 ? newMode.getLatencyMs() : 6000L)
                .errorRate(newMode.getErrorRate() >= 0.0 && newMode.getErrorRate() <= 1.0 ? newMode.getErrorRate() : 1.0)
                .build();
        currentMode.set(sanitized);
        return sanitized;
    }
}
