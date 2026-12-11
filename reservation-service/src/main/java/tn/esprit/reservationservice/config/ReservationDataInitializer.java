package tn.esprit.reservationservice.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import tn.esprit.reservationservice.entity.Reservation;
import tn.esprit.reservationservice.entity.ReservationStatus;
import tn.esprit.reservationservice.repository.ReservationRepository;

import java.time.LocalDateTime;

/**
 * Initialise des réservations de démonstration dans reservation_db.
 */
@Slf4j
@Component
@Profile("!test")
@RequiredArgsConstructor
public class ReservationDataInitializer implements CommandLineRunner {

    private final ReservationRepository reservationRepository;

    @Override
    public void run(String... args) {
        if (reservationRepository.count() > 0) {
            return;
        }

        reservationRepository.save(Reservation.builder()
                .eventId(1)
                .eventTitle("Conférence Architecture Microservices")
                .participantNom("Ben Ali")
                .participantPrenom("Sarra")
                .participantEmail("sarra.benali@esprit.tn")
                .nombrePlaces(2)
                .montantTotal(300.0)
                .statut(ReservationStatus.CONFIRMEE)
                .dateReservation(LocalDateTime.now().minusDays(1))
                .build());

        reservationRepository.save(Reservation.builder()
                .eventId(2)
                .eventTitle("Workshop Spring Cloud & Résilience")
                .participantNom("Trabelsi")
                .participantPrenom("Youssef")
                .participantEmail("youssef.trabelsi@esprit.tn")
                .nombrePlaces(1)
                .montantTotal(90.0)
                .statut(ReservationStatus.CONFIRMEE)
                .dateReservation(LocalDateTime.now())
                .build());

        log.info("Données initiales créées dans reservation_db : {} réservations", reservationRepository.count());
    }
}
