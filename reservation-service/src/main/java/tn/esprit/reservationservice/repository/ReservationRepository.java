package tn.esprit.reservationservice.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import tn.esprit.reservationservice.entity.Reservation;

import java.util.List;

public interface ReservationRepository extends JpaRepository<Reservation, Long> {
    List<Reservation> findByEventId(Integer eventId);
}
