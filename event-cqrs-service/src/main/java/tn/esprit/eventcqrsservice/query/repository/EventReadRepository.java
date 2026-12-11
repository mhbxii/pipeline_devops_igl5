package tn.esprit.eventcqrsservice.query.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import tn.esprit.eventcqrsservice.query.model.EventReadEntity;

public interface EventReadRepository extends JpaRepository<EventReadEntity, String> {
}
