package tn.esprit.eventcqrsservice.aggregate;

import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.axonframework.commandhandling.CommandHandler;
import org.axonframework.eventsourcing.EventSourcingHandler;
import org.axonframework.modelling.command.AggregateIdentifier;
import org.axonframework.modelling.command.AggregateLifecycle;
import org.axonframework.spring.stereotype.Aggregate;
import tn.esprit.eventcqrsservice.command.CreateEventCommand;
import tn.esprit.eventcqrsservice.command.DeleteEventCommand;
import tn.esprit.eventcqrsservice.command.UpdateEventCommand;
import tn.esprit.eventcqrsservice.event.EventCreatedEvent;
import tn.esprit.eventcqrsservice.event.EventDeletedEvent;
import tn.esprit.eventcqrsservice.event.EventUpdatedEvent;

import java.time.LocalDate;

/**
 * Agrégat Event (Event Sourcing avec Axon Framework).
 */
@Slf4j
@Aggregate
@NoArgsConstructor
public class EventAggregate {

    @AggregateIdentifier
    private String id;
    private String titre;
    private String description;
    private LocalDate dateDebut;
    private LocalDate dateFin;
    private float cout;
    private int capacite;
    private boolean deleted;

    @CommandHandler
    public EventAggregate(CreateEventCommand command) {
        validateEventCommand(command.getTitre(), command.getCapacite(), command.getDateDebut(), command.getDateFin());

        AggregateLifecycle.apply(EventCreatedEvent.builder()
                .id(command.getId())
                .titre(command.getTitre())
                .description(command.getDescription())
                .dateDebut(command.getDateDebut())
                .dateFin(command.getDateFin())
                .cout(command.getCout())
                .capacite(command.getCapacite())
                .build());
    }

    @CommandHandler
    public void handle(UpdateEventCommand command) {
        if (deleted) {
            throw new IllegalStateException("Impossible de modifier un événement supprimé : " + id);
        }
        validateEventCommand(command.getTitre(), command.getCapacite(), command.getDateDebut(), command.getDateFin());

        AggregateLifecycle.apply(EventUpdatedEvent.builder()
                .id(command.getId())
                .titre(command.getTitre())
                .description(command.getDescription())
                .dateDebut(command.getDateDebut())
                .dateFin(command.getDateFin())
                .cout(command.getCout())
                .capacite(command.getCapacite())
                .build());
    }

    @CommandHandler
    public void handle(DeleteEventCommand command) {
        if (deleted) {
            throw new IllegalStateException("Événement déjà supprimé : " + id);
        }
        AggregateLifecycle.apply(EventDeletedEvent.builder()
                .id(command.getId())
                .build());
    }

    @EventSourcingHandler
    public void on(EventCreatedEvent event) {
        this.id = event.getId();
        this.titre = event.getTitre();
        this.description = event.getDescription();
        this.dateDebut = event.getDateDebut();
        this.dateFin = event.getDateFin();
        this.cout = event.getCout();
        this.capacite = event.getCapacite();
        this.deleted = false;
    }

    @EventSourcingHandler
    public void on(EventUpdatedEvent event) {
        this.titre = event.getTitre();
        this.description = event.getDescription();
        this.dateDebut = event.getDateDebut();
        this.dateFin = event.getDateFin();
        this.cout = event.getCout();
        this.capacite = event.getCapacite();
    }

    @EventSourcingHandler
    public void on(EventDeletedEvent event) {
        this.deleted = true;
    }

    private void validateEventCommand(String titre, int capacite, LocalDate dateDebut, LocalDate dateFin) {
        if (titre == null || titre.isBlank()) {
            throw new IllegalArgumentException("Le titre de l'événement ne peut pas être vide");
        }
        if (capacite <= 0) {
            throw new IllegalArgumentException("La capacité doit être strictement positive (> 0)");
        }
        if (dateDebut == null || dateFin == null) {
            throw new IllegalArgumentException("Les dates de début et de fin sont obligatoires");
        }
        if (dateDebut.isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("La date de début doit être aujourd'hui ou dans le futur");
        }
        if (dateFin.isBefore(dateDebut)) {
            throw new IllegalArgumentException("La date de fin ne peut pas être antérieure à la date de début");
        }
    }
}
