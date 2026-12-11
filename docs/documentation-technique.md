# Documentation technique du projet

## Architecture Microservices avec Spring Cloud

**Projet :** Events Project Microservices  
**Matière :** Architecture des composants — Section GL5  
**Technologies principales :** Java 17, Spring Boot 3.2.5, Spring Cloud 2023.0.1, Maven, Docker, MySQL, Axon, Resilience4j, Prometheus, Grafana et Zipkin

---

## Table des matières

1. [Objectifs du projet](#1-objectifs-du-projet)
2. [Vue globale de l'architecture](#2-vue-globale-de-larchitecture)
3. [Services d'infrastructure](#3-services-dinfrastructure)
4. [Microservices métiers](#4-microservices-métiers)
5. [Communication entre les services](#5-communication-entre-les-services)
6. [Configuration centralisée](#6-configuration-centralisée)
7. [Découverte et enregistrement](#7-découverte-et-enregistrement)
8. [API Gateway et sécurité](#8-api-gateway-et-sécurité)
9. [Bases de données](#9-bases-de-données)
10. [Résilience avec Resilience4j](#10-résilience-avec-resilience4j)
11. [Gestion des défaillances](#11-gestion-des-défaillances)
12. [Load Balancing](#12-load-balancing)
13. [CQRS et Axon Framework](#13-cqrs-et-axon-framework)
14. [Observabilité](#14-observabilité)
15. [Frontend de démonstration](#15-frontend-de-démonstration)
16. [Conteneurisation Docker](#16-conteneurisation-docker)
17. [Tests automatisés](#17-tests-automatisés)
18. [CI/CD, Kubernetes et Terraform](#18-cicd-kubernetes-et-terraform)
19. [Démarrage de l'application](#19-démarrage-de-lapplication)
20. [Démonstration des fonctionnalités](#20-démonstration-des-fonctionnalités)
21. [Résultats obtenus](#21-résultats-obtenus)
22. [Livrables du dépôt](#22-livrables-du-dépôt)

---

## 1. Objectifs du projet

Le projet a pour objectif de transformer une application de gestion d'événements initialement monolithique en une architecture distribuée composée de microservices autonomes.

Les objectifs principaux sont :

- Centraliser la configuration avec Config Server.
- Découvrir dynamiquement les services avec Eureka.
- Exposer les fonctionnalités via une API Gateway.
- Séparer les responsabilités métier entre plusieurs microservices.
- Utiliser une base de données indépendante pour chaque domaine.
- Communiquer entre services via REST, OpenFeign et Spring Cloud LoadBalancer.
- Appliquer la résilience avec Retry, Circuit Breaker, Rate Limiter et TimeLimiter.
- Mesurer et tracer les requêtes avec Micrometer, Prometheus, Grafana et Zipkin.
- Implémenter CQRS et Event Sourcing avec Axon Server.
- Déployer l'ensemble avec Docker Compose.
- Fournir une interface React permettant de démontrer les fonctionnalités.

---

## 2. Vue globale de l'architecture

```mermaid
flowchart LR
    User[Utilisateur / Postman / Frontend]
    Gateway[API Gateway :8085]
    Eureka[Eureka Server :8761]
    Config[Config Server :8888]
    Event1[Event Service instance 1 :8081]
    Event2[Event Service instance 2 :8082]
    Reservation[Reservation Service :8083]
    CQRS[Event CQRS Service :8084]
    EventDB[(event_db)]
    ReservationDB[(reservation_db)]
    CQRSDB[(event_cqrs_db)]
    Axon[Axon Server :8024/8124]
    Prometheus[Prometheus :9090]
    Grafana[Grafana :3000]
    Zipkin[Zipkin :9411]

    User --> Gateway
    Gateway --> Eureka
    Gateway --> Event1
    Gateway --> Event2
    Gateway --> Reservation
    Gateway --> CQRS
    Config --> Gateway
    Config --> Eureka
    Config --> Event1
    Config --> Event2
    Config --> Reservation
    Config --> CQRS
    Reservation -->|OpenFeign| Eureka
    Eureka --> Event1
    Eureka --> Event2
    Event1 --> EventDB
    Event2 --> EventDB
    Reservation --> ReservationDB
    CQRS --> CQRSDB
    CQRS --> Axon
    Gateway -. métriques .-> Prometheus
    Event1 -. métriques .-> Prometheus
    Event2 -. métriques .-> Prometheus
    Reservation -. métriques .-> Prometheus
    CQRS -. métriques .-> Prometheus
    Prometheus --> Grafana
    Gateway -. traces .-> Zipkin
    Event1 -. traces .-> Zipkin
    Event2 -. traces .-> Zipkin
    Reservation -. traces .-> Zipkin
    CQRS -. traces .-> Zipkin
```

---

## 3. Services d'infrastructure

### 3.1 Config Server

- **Module :** `config-server`
- **Port interne :** `8888`
- **Rôle :** centraliser les configurations des applications.
- **Source :** dossier `config-repo`.
- **Configurations fournies :** ports, bases de données, Eureka, routes Gateway, Resilience4j, Swagger et tracing.

Le Config Server évite de dupliquer les paramètres dans chaque service. Il permet également de modifier certaines propriétés sans recompilation.

### 3.2 Eureka Server

- **Module :** `eureka-server`
- **Port :** `8761`
- **Rôle :** registre central des microservices.

Chaque service s'enregistre auprès d'Eureka. Eureka permet ainsi :

- la découverte dynamique ;
- la détection des instances disponibles ;
- l'équilibrage de charge entre plusieurs instances ;
- la résolution des noms tels que `event-service` au lieu d'adresses IP fixes.

### 3.3 API Gateway

- **Module :** `api-gateway`
- **Port interne :** `8080`
- **Port Docker exposé :** `8085`

La Gateway est le point d'entrée unique du système. Elle route les requêtes vers les services selon les préfixes suivants :

| Préfixe externe | Microservice |
|---|---|
| `/api/events/**` | `event-service` |
| `/api/reservations/**` | `reservation-service` |
| `/api/cqrs/**` | `event-cqrs-service` |

Elle fournit également :

- une protection HTTP Basic ;
- le contrôle CORS pour le frontend ;
- le routage dynamique avec `lb://` ;
- l'accès aux Actuator des services ;
- une API permettant d'observer les services enregistrés.

---

## 4. Microservices métiers

### 4.1 Event Service

- **Module :** `event-service`
- **Instances :** `event-service-1` et `event-service-2`
- **Ports :** `8081` et `8082`
- **Base :** `event_db`
- **Responsabilité :** gestion du domaine Événement.

Fonctionnalités :

- CRUD des événements ;
- gestion des participants ;
- gestion de la logistique ;
- affectation des participants ;
- affectation de la logistique ;
- recherche de logistique par période ;
- simulation de pannes ;
- exposition des instances et des paramètres Load Balancing ;
- métriques Actuator et traces Zipkin.

Les deux instances utilisent la même base `event_db`. Elles ont des identifiants Eureka distincts afin d'être routées séparément.

### 4.2 Reservation Service

- **Module :** `reservation-service`
- **Port :** `8083`
- **Base :** `reservation_db`
- **Responsabilité :** gestion des réservations.

Fonctionnalités :

- création de réservation ;
- consultation des réservations ;
- suppression d'une réservation ;
- consultation des événements distants ;
- communication avec `event-service` par OpenFeign ;
- Rate Limiter dédié aux tests de charge ;
- Testeur de Load Balancing ;
- scénario Bad URL ;
- validation des réponses reçues ;
- méthode Fallback en cas d'indisponibilité.

### 4.3 Event CQRS Service

- **Module :** `event-cqrs-service`
- **Port :** `8084`
- **Base :** `event_cqrs_db`
- **Responsabilité :** gestion des événements avec CQRS et Event Sourcing.

Fonctionnalités :

- création d'événements par commande ;
- modification d'événements ;
- suppression d'événements ;
- publication d'événements Axon ;
- projection des données vers MySQL ;
- consultation du modèle de lecture ;
- consultation de l'historique Axon.

---

## 5. Communication entre les services

Deux modes de communication sont utilisés :

### 5.1 Communication synchrone

`reservation-service` communique avec `event-service` à l'aide d'OpenFeign.

Exemple conceptuel :

```java
@FeignClient(name = "event-service")
public interface EventServiceClient {
    EventRemoteDTO getEventById(Integer eventId);
    List<EventRemoteDTO> getAllEvents();
}
```

Spring Cloud LoadBalancer résout le nom `event-service` vers une instance enregistrée dans Eureka.

### 5.2 Communication REST via la Gateway

Le frontend, Postman et les utilisateurs externes utilisent les routes HTTP de l'API Gateway. Les clients ne doivent pas dépendre directement des ports internes des microservices.

---

## 6. Configuration centralisée

Les configurations sont stockées dans `config-repo` :

- `application.yml` : configuration commune Eureka, Actuator, Prometheus, tracing et Zipkin.
- `api-gateway.yml` : routes et sécurité Gateway.
- `event-service.yml` : MySQL, Resilience4j et chaos.
- `reservation-service.yml` : MySQL, OpenFeign, Retry, Circuit Breaker, Rate Limiter et TimeLimiter.
- `event-cqrs-service.yml` : MySQL et Axon.
- `eureka-server.yml` : configuration du registre Eureka.

---

## 7. Découverte et enregistrement

Tous les microservices métiers s'enregistrent auprès d'Eureka grâce aux dépendances `spring-cloud-starter-netflix-eureka-client`.

Le Load Balancer utilise la liste des instances disponibles sous le nom `event-service`. Les deux instances possèdent des identifiants distincts :

- `event-service:instance-1`
- `event-service:instance-2`

---

## 8. API Gateway et sécurité

L'accès à la Gateway est protégé par HTTP Basic.

Les valeurs pédagogiques par défaut sont :

- utilisateur : `demo`
- mot de passe : `demo`

Ces valeurs peuvent être remplacées par les variables Docker :

- `GATEWAY_AUTH_USERNAME`
- `GATEWAY_AUTH_PASSWORD`

`/actuator/health` est autorisé sans authentification. Les autres opérations nécessitent une authentification.

La configuration CORS autorise le frontend exécuté sur `http://localhost:5173`.

---

## 9. Bases de données

Chaque domaine possède une base indépendante, conformément au principe Database-per-Service.

| Microservice | Base | Port hôte |
|---|---|---|
| Event Service | `event_db` | `3307` |
| Reservation Service | `reservation_db` | `3308` |
| Event CQRS Service | `event_cqrs_db` | `3309` |

Le conteneur MySQL utilise l'utilisateur `root` et un mot de passe configurable avec `MYSQL_ROOT_PASSWORD`.

Les volumes Docker assurent la persistance des données :

- `event_mysql_data`
- `reservation_mysql_data`
- `cqrs_mysql_data`

---

## 10. Résilience avec Resilience4j

La résilience est configurée pour l'identifiant `eventService`.

### 10.1 Retry

- nombre maximal de tentatives : `3`
- pause entre tentatives : `500 ms`

Une requête en échec peut être réessayée jusqu'à trois fois avant d'activer le fallback.

### 10.2 Rate Limiter

- capacité : `5 requêtes`
- période : `1 seconde`
- timeout : `0`

Lorsque la limite est dépassée, le système retourne une réponse HTTP `429`.

### 10.3 Circuit Breaker

Configuration principale :

- taille de fenêtre : `10 appels`
- nombre minimal : `5 appels`
- seuil d'échec : `50 %`
- durée en état ouvert : `10 secondes`
- appels autorisés en demi-ouvert : `3`

Les états possibles sont :

- `CLOSED`
- `OPEN`
- `HALF_OPEN`

### 10.4 TimeLimiter

- timeout : `5 secondes`
- annulation de la tâche future : activée

Si `event-service` ne répond pas suffisamment rapidement, le TimeLimiter déclenche le chemin de résilience.

### 10.5 Fallback

Les réponses dégradées sont matérialisées dans `EventRemoteDTO` ou dans une réponse HTTP avec `fallbackUsed=true`.

Exemples de comportement :

- indisponibilité du service ;
- URL incorrecte ;
- données distantes invalides ;
- latence excessive ;
- dépassement du Rate Limiter.

---

## 11. Gestion des défaillances

Les scénarios suivants ont été intégrés :

| Type de défaillance | Simulation | Résultat |
|---|---|---|
| Indisponibilité | arrêt des deux instances Event | fallback |
| Latence | délai réseau supérieur à 5 secondes | TimeLimiter et fallback |
| Réponse incorrecte | données corrompues ou capacité négative | validation et fallback |
| Mauvaise URL | client vers un hôte invalide | Retry puis fallback |
| Base inaccessible | arrêt de MySQL | état HEALTHDOWN et erreur contrôlée |

Le module `event-service` expose aussi un mode Chaos applicatif permettant de simuler :

- `NONE`
- `LATENCY`
- `ERROR`
- `CORRUPT`
- `DB_DOWN`

Ces simulations sont distinctes des pannes réelles injectées avec Docker ou SQL.

---

## 12. Load Balancing

Spring Cloud LoadBalancer répartit les appels vers les deux instances d'`event-service`.

L'application fournit un endpoint permettant d'exécuter plusieurs appels consécutifs afin d'observer les instances utilisées. Chaque réponse peut contenir :

- `instanceId`
- `port`

Les résultats permettent de vérifier que les deux instances répondent réellement et que Eureka expose toutes les instances disponibles.

---

## 13. CQRS et Axon Framework

### 13.1 Principe CQRS

Le CQRS sépare les opérations d'écriture des opérations de lecture.

- **Command Side :** crée, modifie ou supprime un événement.
- **Query Side :** consulte le modèle de lecture MySQL.
- **Event Sourcing :** Axon conserve les événements produits par les commandes.

### 13.2 Composants Axon

- `CreateEventCommand`
- `UpdateEventCommand`
- `DeleteEventCommand`
- `EventCreatedEvent`
- `EventUpdatedEvent`
- `EventDeletedEvent`
- `EventAggregate`
- `EventProjection`
- `GetAllEventsQuery`
- `GetEventByIdQuery`

### 13.3 Aggregate

`EventAggregate` est annoté avec `@Aggregate`.

Ses méthodes :

- `@CommandHandler` traitent les commandes ;
- `@EventSourcingHandler` reconstruisent l'état à partir des événements ;
- `AggregateLifecycle.apply(...)` publie les événements Axon.

### 13.4 Projection

`EventProjection` écoute les événements Axon avec `@EventHandler` et synchronise une entité MySQL de lecture.

Elle expose les résultats des requêtes avec `@QueryHandler`.

### 13.5 Axon Server

Axon Server est déployé avec Docker :

- port HTTP : `8024`
- port gRPC : `8124`
- mode : `standalone`

Les données sont persistées dans les volumes `axon_data` et `axon_events`.

---

## 14. Observabilité

### 14.1 Spring Boot Actuator

Les services exposent notamment :

- `/actuator/health`
- `/actuator/info`
- `/actuator/metrics`
- `/actuator/prometheus`
- `/actuator/circuitbreakers`
- `/actuator/retries`
- `/actuator/ratelimiters`
- `/actuator/timelimiters`

### 14.2 Micrometer

Micrometer collecte les métriques HTTP, JVM et Resilience4j.

Les informations sont enrichies par le tag :

```yaml
application: <nom-du-microservice>
```

### 14.3 Prometheus

Prometheus écoute les métriques sur `/actuator/prometheus`.

Il scrape tous les microservices toutes les cinq secondes grâce à `docker/prometheus.yml`.

URL : `http://localhost:9090`

### 14.4 Grafana

Grafana utilise Prometheus comme source de données provisionnée automatiquement.

URL : `http://localhost:3000`

Le dashboard `Events Microservices - Observabilité & Résilience` contient :

- requêtes HTTP par service ;
- latence HTTP p95 ;
- état du Circuit Breaker ;
- appels Retry ;
- rejet par le Rate Limiter ;
- erreurs HTTP 5xx ;
- distribution des requêtes entre les instances Event.

Identifiants par défaut :

- utilisateur : `admin`
- mot de passe : `admin`

### 14.5 Zipkin

Zipkin reçoit les traces distribuées produites par Micrometer Tracing.

URL : `http://localhost:9411`

Le projet utilise un taux d'échantillonnage de `100 %`.

Les logs contiennent également le trace ID et le span ID, ce qui permet de suivre une requête de bout en bout.

---

## 15. Frontend de démonstration

Le frontend React/Vite/TypeScript est disponible sur `http://localhost:5173`.

Il permet de démontrer :

- la connexion sécurisée à la Gateway ;
- l'état des services Eureka ;
- les appels aux microservices ;
- les scénarios Chaos ;
- le fallback résilient ;
- le Rate Limiter ;
- le Load Balancing ;
- les commandes et requêtes CQRS ;
- l'historique Axon ;
- les liens vers Prometheus, Grafana, Eureka, Zipkin et Swagger.

Les identifiants peuvent être saisis dans la console, puis sont conservés dans le `sessionStorage` du navigateur.

---

## 16. Conteneurisation Docker

### 16.1 Dockerfile multi-étapes

Le Dockerfile racine utilise Maven 3.9.9 avec Java 17 pour la compilation, puis Eclipse Temurin 17 JRE pour l'exécution.

Il accepte deux arguments :

- `SERVICE_MODULE`
- `SERVICE_PORT`

Cette conception permet de construire tous les modules Spring avec la même image Docker.

### 16.2 Docker Compose

Le fichier principal est `docker/docker-compose.yml`.

Il déploie :

- trois bases MySQL ;
- Axon Server ;
- Zipkin ;
- Config Server ;
- Eureka Server ;
- les deux instances Event ;
- Reservation Service ;
- Event CQRS Service ;
- API Gateway ;
- frontend ;
- Prometheus ;
- Grafana.

### 16.3 Ports exposés

| Composant | Port hôte |
|---|---|
| Frontend | `5173` |
| API Gateway | `8085` |
| Event instance 1 | `8081` |
| Event instance 2 | `8082` |
| Reservation | `8083` |
| CQRS | `8084` |
| Eureka | `8761` |
| Config | `8888` |
| Axon HTTP | `8024` |
| Axon gRPC | `8124` |
| MySQL Event | `3307` |
| MySQL Reservation | `3308` |
| MySQL CQRS | `3309` |
| Prometheus | `9090` |
| Grafana | `3000` |
| Zipkin | `9411` |

---

## 17. Tests automatisés

### 17.1 Frameworks

Les tests utilisent :

- JUnit 5 ;
- Spring Boot Test ;
- MockMvc ;
- Mockito ;
- H2 pour les tests locaux ;
- MockBean ;
- JaCoCo ;
- Axon AggregateTestFixture.

### 17.2 Couverture réalisée

| Module | Nombre de tests |
|---|---:|
| Config Server | 1 |
| Eureka Server | 1 |
| API Gateway | 3 |
| Event Service | 31 |
| Reservation Service | 10 |
| Event CQRS Service | 7 |
| **Total** | **53** |

### 17.3 Types de tests

- tests de contexte Spring ;
- tests unitaires des services ;
- tests avec Mockito ;
- tests de contrôleurs avec MockMvc ;
- tests du mapper ;
- tests Chaos ;
- tests Retry et Fallback ;
- tests du Rate Limiter ;
- tests du Load Balancing ;
- tests des commandes Axon ;
- tests de l'agrégat Axon ;
- tests de projection et contrôleur CQRS.

### 17.4 Résultat Maven

La commande suivante doit réussir :

```powershell
.\mvnw.cmd test
```

Résultat attendu :

```text
BUILD SUCCESS
```

La suite complète ne doit contenir ni échec, ni erreur.

---

## 18. CI/CD, Kubernetes et Terraform

### 18.1 Jenkins

Le `Jenkinsfile` contient les étapes suivantes :

1. Git Checkout.
2. Vérification des outils.
3. Compilation et tests Maven.
4. Archivage des résultats JUnit.
5. Archivage des JAR.
6. Analyse SonarQube.
7. Publication dans Nexus.
8. Téléchargement de l'artifact Nexus.
9. Construction et publication de l'image Docker.
10. Validation Terraform.
11. Planification Terraform.
12. Configuration AWS/EKS.

### 18.2 Nexus

Les artefacts Maven peuvent être publiés dans les dépôts de snapshots ou releases configurés dans le POM parent.

### 18.3 Docker Hub

L'image peut être construite et publiée à partir du pipeline Jenkins.

### 18.4 Kubernetes

Le dossier `k8s` contient des manifests pour :

- namespace ;
- ConfigMap ;
- Secret ;
- MySQL ;
- Deployment ;
- Service.

Les Deployments prévoient plusieurs réplicas, des probes Kubernetes et des limites de ressources.

### 18.5 Terraform

Le dossier `terraform` contient l'infrastructure AWS pour :

- VPC/Subnets existants ;
- Security Groups ;
- cluster EKS ;
- node group ;
- configuration AWS CLI ;
- sorties Terraform.

---

## 19. Démarrage de l'application

### 19.1 Prérequis

- Docker Desktop ;
- Docker Compose ;
- Java 17 ;
- Maven ;
- Node.js pour le développement frontend ;
- ports indiqués dans le guide disponibles.

### 19.2 Construction et démarrage

Depuis la racine du dépôt :

```powershell
docker compose -f docker/docker-compose.yml up --build -d
```

### 19.3 Vérification

```powershell
docker compose -f docker/docker-compose.yml ps
```

### 19.4 Arrêt conservant les données

```powershell
docker compose -f docker/docker-compose.yml down
```

Pour supprimer aussi les volumes :

```powershell
docker compose -f docker/docker-compose.yml down -v
```

Cette suppression n'est pas recommandée lors des démonstrations.

---

## 20. Démonstration des fonctionnalités

### 20.1 Vérification Eureka

Ouvrir `http://localhost:8761` et vérifier que les applications suivantes sont enregistrées :

- `EVENT-SERVICE`
- `RESERVATION-SERVICE`
- `EVENT-CQRS-SERVICE`
- `API-GATEWAY`

### 20.2 Vérification de la Gateway

Ouvrir `http://localhost:8085`.

Les requêtes doivent être authentifiées avec HTTP Basic.

Exemple :

```text
GET /api/events
GET /api/reservations
GET /api/cqrs/events
```

### 20.3 Vérification du Load Balancing

Utiliser plusieurs fois l'endpoint de test LB depuis le frontend ou Postman.

Les réponses doivent alterner entre les deux instances Event.

### 20.4 Vérification du Rate Limiter

Envoyer plus de cinq appels dans une seconde.

Résultat attendu :

- les cinq premiers appels sont acceptés ;
- les appels suivants retournent HTTP `429`.

### 20.5 Vérification du fallback

Arrêter `event-service-1` et `event-service-2`, puis appeler une réservation.

Le système doit :

- réessayer trois fois ;
- attendre 500 ms entre les tentatives ;
- retourner une réponse dégradée ;
- marquer `fallbackUsed=true`.

### 20.6 Vérification CQRS

Depuis la section CQRS du frontend :

1. envoyer une commande de création ;
2. consulter le modèle de lecture ;
3. modifier ou supprimer l'événement ;
4. consulter l'historique Axon.

### 20.7 Vérification Grafana

Dans Grafana :

1. ouvrir le dashboard `Events Microservices - Observabilité & Résilience`.
2. rafraîchir toutes les cinq secondes.
3. générer du trafic depuis le frontend.
4. observer les requêtes, latences, retries, erreurs 429 et 5xx.

### 20.8 Vérification Zipkin

Dans Zipkin :

1. effectuer une requête distribuée ;
2. rechercher les traces ;
3. visualiser la chaîne Gateway → Reservation → Event ;
4. consulter les durées de chaque segment.

---

## 21. Résultats obtenus

Les résultats réalisés sont :

- une architecture complète Spring Cloud ;
- un Config Server opérationnel ;
- un Eureka Server opérationnel ;
- une API Gateway sécurisée ;
- trois domaines métier indépendants ;
- trois bases MySQL indépendantes ;
- deux instances Event pour le Load Balancing ;
- une communication OpenFeign ;
- une implémentation Retry, Circuit Breaker, Rate Limiter et TimeLimiter ;
- des méthodes fallback ;
- des scénarios réels de panne ;
- Prometheus, Grafana et Zipkin ;
- CQRS et Event Sourcing avec Axon ;
- Docker Compose complet ;
- une interface React de démonstration ;
- une suite Maven de 53 tests ;
- les ressources CI/CD Jenkins, Nexus, Kubernetes et Terraform.

---

## 22. Livrables du dépôt

Les principaux livrables sont :

- `config-server/`
- `eureka-server/`
- `api-gateway/`
- `event-service/`
- `reservation-service/`
- `event-cqrs-service/`
- `config-repo/`
- `docker/docker-compose.yml`
- `docker/prometheus.yml`
- `docker/grafana/`
- `frontend/`
- `docs/postman_collection.json`
- `docs/guide-test-application.md`
- `docs/guide-demonstration.md`
- `docs/documentation-technique.md`
- `Jenkinsfile`
- `k8s/`
- `terraform/`
- `pom.xml`

---

## Conclusion

Le projet met en œuvre une architecture microservices complète avec Spring Cloud. Il couvre l'infrastructure, la séparation métier, la communication distribuée, la résilience, l'observabilité, CQRS, Axon, Docker et le déploiement automatisé.

La combinaison des microservices, des outils d'observabilité et des mécanismes de résilience permet de tester concrètement les principales situations de défaillance d'un système distribué et de démontrer son comportement dégradé en conditions contrôlées.
