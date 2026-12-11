# Guide de test de l'application

Ce guide décrit le démarrage de l'application avec Docker Compose, les tests de résilience disponibles dans l'interface et l'interprétation de leurs résultats. Les commandes sont destinées à PowerShell depuis la racine du dépôt.

## 1. Prérequis

- Docker Desktop démarré avec Docker Compose.
- Les ports nécessaires libres, notamment `3000`, `5173`, `8081` à `8085`, `8761`, `8888` et `9090`.
- Pour les scénarios de panne réelle lancés depuis l'interface, le service `reservation-service` doit pouvoir accéder au socket Docker. Le fichier Compose le monte dans le conteneur. Cette configuration donne un accès puissant à Docker : utilisez-la uniquement dans un environnement local de test, jamais sur un serveur exposé.

## 2. Démarrer les conteneurs

Depuis la racine du dépôt :

```powershell
docker compose -f docker\docker-compose.yml up --build -d
docker compose -f docker\docker-compose.yml ps
```

Le premier démarrage construit les images et peut prendre plusieurs minutes. Attendez que les services soient démarrés avant de lancer les tests. Pour consulter les journaux de démarrage :

```powershell
docker compose -f docker\docker-compose.yml logs --tail 100 config-server eureka-server event-service-1 event-service-2 reservation-service api-gateway
```

Interfaces disponibles :

| Outil | Adresse | Identifiants de démonstration |
|---|---|---|
| Console de test | http://localhost:5173 | `demo` / `demo` pour le Gateway |
| Prometheus | http://localhost:9090 | Aucun |
| Grafana | http://localhost:3000 | `admin` / `admin` |
| Eureka | http://localhost:8761 | Aucun |

Les identifiants par défaut sont uniquement destinés à la démonstration locale.

## 3. Vérifier le fonctionnement normal

1. Ouvrez http://localhost:5173.
2. Saisissez `demo` comme utilisateur et mot de passe, puis cliquez sur **Connexion**.
3. Dans **Vue d'ensemble**, vérifiez que les services sont découverts et que leur état est `UP`.
4. Dans **Laboratoire de pannes**, choisissez l'ID `1`. Il est utilisé par le scénario de corruption des données et est créé automatiquement si la table `event` est vide au démarrage d'`event-service`.
5. Cliquez sur **Appeler le service résilient**. Sans panne, l'appel doit réussir et ne pas utiliser de fallback.

Si les services ne sont pas encore `UP`, attendez un peu et actualisez la vue. Vous pouvez également vérifier les cibles de collecte dans Prometheus : ouvrez **Status → Targets** et vérifiez que les cibles ont l'état `UP`.

### Vérifier ou créer l'événement de test

Au premier démarrage, `event-service` insère automatiquement trois événements dans `event_db` si la table `event` est vide. Vérifiez que l'événement `1` existe :

```powershell
$dbPassword = if ($env:MYSQL_ROOT_PASSWORD) { $env:MYSQL_ROOT_PASSWORD } else { 'root' }
docker exec events_mysql_event mysql -N -uroot "-p$dbPassword" -D event_db -e "SELECT id_event, titre, capacite FROM event ORDER BY id_event;"
```

Si MySQL est arrêté, démarrez-le d'abord :

```powershell
docker compose -f docker\docker-compose.yml up -d mysql-event
```

Si l'ID `1` n'est pas présent, cette commande ajoute un événement de test avec des dates futures et une capacité valide. `INSERT IGNORE` évite de remplacer une ligne qui existe déjà avec cet ID : dans ce cas, aucune nouvelle ligne n'est insérée et l'événement existant n'est pas modifié.

```powershell
docker exec events_mysql_event mysql -uroot "-p$dbPassword" -D event_db -e "INSERT IGNORE INTO event (id_event, titre, description, date_debut, date_fin, cout, capacite) VALUES (1, 'Evenement de test', 'Evenement pour le laboratoire de resilience', DATE_ADD(CURDATE(), INTERVAL 15 DAY), DATE_ADD(CURDATE(), INTERVAL 16 DAY), 50, 100);"
```

Relancez ensuite la commande `SELECT` pour confirmer que l'événement `1` existe et que sa capacité est positive. Laissez cette capacité valide avant d'utiliser **Appeler le service résilient** ou le scénario **Réponse corrompue**.

## 4. Tester les défaillances

Dans **Laboratoire de pannes**, lancez les scénarios un par un avec les boutons **Lancer la panne réelle**. Chaque scénario perturbe réellement une ressource locale, teste l'appel résilient puis tente de restaurer la ressource. Attendez le résultat avant de lancer le scénario suivant.

**Après un scénario réel, il est normal que tous les conteneurs soient de nouveau démarrés** : le service de test restaure les instances Event ou MySQL avant de retourner le résultat. Pour observer les événements Docker, ouvrez un second PowerShell avant de cliquer sur le scénario :

```powershell
docker events --filter container=events_event_service_1
```

Arrêtez l'observation avec `Ctrl+C` après le test. Pour une panne réelle d'indisponibilité, les événements doivent montrer l'arrêt puis le redémarrage du conteneur.

Si l'interface affiche **« Simuler une défaillance »**, **« Lancer le scénario »** ou précise que `DB_DOWN` ne coupe pas MySQL, elle utilise une ancienne image qui ne fait qu'injecter une erreur applicative. Depuis la racine du dépôt, reconstruisez les images et actualisez le navigateur :

```powershell
docker compose -f docker\docker-compose.yml up --build -d reservation-service frontend event-service-1 event-service-2
```

| Scénario | Action effectuée | Résultat attendu |
|---|---|---|
| **Indisponibilité du service** | Arrête les deux conteneurs `event-service`. | Échecs et tentatives Retry, puis réponse de fallback. |
| **Latence > 5 secondes** | Ajoute 6 secondes de délai réseau aux instances Event. | Le TimeLimiter (5 s) provoque un fallback ; la durée est visible dans le résultat. |
| **Réponse corrompue** | Met temporairement à `-1` la capacité de l'événement `id_event=1` dans MySQL Event. | La validation détecte la donnée invalide et le service retourne un fallback. La capacité est ensuite restaurée. |
| **Erreur réseau / URL** | Appelle un client Feign configuré sur une adresse invalide. | Échec de connexion, nouvelles tentatives, puis fallback. |
| **Dépendance indisponible** | Arrête temporairement le conteneur MySQL Event. | Échec de l'appel Event, puis fallback. MySQL est ensuite redémarré. |

Le scénario **Réponse corrompue** nécessite que l'événement `1` existe dans la base `event_db`. Pour vérifier sa présence avant le test :

```powershell
docker exec events_mysql_event mysql -N -uroot -proot -D event_db -e "SELECT id_event FROM event ORDER BY id_event;"
```

Cette commande suppose le mot de passe MySQL de démonstration `root`. Si vous avez défini `MYSQL_ROOT_PASSWORD`, remplacez `-proot` par le mot de passe correspondant. Si aucun événement `1` n'existe, ne lancez pas ce scénario avant d'avoir créé les données de test.

### Lire le résultat dans la console

Après un scénario, regardez le panneau **Résultat du scénario** :

- **FALLBACK** et `fallbackUsed: true` : l'appel distant a échoué et la réponse dégradée a été utilisée. C'est le résultat attendu pour les scénarios de panne.
- **Tentatives** : nombre d'appels effectués pendant le test. La configuration `maxAttempts: 3` signifie trois appels au total, appel initial compris.
- **Durée** : temps total mesuré pour le scénario, en millisecondes.
- **Circuit Breaker** : `CLOSED` signifie qu'il accepte les appels ; `OPEN` qu'il les bloque temporairement ; `HALF_OPEN` qu'il teste la récupération.
- **Message** : indique le résultat ou la cause du fallback.

Le champ `Code de résultat réel` décrit l'issue métier du scénario (par exemple `503` pour un fallback). Il est dans le contenu JSON du résultat ; il ne signifie pas nécessairement que l'endpoint de test lui-même a répondu avec ce code HTTP.

Un seul scénario en échec ne garantit pas que le Circuit Breaker passe immédiatement à `OPEN` : il doit atteindre le nombre minimal d'appels et le seuil d'échecs configurés. En état `OPEN`, il attend 10 secondes avant de passer en `HALF_OPEN` et de permettre des appels de vérification.

## 5. Tester le Rate Limiter

1. Dans la console, ouvrez **Charge & Rate Limit**.
2. Lancez le test de charge fourni.
3. Vérifiez le nombre d'appels acceptés et refusés.

La limite configurée est de 5 appels par seconde. Les appels qui dépassent la limite peuvent retourner `429 Too Many Requests` ou une réponse de fallback indiquant le rejet. Dans l'interface, examinez les codes HTTP et le champ `fallbackUsed`.

## 6. Interpréter Prometheus et Grafana

### Prometheus

Ouvrez http://localhost:9090, sélectionnez **Graph**, saisissez une requête et cliquez sur **Execute**. L'onglet **Table** montre les valeurs actuelles ; **Graph** montre leur évolution.

- Vérifier si les cibles sont accessibles :
  ```promql
  up
  ```
  `1` signifie que Prometheus collecte la cible ; `0` indique qu'elle ne répond pas ou que la collecte échoue.

- Débit de requêtes du service réservation :
  ```promql
  sum(rate(http_server_requests_seconds_count{application="reservation-service"}[1m]))
  ```
  Le résultat est une estimation de requêtes par seconde.

- Latence HTTP p95 :
  ```promql
  histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket{application="reservation-service"}[1m])))
  ```
  Le résultat est en secondes. Une hausse signifie que les 5 % de requêtes les plus lentes prennent davantage de temps.

- Erreurs HTTP 5xx :
  ```promql
  sum by (status) (rate(http_server_requests_seconds_count{application="reservation-service",status=~"5.."}[1m]))
  ```
  Une valeur durablement supérieure à zéro indique des erreurs serveur.

- Activité des retries :
  ```promql
  sum by (kind) (rate(resilience4j_retry_calls_total{name="eventService"}[1m]))
  ```
  Une hausse pendant une panne confirme que des appels sont réessayés.

Les métriques Resilience4j peuvent ne pas encore apparaître avant le premier appel correspondant. Si une requête PromQL ne retourne aucune série, vérifiez d'abord **Status → Targets**, puis les labels et métriques disponibles dans **Graph**.

### Grafana

Ouvrez http://localhost:3000 avec `admin` / `admin`, puis le tableau de bord **Events Microservices - Observabilité & Résilience**. Il présente le débit de requêtes, la latence p95, le Circuit Breaker, les retries, le Rate Limiter et les erreurs 5xx. Après un test, attendez quelques secondes et vérifiez que la plage de temps du dashboard inclut le moment du test.

## Parcours complet : du clic à Grafana

Cette section décrit les boutons de la console, l'action déclenchée et ce qu'il faut observer. La console passe par le Gateway (`http://localhost:8085` dans Docker), puis les services exposent leurs métriques à Prometheus. Prometheus interroge les services toutes les 5 secondes; le dashboard calcule plusieurs courbes sur une fenêtre d'une minute. Après un test, sélectionnez une période récente dans Grafana et attendez quelques secondes avant de conclure.

### Connexion, navigation et état des services

| Bouton / action | Ce qui se passe après le clic | Où vérifier |
|---|---|---|
| **Connexion** | Les identifiants HTTP Basic sont conservés dans le `sessionStorage` du navigateur, puis la console actualise les services et leur santé via le Gateway. | La **Vue d'ensemble** montre les services découverts et leur état. Grafana ne présente pas un événement « connexion » dédié; les requêtes de santé peuvent apparaître dans les métriques HTTP générales. |
| **Vue d'ensemble**, **Laboratoire de pannes**, **Charge & Rate Limit**, **CQRS / Axon**, **Journal** | Change l'onglet affiché dans le navigateur; la navigation seule ne lance pas un scénario. | Aucun panneau Grafana spécifique. |
| **Actualiser l'état** | Interroge le Gateway pour obtenir les instances connues d'Eureka, puis appelle les endpoints Actuator de santé Event, Reservation et CQRS. | La console affiche les états `UP`/`DOWN`. Dans Prometheus, **Status → Targets** indique si les endpoints de métriques sont scrappés; ce n'est pas un contrôle direct de l'état MySQL. |
| Lien **Grafana**, **Prometheus**, **Zipkin** ou **Eureka** | Ouvre l'outil sélectionné dans un nouvel onglet. | Grafana affiche les métriques; Prometheus les métriques brutes et les cibles; Zipkin les traces disponibles; Eureka les instances enregistrées. Ouvrir un lien ne déclenche pas de test. |

### Laboratoire de pannes

| Bouton / action | Parcours après le clic | Résultat et observation |
|---|---|---|
| **Appeler le service résilient** | Envoie l'ID choisi à `reservation-service`, qui appelle `event-service` avec Circuit Breaker, Retry et TimeLimiter, puis valide la réponse. Ce bouton n'injecte aucune panne. | La console affiche la réponse réelle ou le fallback et ajoute la requête au **Journal**. Dans Grafana, observez débit, p95, état du Circuit Breaker et retries. Le panneau 5xx ne reflète que les réponses HTTP réellement en 5xx. |
| **Indisponibilité du service — Lancer la panne réelle** | `reservation-service` arrête les deux conteneurs Event, effectue l'appel résilient, puis les redémarre dans le bloc de restauration. | Attendez un fallback et des retries. Le panneau des cibles Prometheus peut montrer Event indisponible pendant l'arrêt; Grafana peut montrer hausse des retries et de la latence. Le panneau 5xx n'augmente que si une requête HTTP mesurée renvoie réellement un 5xx. |
| **Latence > 5 secondes — Lancer la panne réelle** | Ajoute 6 secondes de délai réseau aux instances Event, teste l'appel (TimeLimiter configuré à 5 s), puis retire la règle réseau. | Attendez un timeout/fallback. Dans Grafana, comparez le p95 et les retries avant, pendant et après le test; le statut métier du fallback ne garantit pas une réponse HTTP 5xx. |
| **Réponse corrompue — Lancer la panne réelle** | Sauvegarde la capacité de l'événement `1`, la modifie temporairement dans MySQL Event, teste la validation côté Reservation, puis restaure la valeur sauvegardée. Gardez l'ID d'événement à `1` pour que l'appel teste bien la ligne modifiée. | La console doit signaler des données invalides et un fallback. Grafana peut montrer les requêtes et retries; la valeur de capacité elle-même se vérifie dans MySQL, pas dans Grafana. |
| **Erreur réseau / URL — Lancer la panne réelle** | Appelle le client Feign configuré sur une adresse volontairement invalide, puis applique la résilience. Aucun conteneur ni aucune donnée MySQL ne sont modifiés. | Attendez l'erreur de connexion, les retries et le fallback. Observez les panneaux de latence et retries. |
| **Dépendance indisponible — Lancer la panne réelle** | Arrête `events_mysql_event`, appelle le service Event à travers Reservation, puis redémarre MySQL même si l'appel échoue. | Le résultat attendu est un fallback; le Circuit Breaker peut passer à `OPEN`. Grafana montre les effets sur les services, mais le dashboard ne surveille pas directement le processus MySQL. Pour confirmer l'arrêt/redémarrage réel, utilisez `docker events --filter container=events_mysql_event` et `docker ps -a --filter name=events_mysql_event`. |

Pour tous les scénarios réels, la console affiche le nom du scénario, le message, le statut, le nombre de tentatives, la durée et les états du Circuit Breaker avant/après. Le bloc JSON détaille aussi `fallbackUsed`. Ces valeurs dans le résultat sont la source la plus directe pour le scénario; les courbes Grafana sont agrégées et peuvent arriver avec quelques secondes de décalage. Le scénario réel est restauré automatiquement, mais vérifiez l'état du conteneur après le test.

**Important pour le panneau 5xx :** le champ `httpStatus: 503` du résultat de scénario est un statut métier contenu dans le JSON. L'endpoint de test peut lui-même répondre en HTTP `200`; dans ce cas, le panneau **Erreurs HTTP 5xx** n'augmente pas, même si `fallbackUsed` vaut `true`. Utilisez le résultat JSON pour confirmer le fallback. Le test Rate Limiter, lui, renvoie réellement HTTP `429` pour les appels refusés.

### Charge et Rate Limiter

| Bouton / action | Ce qui se passe après le clic | Où vérifier |
|---|---|---|
| **Tester la répartition** | Envoie le nombre demandé d'appels successifs (limité côté serveur à 100) au client Event; chaque réponse est comptée par instance. | Le tableau du résultat montre succès, échecs, durée et port/instance. Le panneau Grafana **Requêtes par instance** permet de comparer le trafic reçu par les deux instances. |
| **Envoyer 12 requêtes en parallèle** | Envoie 12 appels concurrents au endpoint Rate Limiter de Reservation. La limite configurée est de 5 appels par seconde; les appels refusés répondent normalement en `429`. | La console affiche le nombre accepté/refusé et le détail des 12 réponses. Dans Grafana, observez **Appels rejetés par Rate Limiter**. Le résultat exact est dans la console; une courbe `rate()` agrégée sur une minute ne constitue pas un décompte instantané. |

### CQRS / Axon et journal

| Bouton / action | Ce qui se passe après le clic | Où vérifier |
|---|---|---|
| **Envoyer la commande** | Envoie une commande de création à `event-cqrs-service`; Axon la traite, publie l'événement et met à jour la projection de lecture persistée dans MySQL CQRS. | La console montre l'identifiant et le statut, puis recharge la liste de lecture. Grafana peut afficher le débit, la latence et les erreurs HTTP du service CQRS; il ne montre pas le contenu métier de la commande. |
| **Recharger les lectures** / **Charger** | Demande la liste de la projection CQRS à `event-cqrs-service`. La projection peut apparaître avec un léger délai après une commande. | Vérifiez la table de lecture dans la console. Grafana ne confirme pas la présence d'une ligne particulière. |
| **Lire l'historique Axon** | Interroge l'Event Store avec l'identifiant fourni et affiche les événements associés. | L'historique et ses payloads sont affichés dans la console; Grafana ne présente pas le détail des événements Axon. |
| **Effacer le journal** | Efface uniquement les entrées du journal en mémoire dans l'onglet courant du navigateur. Cela ne supprime ni métriques Prometheus ni traces Zipkin. | Grafana et Prometheus ne changent pas; le journal sera repeuplé par les prochains appels consignés. |

### Lire le dashboard Grafana après une action

Le tableau de bord provisionné contient ces panneaux :

- **Taux de requêtes par service** : débit HTTP collecté, en requêtes par seconde.
- **Latence HTTP p95** : latence du 95e percentile, en secondes; une hausse pendant un test de latence est attendue.
- **État du Circuit Breaker** : état métrique de `eventService`; comparez-le avec `circuitBreakerBefore` et `circuitBreakerAfter` du résultat affiché.
- **Retries Resilience4j** : taux de retries ventilé par service et résultat; il peut rester vide avant le premier appel résilient.
- **Appels rejetés par Rate Limiter** : réponses `429` et permissions disponibles.
- **Erreurs HTTP 5xx par service** : taux des réponses HTTP réellement en 5xx; un fallback sérialisé dans une réponse HTTP 200 n'apparaît pas comme 5xx.
- **Requêtes par instance** : nombre de requêtes reçues par chacune des instances Event.

Grafana n'est pas une chronologie exacte de chaque clic : ses panneaux agrègent les métriques et leurs courbes peuvent ne pas afficher un test très bref immédiatement. Pour suivre un appel individuel, utilisez **Résultat du scénario** et **Journal** dans la console; pour confirmer un arrêt Docker, utilisez `docker events`; pour le détail d'une requête distribuée, utilisez Zipkin. Le dashboard ne scrape pas MySQL directement, car aucun exporteur MySQL n'est configuré dans ce Compose.

## 7. Arrêter l'application

Pour arrêter les conteneurs tout en conservant les volumes de données :

```powershell
docker compose -f docker\docker-compose.yml down
```

Ne rajoutez pas `-v` sauf si vous souhaitez supprimer les volumes persistants, notamment les bases MySQL, Grafana et Axon.

Si un conteneur n'a pas été restauré après une interruption, vérifiez son état avec `docker compose -f docker\docker-compose.yml ps`, puis redémarrez uniquement le conteneur concerné, par exemple :

```powershell
docker compose -f docker\docker-compose.yml start event-service-1 event-service-2 mysql-event
```

Pour davantage de procédures manuelles, consultez le [guide de démonstration](./guide-demonstration.md).
