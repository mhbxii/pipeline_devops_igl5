package tn.esprit.reservationservice.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import tn.esprit.reservationservice.dto.EventRemoteDTO;

/**
 * Client Feign pointant volontairement vers une URL invalide pour simuler une erreur réseau.
 */
@FeignClient(name = "bad-url-client", url = "${chaos.bad-url:http://localhost:59999}")
public interface BadUrlClient {

    @GetMapping("/events/1")
    EventRemoteDTO getEventFromBadUrl();
}
