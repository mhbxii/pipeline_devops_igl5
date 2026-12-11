# Audit Technique de l'Existant — `eventsProject` (Phase 0)

Date : 01/12/2026  
Dépôt audité : `eventsProject/` (branche Git `event`, remote `origin`)

> **Document historique :** cet audit décrit l'état initial et son plan de migration; plusieurs écarts ci-dessous ont depuis été implémentés. Pour le lancement actuel, les tests de défaillances, les résultats attendus et les limites connues, consulter [le guide de démonstration](./guide-demonstration.md).

---

## 1. Vue d'ensemble de l'existant

Le projet `eventsProject` est actuellement une **application Spring Boot monolithique** mono-module Maven développée sous `tn.esprit:eventsProject:1.0.0-SNAPSHOT` avec une base de données MySQL unique (`eventsProject`) et une couche d'infrastructure DevOps (Docker, Jenkins, Kubernetes, Terraform).

### 1.1 Stack technique actuelle

| Composant | Version / Détail actuel | Compatibilité cible |
|---|---|---|
| Java (`pom.xml`) | `1.8` (JDK 17.0.12 installé sur l'environnement) | À monter vers **Java 17** |
| Spring Boot | `2.7.6` (EOL) | À monter vers **Spring Boot 3.2.5** |
| Spring Cloud | Absent | À ajouter : **Spring Cloud 2023.0.1** |
| Persistance | `spring-boot-starter-data-jpa`, `javax.persistence.*`, `MySQL8Dialect` | Migration `javax.persistence` → `jakarta.persistence` |
| Base de données | MySQL 8 (`eventsProject`), H2 (tests) | À séparer : `event_db`, `reservation_db`, `event_cqrs_db` |
| Qualité / Tests | JUnit 5, Mockito, JaCoCo `0.8.11` | **28/28 tests passent** (`mvn test` vérifié) |
| Build / CI-CD | Maven Wrapper, `Jenkinsfile`, `Dockerfile`, `docker-compose.yml`, `k8s/`, `terraform/` | Conservés ; un nouveau `/docker/docker-compose.yml` sera dédié à l'architecture microservices + observabilité |
| Frontend | Absent | À créer : React + Vite + TypeScript (port `5173`) |

---

## 2. Inventaire détaillé du code existant

### 2.1 Entités (`tn.esprit.eventsproject.entities`)
- **`Event`** : `idEvent` (`int`, `@GeneratedValue(IDENTITY)`), `description` (`String`), `dateDebut` (`LocalDate`), `dateFin` (`LocalDate`), `cout` (`float`), relation `@ManyToMany(mappedBy = "events") Set<Participant> participants`, `@OneToMany(fetch = FetchType.EAGER) Set<Logistics> logistics`.
- **`Participant`** : `idPart` (`int`), `nom`, `prenom`, `@Enumerated(EnumType.STRING) Tache tache`, `@ManyToMany Set<Event> events`.
- **`Logistics`** : `idLog` (`int`), `description`, `reserve` (`boolean`), `prixUnit` (`float`), `quantite` (`int`).
- **`Tache`** (enum) : `INVITE`, `ORGANISATEUR`, `SERVEUR`, `ANIMATEUR`.

### 2.2 DTOs & Mapper (`tn.esprit.eventsproject.dto`)
- `EventDTO`, `ParticipantDTO`, `LogisticsDTO` (Lombok `@Builder`, `@Getter`, `@Setter`, `@FieldDefaults(PRIVATE)`).
- `EventMapper` : méthodes statiques `toEventEntity`, `toEventDTO`, `toEventDTOList`, `toParticipantEntity`, `toParticipantDTO`, `toLogisticsEntity`, `toLogisticsDTO`, `toLogisticsDTOList`.

### 2.3 Repositories (`tn.esprit.eventsproject.repositories`)
- `EventRepository` : `findByDescription`, `findByDateDebutBetween`, `findByParticipants_NomAndParticipants_PrenomAndParticipants_Tache`.
- `ParticipantRepository`, `LogisticsRepository`.

### 2.4 Services & AOP (`tn.esprit.eventsproject.services`, `tn.esprit.eventsproject.config`)
- `IEventServices` & `EventServicesImpl` :
  - Gestion des participants et affectation aux événements (`addParticipant`, `addAffectEvenParticipant`).
  - Gestion logistique (`addAffectLog`, `getLogisticsDates`).
  - Tâche planifiée `@Scheduled(cron = "*/60 * * * * *") calculCout()` pour l'organisateur `"Tounsi" "Ahmed"`.
  - CRUD complet sur `Event` (`addEvent`, `updateEvent`, `retrieveEvent`, `retrieveAllEvents`, `deleteEvent`).
- `PerformanceAspect` : aspect `@Around` mesurant le temps d'exécution des méthodes du package `services`.

### 2.5 Contrôleur REST (`tn.esprit.eventsproject.controllers.EventRestController`)
Exposé sous `server.servlet.context-path=/events`, `server.port=8089`, `@RequestMapping("event")` :
- `POST /event/addPart`
- `POST /event/addEvent/{id}`
- `POST /event/addEvent`
- `PUT /event/addAffectLog/{description}`
- `GET /event/getLogs/{d1}/{d2}`
- `POST /event/saveEvent`
- `GET /event/getAllEvents`
- `GET /event/getEvent/{id}`
- `PUT /event/updateEvent`
- `DELETE /event/deleteEvent/{id}`

### 2.6 Couverture de tests existante (référence)
Exécution de `mvn test` réalisée lors de l'audit : **28 tests réussis, 0 échec, 0 ignoré** :
- `EventRestControllerTest` : 10 tests unitaires (Mockito)
- `EventMapperTest` : 4 tests unitaires
- `EventServicesImplMockTest` : 8 tests unitaires (Mockito)
- `EventServicesImplTest` : 6 tests d'intégration (`@SpringBootTest`, profil `test` avec H2 en mode MySQL)

---

## 3. Analyse d'écarts et recommandations

### 3.1 Ce qui est réutilisable tel quel (ou quasi-tel quel)
- Le domaine métier (`Event`, `Participant`, `Logistics`, `Tache`), les DTOs et `EventMapper`.
- Les interfaces et implémentations `IEventServices`, `EventServicesImpl`, `EventRepository`, `ParticipantRepository`, `LogisticsRepository`, `PerformanceAspect`.
- Les endpoints existants de `EventRestController` et la suite de 28 tests unitaires/d'intégration comme socle de non-régression pour `event-service`.
- Les manifests existants (`Jenkinsfile`, `k8s/`, `terraform/`) qui restent intacts.

### 3.2 Ce qui doit être modifié
1. **Structure Maven** : passer d'un projet mono-module à un **POM parent multi-modules** regroupant l'infrastructure et les microservices.
2. **Montée de version Java / Spring Boot** :
   - Justification : Spring Boot `2.7.6` (Java 8) est incompatible avec **Spring Cloud 2023.0.x**, **Resilience4j Spring Boot 3 starter**, **Micrometer Tracing Brave/Zipkin** et **Axon 4.9.x**.
   - Montée minimale retenue : **Java 17**, **Spring Boot 3.2.5**, **Spring Cloud 2023.0.1**, **Axon Framework 4.9.3**.
   - Remplacement des imports `javax.persistence.*` par `jakarta.persistence.*` et suppression de `MySQL8Dialect` (auto-détecté par Hibernate 6).
3. **Configuration externalisée** : supprimer les valeurs en dur dans `application.properties` (port `8089`, `context-path=/events`, URL MySQL) et les déplacer dans `config-repo/*.yml`.
   - Suppression du `context-path=/events` au profit de chemins directs + routage Gateway (`/api/events/**`) afin d'exposer `/actuator/**`, `/chaos/**` et `/swagger-ui.html` de façon standard, tout en préservant les routes `/event/**` (et alias `/events/**`).
4. **Enrichissement rétrocompatible de `Event` / `EventDTO`** :
   - Ajout des champs `titre` (optionnel, synchronisable avec `description` si absent) et `capacite` (`Integer`, positif, avec valeur par défaut lors du seeding) afin de supporter les règles métier CQRS (`titre non vide`, `capacité > 0`), les réservations (`reservation-service`) et la simulation de réponse corrompue (`CORRUPT` : date passée, capacité négative, champs null).
   - Tous les constructeurs/builders/tests existants continueront de fonctionner sans régression.
5. **Gestion d'erreurs & Validation** : ajout de `spring-boot-starter-validation` et d'un `GlobalExceptionHandler` (`@RestControllerAdvice`) retournant des réponses JSON uniformes (`timestamp`, `status`, `error`, `message`, `path`), au lieu de retourner `null` ou des traces par défaut.
6. **Bug mineur détecté dans `EventServicesImpl.getLogisticsDates`** : ligne 107, `return null;` interrompt la boucle au premier événement sans logistique ; à corriger/sécuriser tout en vérifiant les tests existants.

### 3.3 Ce qui manque par rapport au cahier des charges
- **Infrastructure Spring Cloud** : `config-server` (`8888`) + `config-repo/`, `eureka-server` (`8761`), `api-gateway` (`8080`).
- **Microservice `reservation-service` (`8083`)** : gestion des réservations, base `reservation_db`, client OpenFeign `@FeignClient(name = "event-service")`, second client `BadUrlClient`, validation des réponses reçues d'`event-service`.
- **Microservice `event-cqrs-service` (`8084`)** : Axon Framework `4.9.x` + Axon Server, commandes, événements, agrégat, projections MySQL (`event_cqrs_db`), queries et endpoint `/history`.
- **Résilience** : Resilience4j (`Retry`, `RateLimiter`, `CircuitBreaker`, `TimeLimiter`, fallbacks).
- **Chaos Engineering** : `ChaosController` + filtre/aspect dans `event-service`, endpoints de test des 5 scénarios dans `reservation-service`.
- **Load Balancing** : Spring Cloud LoadBalancer (round-robin), 2 instances d'`event-service` (`8081` et `8082`) retournant `instanceId` et `port`, endpoint `/reservations/lb-test?calls=10`.
- **Observabilité** : Actuator + Prometheus + Grafana (provisioning automatique datasource + dashboard) + Zipkin (`micrometer-tracing-bridge-brave`, sampling `1.0`, `traceId` dans les logs).
- **Documentation API** : `springdoc-openapi` sur chaque service + collection Postman.
- **Frontend React + Vite + TypeScript (`frontend/`, port `5173`)** : tableau de bord, panneau chaos, lanceur de scénarios, tests Rate Limiter / Load Balancing / Circuit Breaker, interface CQRS, journal temps réel, liens rapides.

### 3.4 Risques identifiés et mesures d'atténuation

| Risque | Impact | Mesure d'atténuation |
|---|---|---|
| **Conflit de port `8081`** : l'ancien `docker-compose.yml` mappe `phpmyadmin` sur `8081:80`, même port que l'instance 1 d'`event-service`. | Impossible de démarrer `event-service` sur `8081` si phpMyAdmin tourne. | Utiliser un nouveau `/docker/docker-compose.yml` dédié (MySQL, Zipkin, Prometheus, Grafana, Axon Server) sans bloquer `8081` (ou déplacer phpMyAdmin sur `8090` si conservé). |
| **Migration Spring Boot 2.7 → 3.2** | Erreurs de compilation `javax.*` et changements Spring MVC / Hibernate 6 / Actuator. | Migration ciblée, passage complet des 28 tests existants dès la Phase 2. |
| **Compatibilité Feign + Resilience4j TimeLimiter** | `@TimeLimiter` exige un type de retour `CompletableFuture` s'il est utilisé en annotation, ou une configuration timeout Feign / `TimeLimiterRegistry`. | Configurer `TimeLimiter` dans `event-service.yml` / `reservation-service.yml` + timeout Feign/HTTP cohérent (`5s`) et wrapper asynchrone ou `TimeLimiter` explicite pour garantir l'interruption au-delà de `5s` lors du test `LATENCY` (`6000ms`). |
| **Validation réponse `CORRUPT` côté `reservation-service`** | Sans validation explicite, Feign désérialise des données invalides (date passée, capacité négative, null) en HTTP 200 sans déclencher CircuitBreaker/Retry. | Valider explicitement le DTO reçu dans `reservation-service` et lever une exception métier/technique prise en compte par Resilience4j afin de déclencher Retry + Fallback (+ CircuitBreaker). |
| **Axon Server + MySQL au démarrage** | `event-cqrs-service` échoue si Axon Server (`8124`) ou MySQL n'est pas encore prêt. | Healthchecks Docker Compose + ordre de démarrage strict dans `start-all.sh` / `start-all.bat`. |

---

## 4. Plan de migration proposé (Phase par Phase)

### Stratégie de découpage du monolithe
Le monolithe `eventsProject` devient le cœur du microservice **`event-service`** (conservation maximale des packages `tn.esprit.eventsproject.*`, des entités `Event`, `Participant`, `Logistics`, `Tache`, des services et des tests). Deux nouveaux microservices autonomes sont ajoutés à ses côtés :
1. **`event-service` (`8081`, `8082`)** — Base `event_db` : CRUD Événements, Participants, Logistique, Chaos Engineering.
2. **`reservation-service` (`8083`)** — Base `reservation_db` : CRUD Réservations, client Feign `event-service`, résilience Resilience4j, validation des réponses, `BadUrlClient`, orchestrateur de tests Chaos & Load Balancing.
3. **`event-cqrs-service` (`8084`)** — Base `event_cqrs_db` : Architecture CQRS / Event Sourcing avec Axon 4.9.x sur le domaine Événement.

### Emplacement des modules
L'architecture multi-modules sera organisée directement dans le dépôt Git `eventsProject/` (ou restructurée à la racine si souhaité — à confirmer avant Phase 1) afin de préserver l'historique Git et d'effectuer un commit atomique par phase :
- `pom.xml` (POM parent multi-modules)
- `config-server/`, `config-repo/`
- `eureka-server/`
- `api-gateway/`
- `event-service/` (issu du code existant `src/`)
- `reservation-service/`
- `event-cqrs-service/`
- `frontend/`
- `docker/`
- `docs/`

### Feuille de route des phases
- **Phase 1 — Infrastructure** : POM parent, `config-server` (`8888`), `config-repo/`, `eureka-server` (`8761`), `api-gateway` (`8080`) avec routes `lb://...` et CORS `5173`.
- **Phase 2 — Microservices Métiers** : Migration `eventsProject` → `event-service` (`event_db`, Boot 3.2 / Java 17, `GlobalExceptionHandler`, Swagger, seeding, 28 tests de non-régression) + création `reservation-service` (`reservation_db`, Feign vers `event-service`, Swagger, seeding).
- **Phase 3 — Résilience (Resilience4j)** : Configuration complète dans `config-repo/event-service.yml` et `reservation-service.yml` (`Retry`, `RateLimiter`, `CircuitBreaker`, `TimeLimiter`), annotations + fallbacks JSON dégradés, endpoints Actuator exposés.
- **Phase 4 — Chaos Engineering** : `ChaosController` + filtre/aspect dans `event-service` (`NONE`, `LATENCY`, `ERROR`, `CORRUPT`, `DB_DOWN`), `BadUrlClient` et endpoint `/reservations/chaos/test/{scenario}` dans `reservation-service`.
- **Phase 5 — Load Balancing** : Spring Cloud LoadBalancer (round-robin), 2 instances `event-service` (`8081` & `8082`) retournant `instanceId` et `port`, `/reservations/lb-test?calls=10`.
- **Phase 6 — Observabilité** : Micrometer + Prometheus, Zipkin (sampling `1.0`, `traceId` dans les logs), `/docker/docker-compose.yml` (MySQL, Zipkin, Prometheus, Grafana, Axon Server), `prometheus.yml` et dashboard Grafana auto-provisionné.
- **Phase 7 — CQRS avec Axon** : `event-cqrs-service` (Commands, Events, `EventAggregate`, Projection MySQL `event_cqrs_db`, Queries, `GET /cqrs/events/{id}/history`).
- **Phase 8 — Frontend React + Vite + TypeScript** : Application `frontend/` (`5173`) avec les 9 onglets demandés appelant exclusivement `http://localhost:8080`.
- **Phase 9 — Tests & Livrables** : Tests unitaires (fallbacks, `AggregateTestFixture`) et d'intégration, `docs/postman_collection.json`, `docs/rapport.md`, `docs/changements.md`, `README.md`, `start-all.sh` / `start-all.bat`, validation bout-en-bout.
