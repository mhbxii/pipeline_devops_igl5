package tn.esprit.reservationservice.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import tn.esprit.reservationservice.dto.EventRemoteDTO;

import java.util.List;

@FeignClient(name = "event-service")
public interface EventServiceClient {

    @GetMapping("/events/{id}")
    EventRemoteDTO getEventById(@PathVariable("id") Integer id);

    @GetMapping("/events")
    List<EventRemoteDTO> getAllEvents();
}
