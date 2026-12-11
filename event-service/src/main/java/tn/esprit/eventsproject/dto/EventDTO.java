package tn.esprit.eventsproject.dto;

import lombok.*;
import lombok.experimental.FieldDefaults;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.Set;

@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class EventDTO implements Serializable {
    private static final long serialVersionUID = 1L;

    int idEvent;
    String titre;
    String description;
    LocalDate dateDebut;
    LocalDate dateFin;
    float cout;
    Integer capacite;
    Set<ParticipantDTO> participants;
    Set<LogisticsDTO> logistics;

    // Métadonnées d'instance pour la traçabilité et le Load Balancing
    String instanceId;
    Integer port;
}
