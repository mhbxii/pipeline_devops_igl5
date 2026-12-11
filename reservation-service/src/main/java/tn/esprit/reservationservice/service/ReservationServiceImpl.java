package tn.esprit.reservationservice.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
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
import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReservationServiceImpl implements IReservationService {

    private final ReservationRepository reservationRepository;
    private final EventServiceClient eventServiceClient;

    @Autowired(required = false)
    private ResilientEventGateway resilientEventGateway;

    @Autowired(required = false)
    private Environment environment;

    @Value("${spring.application.name:reservation-service}")
    private String applicationName = "reservation-service";

    @Override
    @Transactional
    public ReservationResponseDTO createReservation(ReservationRequestDTO request) {
        log.info("Création d'une réservation pour l'événement {} ({} places)",
                request.getEventId(), request.getNombrePlaces());

        EventRemoteDTO event = fetchEventResiliently(request.getEventId());

        if (event.isFallback()) {
            Reservation degraded = Reservation.builder()
                    .eventId(request.getEventId())
                    .eventTitle(event.getTitre())
                    .participantNom(request.getParticipantNom())
                    .participantPrenom(request.getParticipantPrenom())
                    .participantEmail(request.getParticipantEmail())
                    .nombrePlaces(request.getNombrePlaces())
                    .montantTotal(0.0)
                    .statut(ReservationStatus.DEGRADEE_FALLBACK)
                    .dateReservation(LocalDateTime.now())
                    .build();
            Reservation saved = reservationRepository.save(degraded);
            return toResponseDTO(saved, event, "FALLBACK",
                    event.getFallbackMessage() != null ? event.getFallbackMessage() : "Service événement indisponible",
                    true);
        }

        if (event.getCapacite() != null && request.getNombrePlaces() > event.getCapacite()) {
            throw new IllegalArgumentException(
                    "Capacité insuffisante : demandé=" + request.getNombrePlaces()
                            + ", disponible=" + event.getCapacite());
        }

        String title = (event.getTitre() != null && !event.getTitre().isBlank())
                ? event.getTitre()
                : event.getDescription();

        double total = (double) event.getCout() * request.getNombrePlaces();

        Reservation reservation = Reservation.builder()
                .eventId(request.getEventId())
                .eventTitle(title)
                .participantNom(request.getParticipantNom())
                .participantPrenom(request.getParticipantPrenom())
                .participantEmail(request.getParticipantEmail())
                .nombrePlaces(request.getNombrePlaces())
                .montantTotal(total)
                .statut(ReservationStatus.CONFIRMEE)
                .dateReservation(LocalDateTime.now())
                .build();

        Reservation saved = reservationRepository.save(reservation);
        return toResponseDTO(saved, event, "OK", "Réservation confirmée", false);
    }

    private EventRemoteDTO fetchEventResiliently(Integer eventId) {
        if (resilientEventGateway != null) {
            try {
                resilientEventGateway.resetAttempts();
                return resilientEventGateway.fetchEventWithResilience(eventId);
            } catch (Exception ex) {
                log.warn("Erreur non interceptée lors de l'appel résilient: {}", ex.getMessage());
                return resilientEventGateway.fetchEventFallback(eventId, ex);
            } finally {
                resilientEventGateway.getAndClearAttempts();
            }
        }
        EventRemoteDTO event = eventServiceClient.getEventById(eventId);
        validateRemoteEvent(event);
        return event;
    }

    @Override
    public List<ReservationResponseDTO> getAllReservations() {
        return reservationRepository.findAll().stream()
                .map(r -> toResponseDTO(r, null, "OK", null, false))
                .toList();
    }

    @Override
    public ReservationResponseDTO getReservationById(Long id) {
        Reservation reservation = reservationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Réservation introuvable avec l'ID : " + id));
        return toResponseDTO(reservation, null, "OK", null, false);
    }

    @Override
    public List<ReservationResponseDTO> getReservationsByEvent(Integer eventId) {
        return reservationRepository.findByEventId(eventId).stream()
                .map(r -> toResponseDTO(r, null, "OK", null, false))
                .toList();
    }

    @Override
    public void deleteReservation(Long id) {
        if (!reservationRepository.existsById(id)) {
            throw new ResourceNotFoundException("Réservation introuvable avec l'ID : " + id);
        }
        reservationRepository.deleteById(id);
    }

    @Override
    public List<EventRemoteDTO> getAllRemoteEvents() {
        if (resilientEventGateway != null) {
            try {
                resilientEventGateway.resetAttempts();
                return resilientEventGateway.fetchAllEventsWithResilience();
            } catch (Exception ex) {
                return resilientEventGateway.fetchAllEventsFallback(ex);
            } finally {
                resilientEventGateway.getAndClearAttempts();
            }
        }
        return eventServiceClient.getAllEvents();
    }

    @Override
    public EventRemoteDTO getRemoteEventById(Integer eventId) {
        return fetchEventResiliently(eventId);
    }

    /**
     * Valide la cohérence métier de la réponse renvoyée par event-service.
     */
    public void validateRemoteEvent(EventRemoteDTO event) {
        if (event == null) {
            throw new InvalidEventDataException("Réponse nulle reçue d'event-service");
        }
        boolean missingTitle = (event.getTitre() == null || event.getTitre().isBlank())
                && (event.getDescription() == null || event.getDescription().isBlank());
        if (missingTitle) {
            throw new InvalidEventDataException("Données événement corrompues : titre/description manquant");
        }
        if (event.getCapacite() != null && event.getCapacite() <= 0) {
            throw new InvalidEventDataException("Données événement corrompues : capacité invalide (" + event.getCapacite() + ")");
        }
        if (event.getDateFin() != null && event.getDateFin().isBefore(LocalDate.now())) {
            throw new InvalidEventDataException("Données événement corrompues : date de fin déjà passée (" + event.getDateFin() + ")");
        }
        if (event.getDateDebut() != null && event.getDateFin() != null
                && event.getDateDebut().isAfter(event.getDateFin())) {
            throw new InvalidEventDataException("Données événement corrompues : dateDebut postérieure à dateFin");
        }
    }

    private ReservationResponseDTO toResponseDTO(
            Reservation reservation,
            EventRemoteDTO remoteEvent,
            String status,
            String message,
            boolean fallbackUsed) {
        Integer port = resolvePort();
        String instanceId = environment != null
                ? environment.getProperty("eureka.instance.instance-id", applicationName + ":" + port)
                : applicationName + ":" + port;

        return ReservationResponseDTO.builder()
                .id(reservation.getId())
                .eventId(reservation.getEventId())
                .eventTitle(reservation.getEventTitle())
                .participantNom(reservation.getParticipantNom())
                .participantPrenom(reservation.getParticipantPrenom())
                .participantEmail(reservation.getParticipantEmail())
                .nombrePlaces(reservation.getNombrePlaces())
                .montantTotal(reservation.getMontantTotal())
                .statut(reservation.getStatut())
                .dateReservation(reservation.getDateReservation())
                .status(status)
                .message(message)
                .fallbackUsed(fallbackUsed)
                .eventInstanceId(remoteEvent != null ? remoteEvent.getInstanceId() : null)
                .eventPort(remoteEvent != null ? remoteEvent.getPort() : null)
                .instanceId(instanceId)
                .port(port)
                .build();
    }

    private Integer resolvePort() {
        if (environment == null) {
            return 8083;
        }
        String portStr = environment.getProperty("local.server.port",
                environment.getProperty("server.port", "8083"));
        try {
            return Integer.parseInt(portStr);
        } catch (NumberFormatException e) {
            return 8083;
        }
    }
}
