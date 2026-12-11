package tn.esprit.eventsproject.controllers;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.ratelimiter.annotation.RateLimiter;
import io.github.resilience4j.retry.annotation.Retry;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tn.esprit.eventsproject.dto.EventDTO;
import tn.esprit.eventsproject.dto.EventMapper;
import tn.esprit.eventsproject.dto.LogisticsDTO;
import tn.esprit.eventsproject.dto.ParticipantDTO;
import tn.esprit.eventsproject.entities.Event;
import tn.esprit.eventsproject.entities.Logistics;
import tn.esprit.eventsproject.entities.Participant;
import tn.esprit.eventsproject.exception.RateLimitExceededException;
import tn.esprit.eventsproject.exception.ResourceNotFoundException;
import tn.esprit.eventsproject.services.IEventServices;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@Slf4j
@RequiredArgsConstructor
@RequestMapping({"/events", "/event"})
@RestController
public class EventRestController {
    private final IEventServices eventServices;

    @Autowired(required = false)
    private Environment environment;

    @Value("${spring.application.name:event-service}")
    private String applicationName = "event-service";

    @PostMapping("/addPart")
    public ParticipantDTO addParticipant(@RequestBody ParticipantDTO participantDTO) {
        Participant participant = EventMapper.toParticipantEntity(participantDTO);
        Participant saved = eventServices.addParticipant(participant);
        return EventMapper.toParticipantDTO(saved);
    }

    @PostMapping("/addEvent/{id}")
    public EventDTO addEventPart(@RequestBody EventDTO eventDTO, @PathVariable("id") int idPart) {
        Event event = EventMapper.toEventEntity(eventDTO);
        Event saved = eventServices.addAffectEvenParticipant(event, idPart);
        return enrichInstanceMetadata(EventMapper.toEventDTO(saved));
    }

    @PostMapping("/addEvent")
    public EventDTO addEvent(@RequestBody EventDTO eventDTO) {
        Event event = EventMapper.toEventEntity(eventDTO);
        Event saved = eventServices.addAffectEvenParticipant(event);
        return enrichInstanceMetadata(EventMapper.toEventDTO(saved));
    }

    @PutMapping("/addAffectLog/{description}")
    public LogisticsDTO addAffectLog(@RequestBody LogisticsDTO logisticsDTO, @PathVariable("description") String descriptionEvent) {
        Logistics logistics = EventMapper.toLogisticsEntity(logisticsDTO);
        Logistics saved = eventServices.addAffectLog(logistics, descriptionEvent);
        return EventMapper.toLogisticsDTO(saved);
    }

    @GetMapping("/getLogs/{d1}/{d2}")
    public List<LogisticsDTO> getLogistiquesDates(@PathVariable("d1") LocalDate date_debut, @PathVariable("d2") LocalDate date_fin) {
        List<Logistics> logistics = eventServices.getLogisticsDates(date_debut, date_fin);
        return EventMapper.toLogisticsDTOList(logistics);
    }

    // ==========================================
    // Event CRUD REST Endpoints (existants + RESTful)
    // ==========================================

    @PostMapping("/saveEvent")
    public EventDTO saveEvent(@RequestBody EventDTO eventDTO) {
        log.info("REST request to save Event: {}", eventDTO != null ? eventDTO.getDescription() : null);
        Event event = EventMapper.toEventEntity(eventDTO);
        Event saved = eventServices.addEvent(event);
        return enrichInstanceMetadata(EventMapper.toEventDTO(saved));
    }

    @PostMapping
    public ResponseEntity<EventDTO> createEvent(@Valid @RequestBody EventDTO eventDTO) {
        EventDTO saved = saveEvent(eventDTO);
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @GetMapping("/getAllEvents")
    public List<EventDTO> getAllEvents() {
        log.info("REST request to get all Events");
        List<Event> events = eventServices.retrieveAllEvents();
        List<EventDTO> dtos = EventMapper.toEventDTOList(events);
        dtos.forEach(this::enrichInstanceMetadata);
        return dtos;
    }

    @GetMapping
    @RateLimiter(name = "eventService", fallbackMethod = "rateLimitListFallback")
    public List<EventDTO> listEvents() {
        return getAllEvents();
    }

    @GetMapping("/rate-limit-test")
    @RateLimiter(name = "eventService", fallbackMethod = "rateLimitTestFallback")
    public ResponseEntity<Map<String, Object>> rateLimitTest() {
        Integer port = resolveServerPort();
        String instanceId = resolveInstanceId(port);
        return ResponseEntity.ok(Map.of(
                "status", "OK",
                "message", "Requête acceptée par le RateLimiter eventService",
                "instanceId", instanceId,
                "port", port != null ? port : 8081
        ));
    }

    @GetMapping("/resilient/{id}")
    @CircuitBreaker(name = "eventService", fallbackMethod = "eventResilientFallback")
    @Retry(name = "eventService")
    public ResponseEntity<Object> getEventResilient(@PathVariable("id") int idEvent) {
        return ResponseEntity.ok(getEventById(idEvent));
    }

    public List<EventDTO> rateLimitListFallback(Throwable ex) {
        log.warn("RateLimiter eventService déclenché sur listEvents: {}", ex.getMessage());
        throw new RateLimitExceededException("Trop de requêtes : RateLimiter eventService (5 req/s) dépassé");
    }

    public ResponseEntity<Map<String, Object>> rateLimitTestFallback(Throwable ex) {
        log.warn("RateLimiter eventService déclenché sur rate-limit-test: {}", ex.getMessage());
        throw new RateLimitExceededException("Trop de requêtes : RateLimiter eventService (5 req/s) dépassé");
    }

    public ResponseEntity<Object> eventResilientFallback(int idEvent, Throwable ex) {
        log.warn("Fallback CircuitBreaker/Retry sur event-service pour id={}: {}", idEvent, ex.getMessage());
        return ResponseEntity.ok(Map.of(
                "status", "FALLBACK",
                "message", "Service événement indisponible : " + ex.getMessage(),
                "eventId", idEvent,
                "fallbackUsed", true
        ));
    }

    @GetMapping("/getEvent/{id}")
    public EventDTO getEventById(@PathVariable("id") int idEvent) {
        log.info("REST request to get Event by ID: {}", idEvent);
        Event event = eventServices.retrieveEvent(idEvent);
        if (event == null) {
            throw new ResourceNotFoundException("Événement introuvable avec l'ID : " + idEvent);
        }
        return enrichInstanceMetadata(EventMapper.toEventDTO(event));
    }

    @GetMapping("/{id}")
    public EventDTO findEventById(@PathVariable("id") int idEvent) {
        return getEventById(idEvent);
    }

    @PutMapping("/updateEvent")
    public EventDTO updateEvent(@RequestBody EventDTO eventDTO) {
        log.info("REST request to update Event ID: {}", eventDTO != null ? eventDTO.getIdEvent() : null);
        Event event = EventMapper.toEventEntity(eventDTO);
        Event updated = eventServices.updateEvent(event);
        return enrichInstanceMetadata(EventMapper.toEventDTO(updated));
    }

    @PutMapping("/{id}")
    public EventDTO updateEventById(@PathVariable("id") int idEvent, @Valid @RequestBody EventDTO eventDTO) {
        eventDTO.setIdEvent(idEvent);
        return updateEvent(eventDTO);
    }

    @DeleteMapping("/deleteEvent/{id}")
    public void deleteEvent(@PathVariable("id") int idEvent) {
        log.info("REST request to delete Event ID: {}", idEvent);
        eventServices.deleteEvent(idEvent);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeEvent(@PathVariable("id") int idEvent) {
        deleteEvent(idEvent);
    }

    private EventDTO enrichInstanceMetadata(EventDTO dto) {
        if (dto == null) {
            return null;
        }
        Integer port = resolveServerPort();
        String instanceId = resolveInstanceId(port);
        dto.setPort(port);
        dto.setInstanceId(instanceId);
        return dto;
    }

    private String resolveInstanceId(Integer port) {
        return environment != null
                ? environment.getProperty("eureka.instance.instance-id", applicationName + ":" + port)
                : applicationName + ":" + port;
    }

    private Integer resolveServerPort() {
        if (environment == null) {
            return null;
        }
        String portStr = environment.getProperty("local.server.port",
                environment.getProperty("server.port", "8081"));
        try {
            return Integer.parseInt(portStr);
        } catch (NumberFormatException e) {
            return 8081;
        }
    }
}
