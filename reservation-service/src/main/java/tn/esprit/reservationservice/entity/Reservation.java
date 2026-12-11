package tn.esprit.reservationservice.entity;

import jakarta.persistence.*;
import lombok.*;

import java.io.Serializable;
import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Entity
@Table(name = "reservations")
public class Reservation implements Serializable {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Integer eventId;

    private String eventTitle;

    @Column(nullable = false)
    private String participantNom;

    @Column(nullable = false)
    private String participantPrenom;

    @Column(nullable = false)
    private String participantEmail;

    @Column(nullable = false)
    private Integer nombrePlaces;

    private Double montantTotal;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ReservationStatus statut;

    private LocalDateTime dateReservation;
}
