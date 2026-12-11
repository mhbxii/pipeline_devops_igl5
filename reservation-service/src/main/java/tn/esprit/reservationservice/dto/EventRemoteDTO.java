package tn.esprit.reservationservice.dto;

import lombok.*;

import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EventRemoteDTO {
    private int idEvent;
    private String titre;
    private String description;
    private LocalDate dateDebut;
    private LocalDate dateFin;
    private float cout;
    private Integer capacite;
    private String instanceId;
    private Integer port;
    private boolean fallback;
    private String fallbackMessage;
}
