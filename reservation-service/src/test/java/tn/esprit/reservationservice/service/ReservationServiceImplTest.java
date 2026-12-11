package tn.esprit.reservationservice.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tn.esprit.reservationservice.client.EventServiceClient;
import tn.esprit.reservationservice.dto.EventRemoteDTO;
import tn.esprit.reservationservice.dto.ReservationRequestDTO;
import tn.esprit.reservationservice.dto.ReservationResponseDTO;
import tn.esprit.reservationservice.entity.Reservation;
import tn.esprit.reservationservice.entity.ReservationStatus;
import tn.esprit.reservationservice.exception.InvalidEventDataException;
import tn.esprit.reservationservice.exception.ResourceNotFoundException;
import tn.esprit.reservationservice.repository.ReservationRepository;

import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ReservationServiceImplTest {

    @Mock
    private ReservationRepository reservationRepository;

    @Mock
    private EventServiceClient eventServiceClient;

    @InjectMocks
    private ReservationServiceImpl reservationService;

    @Test
    @DisplayName("Création d'une réservation valide avec appel Feign event-service")
    void createReservation_success() {
        EventRemoteDTO remoteEvent = EventRemoteDTO.builder()
                .idEvent(1)
                .titre("Microservices Conf")
                .description("Microservices Conf")
                .dateDebut(LocalDate.now().plusDays(10))
                .dateFin(LocalDate.now().plusDays(12))
                .cout(100f)
                .capacite(50)
                .instanceId("event-service:8081")
                .port(8081)
                .build();

        when(eventServiceClient.getEventById(1)).thenReturn(remoteEvent);
        when(reservationRepository.save(any(Reservation.class))).thenAnswer(inv -> {
            Reservation r = inv.getArgument(0);
            r.setId(10L);
            return r;
        });

        ReservationRequestDTO request = ReservationRequestDTO.builder()
                .eventId(1)
                .participantNom("Fezai")
                .participantPrenom("Amine")
                .participantEmail("amine@esprit.tn")
                .nombrePlaces(3)
                .build();

        ReservationResponseDTO response = reservationService.createReservation(request);

        assertNotNull(response);
        assertEquals(10L, response.getId());
        assertEquals(300.0, response.getMontantTotal());
        assertEquals(ReservationStatus.CONFIRMEE, response.getStatut());
        assertEquals("event-service:8081", response.getEventInstanceId());
        assertEquals(8081, response.getEventPort());
        verify(eventServiceClient, times(1)).getEventById(1);
    }

    @Test
    @DisplayName("Rejet si les données de l'événement distant sont corrompues")
    void createReservation_corruptEvent_throwsInvalidEventData() {
        EventRemoteDTO corruptEvent = EventRemoteDTO.builder()
                .idEvent(1)
                .titre(null)
                .description(null)
                .dateDebut(LocalDate.now().minusDays(5))
                .dateFin(LocalDate.now().minusDays(2))
                .capacite(-10)
                .build();

        when(eventServiceClient.getEventById(1)).thenReturn(corruptEvent);

        ReservationRequestDTO request = ReservationRequestDTO.builder()
                .eventId(1)
                .participantNom("Fezai")
                .participantPrenom("Amine")
                .participantEmail("amine@esprit.tn")
                .nombrePlaces(2)
                .build();

        assertThrows(InvalidEventDataException.class, () -> reservationService.createReservation(request));
        verify(reservationRepository, never()).save(any());
    }

    @Test
    @DisplayName("Lecture d'une réservation inexistante lève ResourceNotFoundException")
    void getReservationById_notFound() {
        when(reservationRepository.findById(999L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> reservationService.getReservationById(999L));
    }
}
