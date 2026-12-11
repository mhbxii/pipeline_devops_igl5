# Guide de démarrage et de démonstration

## Démarrer toute l'architecture

Prérequis : Docker Desktop avec Docker Compose, ports libres `3000`, `3307`–`3309`, `5173`, `8081`–`8085`, `8024`, `8124`, `8761`, `8888`, `9090` et `9411`.

Depuis la racine du dépôt :

```powershell
docker compose -f docker/docker-compose.yml up --build -d
docker compose -f docker/docker-compose.yml ps
```

Le premier démarrage construit les modules Spring et l'image frontend et peut prendre plusieurs minutes. Les deux instances `event-service` partagent leur serveur MySQL `events_mysql_event`; `reservation-service` et `event-cqrs-service` ont chacun leur propre serveur et volume. Les ports hôte MySQL sont respectivement `3307`, `3308` et `3309`.

| Interface | URL |
|---|---|
| Console de tests | http://localhost:5173 |
| Gateway | http://localhost:8085 |
| MySQL événement / réservation / CQRS | `localhost:3307` / `3308` / `3309` |
| Eureka | http://localhost:8761 |
| Config Server | http://localhost:8888 |
| Prometheus | http://localhost:9090 |
| Grafana | http://localhost:3000 |
| Zipkin | http://localhost:9411 |
| Axon Server | http://localhost:8024 |

La console utilise l'authentification HTTP Basic du Gateway. Valeurs pédagogiques par défaut : `demo` / `demo`. Elles peuvent être remplacées avant le démarrage via `GATEWAY_AUTH_USERNAME` et `GATEWAY_AUTH_PASSWORD`; ne pas utiliser les valeurs de démonstration en production. La console garde les identifiants dans le `sessionStorage` du navigateur courant.

Grafana utilise par défaut `admin` / `admin` (variables `GRAFANA_USER` et `GRAFANA_PASSWORD`). Les valeurs par défaut de démonstration ne sont pas adaptées à un environnement exposé.

### Migrer les données de l'ancien serveur MySQL partagé

Si l'ancien conteneur `events_mysql` contient déjà les bases, ne le supprimez pas et ne lancez pas `docker compose down -v`. Faites d'abord une sauvegarde par schéma; les commandes suivantes sont à lancer dans PowerShell depuis la racine du dépôt, avec l'ancien conteneur encore actif :

```powershell
docker exec events_mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysqldump -uroot --single-transaction --databases event_db > /tmp/event_db.sql'
docker exec events_mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysqldump -uroot --single-transaction --databases reservation_db > /tmp/reservation_db.sql'
docker exec events_mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysqldump -uroot --single-transaction --databases event_cqrs_db > /tmp/event_cqrs_db.sql'
docker cp events_mysql:/tmp/event_db.sql .\event_db.sql
docker cp events_mysql:/tmp/reservation_db.sql .\reservation_db.sql
docker cp events_mysql:/tmp/event_cqrs_db.sql .\event_cqrs_db.sql
docker compose -f docker/docker-compose.yml up -d mysql-event mysql-reservation mysql-cqrs
docker cp .\event_db.sql events_mysql_event:/tmp/migration.sql
docker exec events_mysql_event sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" < /tmp/migration.sql'
docker cp .\reservation_db.sql events_mysql_reservation:/tmp/migration.sql
docker exec events_mysql_reservation sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" < /tmp/migration.sql'
docker cp .\event_cqrs_db.sql events_mysql_cqrs:/tmp/migration.sql
docker exec events_mysql_cqrs sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" < /tmp/migration.sql'
docker compose -f docker/docker-compose.yml up --build -d
# Après vérification des services et des données migrées :
docker stop events_mysql
```

Conservez les fichiers SQL jusqu'à vérification des données et de la santé des services. L'ancien conteneur est arrêté, pas supprimé; son volume `docker_mysql_data` n'est pas réutilisé par les nouveaux services et reste disponible tant qu'il n'est pas supprimé explicitement.

Pour arrêter sans supprimer les données persistantes :

```powershell
docker compose -f docker/docker-compose.yml down
```

Ne pas ajouter `-v` sauf si la suppression des volumes MySQL, Grafana et Axon est voulue.

## Vérifier la résilience depuis le frontend

1. Ouvrir la console, saisir les identifiants Gateway, puis cliquer sur **Connexion**.
2. **Vue d'ensemble** vérifie les services enregistrés et leur état Actuator.
3. Dans **Laboratoire de pannes**, le bouton **Appeler le service résilient** appelle réellement `reservation-service` pour l'ID d'événement choisi et affiche la réponse ou le fallback. Il n'injecte pas de panne.
4. Les cartes de défaillance injectent une panne réelle dans Docker ou MySQL, appellent `reservation-service`, puis restaurent la ressource affectée.
5. **Charge & Rate Limit** répartit des appels entre les instances et envoie 12 requêtes concurrentes pour visualiser les réponses `2xx` et `429`.
6. **CQRS / Axon** crée un événement par commande, recharge le modèle de lecture MySQL et affiche l'historique Axon.
7. Le **Journal** conserve les requêtes et leurs résultats pendant la session du navigateur. Les métriques et traces sont inspectables dans Prometheus, Grafana et Zipkin.

### Déclencher les pannes réelles depuis l'interface

Les boutons de la version actuelle du frontend appellent `POST /api/reservations/chaos/real/{scenario}`. Le backend injecte réellement la panne, teste le chemin résilient, puis restaure la ressource dans un bloc `finally` :

- **Indisponibilité** : arrête les deux instances `event-service`, appelle le résilient, puis les redémarre.
- **Latence** : ajoute 6000 ms de délai réseau aux deux instances Event avec `tc netem`, appelle le résilient, puis supprime la règle.
- **Réponse corrompue** : modifie temporairement `capacite=-1` dans MySQL Event, appelle le résilient, puis restaure la capacité initiale.
- **Erreur URL** : appelle la mauvaise URL configurée pour produire réellement une erreur de connexion.
- **Dépendance indisponible** : arrête `mysql-event`, appelle le résilient, puis redémarre MySQL.

Si l'interface affiche encore **« Simuler une défaillance »** ou annonce une panne simulée, elle utilise une ancienne image. Depuis la racine du dépôt, reconstruire et redémarrer les services concernés, puis actualiser le navigateur :

```powershell
docker compose -f docker\docker-compose.yml up --build -d reservation-service frontend event-service-1 event-service-2
```

Ces opérations sont exécutées côté `reservation-service` par des commandes Docker locales. Pour les autoriser, le fichier Compose monte `/var/run/docker.sock` dans `reservation-service`, installe le client Docker dans son image et autorise `NET_ADMIN` sur les instances Event.

Cette capacité est réservée à un environnement local de démonstration. Monter le socket Docker donne un accès administrateur sur Docker et ne doit pas être activé sur un environnement exposé à Internet.

### Résultats attendus des scénarios

Les tests déclenchés depuis les cartes de la version actuelle sont **réels**. Le résultat du scénario affiche `fallbackUsed`, le nombre de tentatives, la durée et l'état du Circuit Breaker. Les commandes manuelles ci-dessous constituent une alternative si les pannes doivent être injectées séparément du frontend.

| Panne réelle | Injection manuelle | Résultat à observer |
|---|---|---|
| Indisponibilité | `docker compose -f docker/docker-compose.yml stop event-service-1 event-service-2` | Appeler `/api/reservations/events/1` via l'interface; le fallback doit être retourné. Restaurer avec `start`. |
| Erreur réseau | Déconnecter les deux conteneurs Event du réseau Docker (commandes ci-dessous) | La requête résiliente échoue/réessaie puis utilise le fallback; reconnecter avant de continuer. |
| Latence > 5 s | Activer le compose de test et appliquer `tc netem` ci-dessous | La réponse réelle dépasse le TimeLimiter de 5 s; le frontend affiche le fallback. |
| Données persistées erronées | Mettre temporairement `capacite=-1` dans `event_db.event` sur `events_mysql_event` | L'appel réel par `reservation-service` détecte l'incohérence et retourne un fallback; restaurer exactement la capacité sauvegardée. |
| MySQL indisponible | `docker compose -f docker/docker-compose.yml stop mysql-reservation` | **Vue d'ensemble** indique la dépendance indisponible; redémarrer ensuite le serveur. |

#### Procédures réelles et réversibles (PowerShell)

**Panne réseau** — le nom du réseau est détecté depuis le conteneur, ce qui évite de supposer le nom du projet Compose :

```powershell
$network = docker inspect events_event_service_1 --format '{{range $name, $value := .NetworkSettings.Networks}}{{$name}}{{end}}'
docker network disconnect $network events_event_service_1
docker network disconnect $network events_event_service_2
# Tester dans le frontend, puis restaurer :
docker network connect $network events_event_service_1
docker network connect $network events_event_service_2
docker compose -f docker/docker-compose.yml restart event-service-1 event-service-2
```

**Latence réseau réelle** — l'override ajoute `NET_ADMIN` uniquement aux instances Event pendant ce test. `iproute2` est inclus dans leur image; aucune capacité privilégiée n'est activée par défaut.

```powershell
docker compose -f docker/docker-compose.yml -f docker/docker-compose.chaos.yml up --build -d event-service-1 event-service-2
docker exec events_event_service_1 tc qdisc add dev eth0 root netem delay 6000ms
docker exec events_event_service_2 tc qdisc add dev eth0 root netem delay 6000ms
# Dans le frontend, ouvrir Laboratoire de pannes et cliquer « Appeler le service résilient ».
docker exec events_event_service_1 tc qdisc del dev eth0 root
docker exec events_event_service_2 tc qdisc del dev eth0 root
docker compose -f docker/docker-compose.yml up -d event-service-1 event-service-2
```

**Donnée persistée invalide** — cette manipulation modifie temporairement une vraie ligne. Sauvegardez la valeur avant l'UPDATE et restaurez-la à la fin :

```powershell
$dbPassword = if ($env:MYSQL_ROOT_PASSWORD) { $env:MYSQL_ROOT_PASSWORD } else { 'root' }
$oldCapacity = docker exec events_mysql_event mysql -N -uroot "-p$dbPassword" -D event_db -e "SELECT capacite FROM event WHERE id_event=1"
docker exec events_mysql_event mysql -uroot "-p$dbPassword" -D event_db -e "UPDATE event SET capacite=-1 WHERE id_event=1"
# Dans le frontend, vérifier l'événement 1 avec « Appeler le service résilient ».
docker exec events_mysql_event mysql -uroot "-p$dbPassword" -D event_db -e "UPDATE event SET capacite=$oldCapacity WHERE id_event=1"
```

Si l'ID `1` n'existe pas, choisissez un ID existant et utilisez-le dans les trois commandes. Ne laissez pas la capacité invalide après le test.

Restaurer une base arrêtée :

```powershell
docker compose -f docker/docker-compose.yml start mysql-reservation
```

Les procédures supposent que le frontend est déjà authentifié. Les fautes de latence exigent les images reconstruites après le changement du `Dockerfile`.

Pour consulter les logs d'un service :

```powershell
docker compose -f docker/docker-compose.yml logs -f event-service-1 reservation-service
```

## Lancer uniquement le frontend en développement

Depuis `frontend/` :

```powershell
npm install
npm run dev
```

Le backend doit être accessible sur `http://localhost:8085`. `VITE_GATEWAY_URL` permet de changer cette adresse. Pour vérifier le typage et produire le bundle :

```powershell
npm run build
```

La collection Postman associée se trouve dans [postman_collection.json](./postman_collection.json).



