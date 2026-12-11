package tn.esprit.eventcqrsservice.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.axonframework.commandhandling.gateway.CommandGateway;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tn.esprit.eventcqrsservice.command.CreateEventCommand;
import tn.esprit.eventcqrsservice.command.DeleteEventCommand;
import tn.esprit.eventcqrsservice.command.UpdateEventCommand;
import tn.esprit.eventcqrsservice.dto.EventCqrsRequestDTO;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/cqrs/events")
@RequiredArgsConstructor
public class EventCommandController {

    private final CommandGateway commandGateway;

    @PostMapping
    public ResponseEntity<Map<String, Object>> createEvent(@Valid @RequestBody EventCqrsRequestDTO request) {
        String id = UUID.randomUUID().toString();
        CreateEventCommand command = CreateEventCommand.builder()
                .id(id)
                .titre(request.getTitre())
                .description(request.getDescription() != null ? request.getDescription() : request.getTitre())
                .dateDebut(request.getDateDebut())
                .dateFin(request.getDateFin())
                .cout(request.getCout())
                .capacite(request.getCapacite())
                .build();

        commandGateway.sendAndWait(command);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "id", id,
                "status", "CREATED",
                "message", "Événement créé via Axon CommandGateway"
        ));
    }

    @PutMapping("/{id}")
    public ResponseEntity<Map<String, Object>> updateEvent(
            @PathVariable("id") String id,
            @Valid @RequestBody EventCqrsRequestDTO request) {
        UpdateEventCommand command = UpdateEventCommand.builder()
                .id(id)
                .titre(request.getTitre())
                .description(request.getDescription() != null ? request.getDescription() : request.getTitre())
                .dateDebut(request.getDateDebut())
                .dateFin(request.getDateFin())
                .cout(request.getCout())
                .capacite(request.getCapacite())
                .build();

        commandGateway.sendAndWait(command);
        return ResponseEntity.ok(Map.of(
                "id", id,
                "status", "UPDATED",
                "message", "Événement mis à jour via Axon CommandGateway"
        ));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, Object>> deleteEvent(@PathVariable("id") String id) {
        commandGateway.sendAndWait(new DeleteEventCommand(id));
        return ResponseEntity.ok(Map.of(
                "id", id,
                "status", "DELETED",
                "message", "Événement supprimé via Axon CommandGateway"
        ));
    }
}
