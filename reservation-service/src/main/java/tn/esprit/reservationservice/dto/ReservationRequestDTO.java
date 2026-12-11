package tn.esprit.reservationservice.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReservationRequestDTO {

    @NotNull(message = "L'identifiant de l'événement est obligatoire")
    private Integer eventId;

    @NotBlank(message = "Le nom du participant est obligatoire")
    private String participantNom;

    @NotBlank(message = "Le prénom du participant est obligatoire")
    private String participantPrenom;

    @NotBlank(message = "L'email du participant est obligatoire")
    @Email(message = "Format d'email invalide")
    private String participantEmail;

    @NotNull(message = "Le nombre de places est obligatoire")
    @Min(value = 1, message = "Le nombre de places doit être au moins 1")
    private Integer nombrePlaces;
}
