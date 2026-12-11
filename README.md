# Events Project - Microservices

Application de gestion d'événements construite avec Spring Boot et Spring Cloud. Le projet regroupe des services indépendants pour les événements, les réservations et le traitement CQRS, avec découverte de services, configuration centralisée et API Gateway.

## Architecture

- **Config Server** et **Eureka Server** : configuration et découverte des services.
- **API Gateway** : point d'entrée HTTP et routage vers les services.
- **Event Service** : gestion des événements, avec deux instances pour les tests de load balancing.
- **Reservation Service** : réservations et mécanismes de résilience.
- **Event CQRS Service** : commandes, projections de lecture et historique avec Axon.
- **Frontend React** : console de démonstration et de tests.
- **Infrastructure locale** : MySQL, Axon Server, Prometheus, Grafana et Zipkin.

Les principales fonctions incluent la résilience avec Resilience4j, l'équilibrage de charge, les scénarios de chaos engineering, l'observabilité et le traitement CQRS/Event Sourcing.

## Prérequis

- Docker Desktop avec Docker Compose
- Git
- Java 17 et Maven 3.8+ si vous souhaitez compiler ou tester les services en dehors de Docker

## Démarrage avec Docker Compose

Depuis la racine du depot, dans PowerShell :

```powershell
docker compose -f docker\docker-compose.yml up --build -d
docker compose -f docker\docker-compose.yml ps
```

Le premier demarrage construit les images et peut prendre plusieurs minutes.

| Composant | Adresse |
|---|---|
| Console frontend | http://localhost:5173 |
| API Gateway | http://localhost:8085 |
| Eureka | http://localhost:8761 |
| Config Server | http://localhost:8888 |
| Prometheus | http://localhost:9090 |
| Grafana | http://localhost:3000 |
| Zipkin | http://localhost:9411 |
| Axon Server | http://localhost:8024 |
| MySQL (evenements / reservations / CQRS) | localhost:3307 / 3308 / 3309 |

Pour la démonstration locale, les identifiants par défaut du Gateway sont `demo` / `demo`, et ceux de Grafana `admin` / `admin`. Remplacez-les avant toute utilisation dans un environnement exposé.

Pour arrêter les conteneurs sans supprimer les données persistantes :

```powershell
docker compose -f docker\docker-compose.yml down
```

N'ajoutez pas `-v` si vous souhaitez conserver les volumes de données.

> **Attention :** les scénarios de panne réelle donnent au service de réservation un accès au socket Docker local. Utilisez cette configuration uniquement pour des démonstrations locales et ne l'exposez pas sur un serveur.

## Compilation et tests

Depuis la racine du depot :

```powershell
.\mvnw.cmd clean verify
```

Pour construire le frontend separement :

```powershell
cd frontend
npm ci
npm run build
```

## Documentation

- [Guide de demarrage et de demonstration](docs/guide-demonstration.md)
- [Guide de test de l'application](docs/guide-test-application.md)
- [Documentation technique](docs/documentation-technique.md)
- [Infrastructure et deploiement](INFRA-README.md)
