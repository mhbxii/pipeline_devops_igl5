package tn.esprit.eventcqrsservice.aggregate;

import org.axonframework.test.aggregate.AggregateTestFixture;
import org.axonframework.test.aggregate.FixtureConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tn.esprit.eventcqrsservice.command.CreateEventCommand;
import tn.esprit.eventcqrsservice.command.DeleteEventCommand;
import tn.esprit.eventcqrsservice.command.UpdateEventCommand;
import tn.esprit.eventcqrsservice.event.EventCreatedEvent;
import tn.esprit.eventcqrsservice.event.EventDeletedEvent;
import tn.esprit.eventcqrsservice.event.EventUpdatedEvent;

import java.time.LocalDate;

class EventAggregateTest {

    private FixtureConfiguration<EventAggregate> fixture;

    @BeforeEach
    void setUp() {
        fixture = new AggregateTestFixture<>(EventAggregate.class);
    }

    @Test
    @DisplayName("CreateEventCommand valide émet EventCreatedEvent")
    void createEvent_valid_emitsEventCreatedEvent() {
        LocalDate d1 = LocalDate.now().plusDays(5);
        LocalDate d2 = LocalDate.now().plusDays(7);

        fixture.givenNoPriorActivity()
                .when(CreateEventCommand.builder()
                        .id("evt-1")
                        .titre("Conférence Axon")
                        .description("CQRS et Event Sourcing")
                        .dateDebut(d1)
                        .dateFin(d2)
                        .cout(200f)
                        .capacite(150)
                        .build())
                .expectSuccessfulHandlerExecution()
                .expectEvents(EventCreatedEvent.builder()
                        .id("evt-1")
                        .titre("Conférence Axon")
                        .description("CQRS et Event Sourcing")
                        .dateDebut(d1)
                        .dateFin(d2)
                        .cout(200f)
                        .capacite(150)
                        .build());
    }

    @Test
    @DisplayName("CreateEventCommand avec titre vide lève IllegalArgumentException")
    void createEvent_emptyTitle_throwsException() {
        fixture.givenNoPriorActivity()
                .when(CreateEventCommand.builder()
                        .id("evt-2")
                        .titre("   ")
                        .dateDebut(LocalDate.now().plusDays(1))
                        .dateFin(LocalDate.now().plusDays(2))
                        .capacite(50)
                        .build())
                .expectException(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("CreateEventCommand avec capacité <= 0 lève IllegalArgumentException")
    void createEvent_nonPositiveCapacity_throwsException() {
        fixture.givenNoPriorActivity()
                .when(CreateEventCommand.builder()
                        .id("evt-3")
                        .titre("Atelier")
                        .dateDebut(LocalDate.now().plusDays(1))
                        .dateFin(LocalDate.now().plusDays(2))
                        .capacite(0)
                        .build())
                .expectException(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("CreateEventCommand avec date passée lève IllegalArgumentException")
    void createEvent_pastDate_throwsException() {
        fixture.givenNoPriorActivity()
                .when(CreateEventCommand.builder()
                        .id("evt-4")
                        .titre("Atelier Passé")
                        .dateDebut(LocalDate.now().minusDays(2))
                        .dateFin(LocalDate.now().plusDays(1))
                        .capacite(20)
                        .build())
                .expectException(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("UpdateEventCommand sur un agrégat existant émet EventUpdatedEvent")
    void updateEvent_emitsEventUpdatedEvent() {
        LocalDate d1 = LocalDate.now().plusDays(5);
        LocalDate d2 = LocalDate.now().plusDays(6);

        fixture.given(EventCreatedEvent.builder()
                        .id("evt-5")
                        .titre("Initial")
                        .description("Initial")
                        .dateDebut(d1)
                        .dateFin(d2)
                        .cout(100f)
                        .capacite(50)
                        .build())
                .when(UpdateEventCommand.builder()
                        .id("evt-5")
                        .titre("Modifié")
                        .description("Modifié")
                        .dateDebut(d1)
                        .dateFin(d2.plusDays(1))
                        .cout(150f)
                        .capacite(80)
                        .build())
                .expectSuccessfulHandlerExecution()
                .expectEvents(EventUpdatedEvent.builder()
                        .id("evt-5")
                        .titre("Modifié")
                        .description("Modifié")
                        .dateDebut(d1)
                        .dateFin(d2.plusDays(1))
                        .cout(150f)
                        .capacite(80)
                        .build());
    }

    @Test
    @DisplayName("DeleteEventCommand émet EventDeletedEvent et interdit les modifications suivantes")
    void deleteEvent_andRejectSubsequentUpdate() {
        LocalDate d1 = LocalDate.now().plusDays(5);
        LocalDate d2 = LocalDate.now().plusDays(6);

        fixture.given(EventCreatedEvent.builder()
                        .id("evt-6")
                        .titre("À supprimer")
                        .dateDebut(d1)
                        .dateFin(d2)
                        .capacite(10)
                        .build())
                .when(new DeleteEventCommand("evt-6"))
                .expectSuccessfulHandlerExecution()
                .expectEvents(new EventDeletedEvent("evt-6"));

        fixture.given(
                        EventCreatedEvent.builder().id("evt-6").titre("À supprimer").dateDebut(d1).dateFin(d2).capacite(10).build(),
                        new EventDeletedEvent("evt-6"))
                .when(UpdateEventCommand.builder()
                        .id("evt-6")
                        .titre("Tentative")
                        .dateDebut(d1)
                        .dateFin(d2)
                        .capacite(20)
                        .build())
                .expectException(IllegalStateException.class);
    }
}
