package tn.esprit.reservationservice.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tn.esprit.reservationservice.dto.EventRemoteDTO;
import tn.esprit.reservationservice.dto.ReservationRequestDTO;
import tn.esprit.reservationservice.dto.ReservationResponseDTO;
import tn.esprit.reservationservice.service.IReservationService;
import tn.esprit.reservationservice.service.ResilientEventGateway;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/reservations")
@RequiredArgsConstructor
public class ReservationController {

    private final IReservationService reservationService;
    private final ResilientEventGateway resilientEventGateway;

    @PostMapping
    public ResponseEntity<ReservationResponseDTO> createReservation(@Valid @RequestBody ReservationRequestDTO request) {
        ReservationResponseDTO created = reservationService.createReservation(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping
    public List<ReservationResponseDTO> getAllReservations() {
        return reservationService.getAllReservations();
    }

    @GetMapping("/{id}")
    public ReservationResponseDTO getReservationById(@PathVariable("id") Long id) {
        return reservationService.getReservationById(id);
    }

    @GetMapping("/event/{eventId}")
    public List<ReservationResponseDTO> getReservationsByEvent(@PathVariable("eventId") Integer eventId) {
        return reservationService.getReservationsByEvent(eventId);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteReservation(@PathVariable("id") Long id) {
        reservationService.deleteReservation(id);
    }

    @GetMapping("/events")
    public List<EventRemoteDTO> getAllRemoteEvents() {
        return reservationService.getAllRemoteEvents();
    }

    @GetMapping("/events/{eventId}")
    public EventRemoteDTO getRemoteEventById(@PathVariable("eventId") Integer eventId) {
        return reservationService.getRemoteEventById(eventId);
    }

    @GetMapping("/rate-limit-test")
    public ResponseEntity<Map<String, Object>> testRateLimiter(
            @RequestParam(value = "eventId", defaultValue = "1") Integer eventId) {
        return resilientEventGateway.callEventWithRateLimiter(eventId);
    }
}
