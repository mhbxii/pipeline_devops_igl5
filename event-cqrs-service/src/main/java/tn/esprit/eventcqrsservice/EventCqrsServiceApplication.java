package tn.esprit.eventcqrsservice;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

@EnableDiscoveryClient
@SpringBootApplication
public class EventCqrsServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(EventCqrsServiceApplication.class, args);
    }
}
