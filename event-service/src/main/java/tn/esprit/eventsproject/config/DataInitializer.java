package tn.esprit.eventsproject.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import tn.esprit.eventsproject.entities.Event;
import tn.esprit.eventsproject.entities.Logistics;
import tn.esprit.eventsproject.entities.Participant;
import tn.esprit.eventsproject.entities.Tache;
import tn.esprit.eventsproject.repositories.EventRepository;
import tn.esprit.eventsproject.repositories.LogisticsRepository;
import tn.esprit.eventsproject.repositories.ParticipantRepository;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;

/**
 * Initialise des données de test au démarrage si la base event_db est vide.
 */
@Slf4j
@Component
@Profile("!test")
@RequiredArgsConstructor
public class DataInitializer implements CommandLineRunner {

    private final EventRepository eventRepository;
    private final ParticipantRepository participantRepository;
    private final LogisticsRepository logisticsRepository;

    @Override
    public void run(String... args) {
        if (eventRepository.count() > 0) {
            return;
        }

        Logistics log1 = logisticsRepository.save(new Logistics(0, "Scène & Sonorisation", true, 450f, 2));
        Logistics log2 = logisticsRepository.save(new Logistics(0, "Projecteurs 4K", true, 200f, 3));

        Event e1 = Event.builder()
                .titre("Conférence Architecture Microservices")
                .description("Conférence Architecture Microservices")
                .dateDebut(LocalDate.now().plusDays(15))
                .dateFin(LocalDate.now().plusDays(17))
                .cout(150.0f)
                .capacite(120)
                .logistics(new HashSet<>(Set.of(log1)))
                .build();

        Event e2 = Event.builder()
                .titre("Workshop Spring Cloud & Résilience")
                .description("Workshop Spring Cloud & Résilience")
                .dateDebut(LocalDate.now().plusDays(30))
                .dateFin(LocalDate.now().plusDays(31))
                .cout(90.0f)
                .capacite(60)
                .logistics(new HashSet<>(Set.of(log2)))
                .build();

        Event e3 = Event.builder()
                .titre("Hackathon Cloud & CQRS Axon")
                .description("Hackathon Cloud & CQRS Axon")
                .dateDebut(LocalDate.now().plusDays(45))
                .dateFin(LocalDate.now().plusDays(47))
                .cout(50.0f)
                .capacite(200)
                .build();

        e1 = eventRepository.save(e1);
        e2 = eventRepository.save(e2);
        eventRepository.save(e3);

        Participant organisateur = new Participant();
        organisateur.setNom("Tounsi");
        organisateur.setPrenom("Ahmed");
        organisateur.setTache(Tache.ORGANISATEUR);
        organisateur.setEvents(new HashSet<>(Set.of(e1, e2)));
        participantRepository.save(organisateur);

        log.info("Données initiales créées dans event_db : {} événements", eventRepository.count());
    }
}
