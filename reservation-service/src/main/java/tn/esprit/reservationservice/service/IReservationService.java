package tn.esprit.reservationservice.service;

import tn.esprit.reservationservice.dto.EventRemoteDTO;
import tn.esprit.reservationservice.dto.ReservationRequestDTO;
import tn.esprit.reservationservice.dto.ReservationResponseDTO;

import java.util.List;

public interface IReservationService {
    ReservationResponseDTO createReservation(ReservationRequestDTO request);

    List<ReservationResponseDTO> getAllReservations();

    ReservationResponseDTO getReservationById(Long id);

    List<ReservationResponseDTO> getReservationsByEvent(Integer eventId);

    void deleteReservation(Long id);

    List<EventRemoteDTO> getAllRemoteEvents();

    EventRemoteDTO getRemoteEventById(Integer eventId);
}
