package tn.esprit.reservationservice.service;

import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.ratelimiter.annotation.RateLimiter;
import io.github.resilience4j.retry.annotation.Retry;
import io.github.resilience4j.timelimiter.TimeLimiter;
import io.github.resilience4j.timelimiter.TimeLimiterConfig;
import io.github.resilience4j.timelimiter.TimeLimiterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import tn.esprit.reservationservice.client.BadUrlClient;
import tn.esprit.reservationservice.client.EventServiceClient;
import tn.esprit.reservationservice.dto.EventRemoteDTO;
import tn.esprit.reservationservice.exception.InvalidEventDataException;

import java.time.Duration;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * Passerelle résiliente vers event-service appliquant CircuitBreaker, Retry, RateLimiter et TimeLimiter.
 */
@Slf4j
@Service
public class ResilientEventGateway {

    private final EventServiceClient eventServiceClient;
    private final BadUrlClient badUrlClient;
    private final TimeLimiterRegistry timeLimiterRegistry;
    private final CircuitBreakerRegistry circuitBreakerRegistry;
    private final ExecutorService executor = Executors.newCachedThreadPool();

    // Compteur par thread permettant d'observer le nombre réel de tentatives Retry par requête
    private final ThreadLocal<AtomicInteger> currentAttempts = ThreadLocal.withInitial(AtomicInteger::new);

    @Autowired
    public ResilientEventGateway(
            EventServiceClient eventServiceClient,
            @Autowired(required = false) BadUrlClient badUrlClient,
            @Autowired(required = false) TimeLimiterRegistry timeLimiterRegistry,
            @Autowired(required = false) CircuitBreakerRegistry circuitBreakerRegistry) {
        this.eventServiceClient = eventServiceClient;
        this.badUrlClient = badUrlClient;
        this.timeLimiterRegistry = timeLimiterRegistry;
        this.circuitBreakerRegistry = circuitBreakerRegistry;
    }

    public void resetAttempts() {
        currentAttempts.get().set(0);
    }

    public int getAndClearAttempts() {
        int val = currentAttempts.get().get();
        currentAttempts.remove();
        return val;
    }

    public String getCircuitBreakerState() {
        if (circuitBreakerRegistry == null) {
            return "UNKNOWN";
        }
        return circuitBreakerRegistry.circuitBreaker("eventService").getState().name();
    }

    @CircuitBreaker(name = "eventService", fallbackMethod = "fetchEventFallback")
    @Retry(name = "eventService")
    public EventRemoteDTO fetchEventWithResilience(Integer eventId) throws Exception {
        int attempt = currentAttempts.get().incrementAndGet();
        log.debug("Tentative #{} d'appel vers event-service pour eventId={}", attempt, eventId);

        EventRemoteDTO event = executeWithTimeLimiter(() -> eventServiceClient.getEventById(eventId));
        validateRemoteEvent(event);
        return event;
    }

    @CircuitBreaker(name = "eventService", fallbackMethod = "fetchBadUrlFallback")
    @Retry(name = "eventService")
    public EventRemoteDTO fetchFromBadUrlWithResilience() throws Exception {
        int attempt = currentAttempts.get().incrementAndGet();
        log.debug("Tentative #{} d'appel vers BadUrlClient", attempt);
        if (badUrlClient == null) {
            throw new IllegalStateException("BadUrlClient non disponible");
        }
        return executeWithTimeLimiter(badUrlClient::getEventFromBadUrl);
    }

    public EventRemoteDTO fetchBadUrlFallback(Throwable throwable) {
        return fetchEventFallback(-1, throwable);
    }

    @CircuitBreaker(name = "eventService", fallbackMethod = "fetchAllEventsFallback")
    @Retry(name = "eventService")
    public List<EventRemoteDTO> fetchAllEventsWithResilience() throws Exception {
        currentAttempts.get().incrementAndGet();
        return executeWithTimeLimiter(eventServiceClient::getAllEvents);
    }

    @RateLimiter(name = "eventService", fallbackMethod = "rateLimiterFallback")
    public ResponseEntity<Map<String, Object>> callEventWithRateLimiter(Integer eventId) {
        EventRemoteDTO event = eventServiceClient.getEventById(eventId);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", "OK");
        body.put("httpStatus", 200);
        body.put("message", "Requête acceptée par le RateLimiter");
        body.put("fallbackUsed", false);
        body.put("event", event);
        body.put("instanceId", event != null ? event.getInstanceId() : null);
        body.put("port", event != null ? event.getPort() : null);
        return ResponseEntity.ok(body);
    }

    public ResponseEntity<Map<String, Object>> rateLimiterFallback(Integer eventId, Throwable throwable) {
        log.warn("RateLimiter eventService déclenché pour eventId={}: {}", eventId, throwable.getMessage());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", "FALLBACK");
        body.put("httpStatus", HttpStatus.TOO_MANY_REQUESTS.value());
        body.put("message", "Rate limit dépassé : maximum 5 requêtes/seconde autorisées");
        body.put("fallbackUsed", true);
        body.put("eventId", eventId);
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(body);
    }

    public EventRemoteDTO fetchEventFallback(Integer eventId, Throwable throwable) {
        log.warn("Fallback activé pour fetchEventWithResilience(eventId={}): {}", eventId, throwable.getMessage());
        return EventRemoteDTO.builder()
                .idEvent(eventId != null ? eventId : -1)
                .titre("Événement indisponible (Fallback)")
                .description("Service événement indisponible")
                .cout(0f)
                .capacite(0)
                .fallback(true)
                .fallbackMessage("Service événement indisponible : " + throwable.getMessage())
                .build();
    }

    public List<EventRemoteDTO> fetchAllEventsFallback(Throwable throwable) {
        log.warn("Fallback activé pour fetchAllEventsWithResilience: {}", throwable.getMessage());
        return List.of(EventRemoteDTO.builder()
                .idEvent(-1)
                .titre("Mode dégradé (Fallback)")
                .description("Service événement indisponible : " + throwable.getMessage())
                .fallback(true)
                .fallbackMessage("Service événement indisponible")
                .build());
    }

    public <T> T executeWithTimeLimiter(Supplier<T> supplier) throws Exception {
        TimeLimiter timeLimiter = resolveTimeLimiter();
        return timeLimiter.executeFutureSupplier(
                () -> CompletableFuture.supplyAsync(supplier, executor));
    }

    private TimeLimiter resolveTimeLimiter() {
        if (timeLimiterRegistry != null) {
            return timeLimiterRegistry.timeLimiter("eventService");
        }
        return TimeLimiter.of(TimeLimiterConfig.custom()
                .timeoutDuration(Duration.ofSeconds(5))
                .cancelRunningFuture(true)
                .build());
    }

    /**
     * Valide la cohérence métier d'un événement reçu d'un service distant.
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
            throw new InvalidEventDataException("Données événement corrompues : capacité négative ou nulle (" + event.getCapacite() + ")");
        }
        if (event.getDateFin() != null && event.getDateFin().isBefore(LocalDate.now())) {
            throw new InvalidEventDataException("Données événement corrompues : date de fin déjà passée (" + event.getDateFin() + ")");
        }
        if (event.getDateDebut() != null && event.getDateFin() != null
                && event.getDateDebut().isAfter(event.getDateFin())) {
            throw new InvalidEventDataException("Données événement corrompues : dateDebut postérieure à dateFin");
        }
    }
}
