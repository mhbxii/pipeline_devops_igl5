package tn.esprit.eventcqrsservice.query.projection;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.axonframework.config.ProcessingGroup;
import org.axonframework.eventhandling.EventHandler;
import org.axonframework.queryhandling.QueryHandler;
import org.springframework.stereotype.Component;
import tn.esprit.eventcqrsservice.event.EventCreatedEvent;
import tn.esprit.eventcqrsservice.event.EventDeletedEvent;
import tn.esprit.eventcqrsservice.event.EventUpdatedEvent;
import tn.esprit.eventcqrsservice.query.GetAllEventsQuery;
import tn.esprit.eventcqrsservice.query.GetEventByIdQuery;
import tn.esprit.eventcqrsservice.query.model.EventReadEntity;
import tn.esprit.eventcqrsservice.query.repository.EventReadRepository;

import java.util.List;

/**
 * Projection CQRS synchronisant les événements Axon vers la table de lecture MySQL.
 */
@Slf4j
@Component
@ProcessingGroup("event-projection")
@RequiredArgsConstructor
public class EventProjection {

    private final EventReadRepository repository;

    @EventHandler
    public void on(EventCreatedEvent event) {
        log.info("Projection EventCreatedEvent id={}", event.getId());
        EventReadEntity entity = EventReadEntity.builder()
                .id(event.getId())
                .titre(event.getTitre())
                .description(event.getDescription())
                .dateDebut(event.getDateDebut())
                .dateFin(event.getDateFin())
                .cout(event.getCout())
                .capacite(event.getCapacite())
                .build();
        repository.save(entity);
    }

    @EventHandler
    public void on(EventUpdatedEvent event) {
        log.info("Projection EventUpdatedEvent id={}", event.getId());
        repository.findById(event.getId()).ifPresent(existing -> {
            existing.setTitre(event.getTitre());
            existing.setDescription(event.getDescription());
            existing.setDateDebut(event.getDateDebut());
            existing.setDateFin(event.getDateFin());
            existing.setCout(event.getCout());
            existing.setCapacite(event.getCapacite());
            repository.save(existing);
        });
    }

    @EventHandler
    public void on(EventDeletedEvent event) {
        log.info("Projection EventDeletedEvent id={}", event.getId());
        repository.deleteById(event.getId());
    }

    @QueryHandler
    public List<EventReadEntity> handle(GetAllEventsQuery query) {
        return repository.findAll();
    }

    @QueryHandler
    public EventReadEntity handle(GetEventByIdQuery query) {
        return repository.findById(query.getId()).orElse(null);
    }
}
