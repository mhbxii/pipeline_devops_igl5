package tn.esprit.eventcqrsservice.controller;

import lombok.RequiredArgsConstructor;
import org.axonframework.eventsourcing.eventstore.EventStore;
import org.axonframework.messaging.responsetypes.ResponseTypes;
import org.axonframework.queryhandling.QueryGateway;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tn.esprit.eventcqrsservice.exception.ResourceNotFoundException;
import tn.esprit.eventcqrsservice.query.GetAllEventsQuery;
import tn.esprit.eventcqrsservice.query.GetEventByIdQuery;
import tn.esprit.eventcqrsservice.query.model.EventReadEntity;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/cqrs/events")
@RequiredArgsConstructor
public class EventQueryController {

    private final QueryGateway queryGateway;
    private final EventStore eventStore;

    @GetMapping
    public List<EventReadEntity> getAllEvents() {
        return queryGateway.query(
                new GetAllEventsQuery(),
                ResponseTypes.multipleInstancesOf(EventReadEntity.class)
        ).join();
    }

    @GetMapping("/{id}")
    public EventReadEntity getEventById(@PathVariable("id") String id) {
        EventReadEntity entity = queryGateway.query(
                new GetEventByIdQuery(id),
                ResponseTypes.instanceOf(EventReadEntity.class)
        ).join();
        if (entity == null) {
            throw new ResourceNotFoundException("Événement CQRS introuvable : " + id);
        }
        return entity;
    }

    @GetMapping("/{id}/history")
    public List<Map<String, Object>> getEventHistory(@PathVariable("id") String id) {
        return eventStore.readEvents(id).asStream()
                .map(msg -> {
                    Map<String, Object> entry = new LinkedHashMap<>();
                    entry.put("eventId", msg.getIdentifier());
                    entry.put("eventType", msg.getPayloadType().getSimpleName());
                    entry.put("sequenceNumber", msg.getSequenceNumber());
                    entry.put("timestamp", msg.getTimestamp().toString());
                    entry.put("payload", msg.getPayload());
                    return entry;
                })
                .toList();
    }
}
