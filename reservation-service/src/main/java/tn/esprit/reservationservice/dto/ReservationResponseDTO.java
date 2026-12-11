package tn.esprit.reservationservice.dto;

import lombok.*;
import tn.esprit.reservationservice.entity.ReservationStatus;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReservationResponseDTO {
    private Long id;
    private Integer eventId;
    private String eventTitle;
    private String participantNom;
    private String participantPrenom;
    private String participantEmail;
    private Integer nombrePlaces;
    private Double montantTotal;
    private ReservationStatus statut;
    private LocalDateTime dateReservation;

    // Informations de résilience & load balancing
    private String status;
    private String message;
    private boolean fallbackUsed;
    private String eventInstanceId;
    private Integer eventPort;
    private String instanceId;
    private Integer port;
}
