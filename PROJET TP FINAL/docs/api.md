# Référence API

Toutes les API sont en JSON (`application/json`), sauf le flux SSE du moniteur
(`text/event-stream`). Les erreurs utilisent le format **Problem Details** (RFC 9457) :

```json
{
  "type": "about:blank",
  "title": "Requete invalide",
  "status": 400,
  "detail": "le graphe est obligatoire",
  "instance": "/api/master/degree"
}
```

---

## 1. Philosophe (`philosopher-service`)

Port par défaut : **8090** (8091-8095 en local).

### `GET /api/philosopher`

Statut complet.

```json
{
  "philosopherId": "P1",
  "mode": "TOKEN",
  "state": "EATING",
  "running": true,
  "meals": 12,
  "lamportClock": 147,
  "lastEventAt": "2026-10-20T10:15:31.456Z",
  "forks": [1, 2],
  "waitingMs": 0,
  "averageWaitMs": 84.5,
  "lastError": "",
  "eventsEmitted": 96
}
```

| Champ | Sens |
|---|---|
| `state` | `THINKING`, `HUNGRY` ou `EATING` |
| `meals` | nombre de repas terminés |
| `forks` | fourchettes du repas courant |
| `waitingMs` | attente courante (0 hors attente) |
| `averageWaitMs` | moyenne `HUNGRY → EATING` |
| `lastError` | dernier message d'erreur, chaîne vide si aucun |

### `GET /api/philosopher/state`

Vue synthétique :

```json
{
  "philosopherId": "P1",
  "state": "THINKING",
  "mode": "TOKEN",
  "running": true,
  "forks": []
}
```

### `POST /api/philosopher/start`

Démarre la boucle si elle ne tourne pas. Idempotent. Retourne le statut complet.

### `POST /api/philosopher/stop`

Arrête la boucle. Idempotent. Retourne le statut complet.

### `POST /api/philosopher/mode?mode=TOKEN`

Change de stratégie à chaud. Valeurs : `NAIVE`, `SUPERVISED_NAIVE`, `SUPERVISED`,
`TOKEN`, `ZOOKEEPER`. `SUPERVISED_NAIVE` reproduit la section 2 du sujet en acquérant
les fourchettes une par une, avec un risque d'interblocage. `SUPERVISED` demande les deux
fourchettes atomiquement. Le changement est effectif au cycle suivant.

```powershell
Invoke-RestMethod -Method Post "http://localhost:8090/api/philosopher/mode?mode=ZOOKEEPER"
```

Une valeur inconnue retourne `400`.

### `GET /api/philosopher/config`

Configuration effective (sans les secrets, il n'y en a pas) :

```json
{
  "philosopherId": "P1",
  "mode": "TOKEN",
  "forkCount": 5,
  "wantedForks": [1, 2],
  "ownedFork": 1,
  "peers": { "P2": "http://philosopher-2:8090" },
  "monitorUrl": "http://monitor:8081",
  "supervisorUrl": "http://supervisor:8082",
  "coordinationUrl": "http://coordination:8083",
  "autoStart": true,
  "kafkaEnabled": true
}
```

### Protocole à jetons

Ces endpoints sont le **transport** du protocole ; ils sont appelés par les autres
philosophes, pas par un utilisateur.

#### `POST /api/token/request`

Corps : `TokenRequest`.

```json
{
  "requestId": "req-7f3c...",
  "requesterId": "P1",
  "lamportClock": 14,
  "forkIds": [1, 2],
  "requestedAt": "2026-10-20T10:15:30.123Z",
  "attempt": 1
}
```

Réponse :

```json
{ "accepted": true, "duplicate": false, "receiver": "P2" }
```

`accepted = false` indique une retransmission connue (idempotence), pas une erreur.

#### `POST /api/token/transfer`

Corps : `TokenTransfer`.

```json
{
  "transferId": "tok-91ab...",
  "forkId": 2,
  "fromId": "P2",
  "toId": "P1",
  "lamportClock": 15,
  "sentAt": "2026-10-20T10:15:31.456Z"
}
```

Réponse :

```json
{ "accepted": true, "forkId": 2, "receiver": "P1" }
```

Un transfert adressé à un autre philosophe retourne `accepted = false`.

#### `GET /api/token/state`

```json
{
  "philosopherId": "P1",
  "ownedFork": 1,
  "ownedTokenPresent": false,
  "ownedTokenHolder": "P2",
  "borrowedTokens": [2],
  "wantedForks": [1, 2],
  "eating": false,
  "activeRequestId": "req-7f3c...",
  "pendingRequests": {
    "1": [
      {
        "requestId": "req-abc...",
        "requesterId": "P3",
        "lamportClock": 12,
        "forkIds": [1, 2],
        "requestedAt": "2026-10-20T10:15:20Z",
        "attempt": 1
      }
    ]
  }
}
```

#### `POST /api/token/reset`

Remet le protocole à zéro (tests et démonstrations). Retourne le nouvel état.

---

## 2. Moniteur (`monitor-service`)

Port : **8081**. Tableau de bord : `GET /`.

### `POST /api/events`

Ingestion d'un événement. Retourne `202 Accepted`.

```json
{
  "eventId": "evt-123",
  "philosopherId": "P1",
  "type": "EATING",
  "lamportClock": 42,
  "wallClock": "2026-10-20T10:15:31.456Z",
  "forks": [1, 2],
  "details": "repas en cours (84 ms d'attente)"
}
```

Réponse :

```json
{ "accepted": true, "duplicate": false, "eventId": "evt-123" }
```

Un doublon retourne `accepted = false`, `duplicate = true`, toujours en `202`.

Types valides : `THINKING`, `HUNGRY`, `EATING`, `DONE`, `FORK_ACQUIRED`,
`FORK_RELEASED`, `FORK_DENIED`, `TOKEN_SENT`, `TOKEN_RECEIVED`, `REQUEST_SENT`,
`REQUEST_RECEIVED`, `LOCK_ACQUIRED`, `LOCK_RELEASED`, `LOCK_DENIED`, `ERROR`.

### `POST /api/events/batch`

Corps : tableau d'événements.

```json
{ "received": 2, "recorded": 2 }
```

### `GET /api/events?philosopherId=P1&limit=200`

- sans `philosopherId` : les `limit` derniers événements globaux (défaut 200) ;
- avec `philosopherId` : tout l'historique borné de ce philosophe.

### `GET /api/philosophers`

Liste triée des identifiants observés.

### `GET /api/dashboard`

```json
{
  "generatedAt": "2026-10-20T10:20:00Z",
  "philosopherCount": 5,
  "totalEvents": 1240,
  "totalMeals": 310,
  "totalDenials": 12,
  "waiting": 2,
  "starved": [],
  "forkConflicts": [],
  "philosophers": [
    {
      "philosopherId": "P1",
      "state": "EATING",
      "meals": 62,
      "lamportClock": 147,
      "lastEventAt": "2026-10-20T10:19:59Z",
      "forksHeld": [1, 2],
      "waitingSinceMs": null,
      "starved": false,
      "averageWaitMs": 91.2,
      "events": 250
    }
  ]
}
```

### `GET /api/dashboard/conflicts`

Liste des violations détectées :

```json
[
  {
    "forkId": 2,
    "firstHolder": "P2",
    "secondHolder": "P1",
    "detectedAt": "2026-10-20T10:15:31Z"
  }
]
```

### `GET /api/events/stream`

Flux **SSE**. Événements :

- `connected` : `monitor-service` ;
- `event` : un `PhilosopherEvent` ;
- commentaire `heartbeat` toutes les 15 secondes.

```javascript
const source = new EventSource("http://localhost:8081/api/events/stream");
source.addEventListener("event", (e) => console.log(JSON.parse(e.data)));
```

### `GET /api/monitor/stats`

```json
{
  "totalReceived": 1300,
  "stored": 1240,
  "duplicates": 60,
  "philosophers": 5,
  "subscribers": 1
}
```

### `POST /api/monitor/reset`

Vide l'historique et les compteurs. Retourne les statistiques remises à zéro.

---

## 3. Superviseur (`supervisor-service`)

Port : **8082**.

### `POST /api/forks/acquire`

Corps :

```json
{ "philosopherId": "P1", "forkIds": [1, 2] }
```

Réponse (succès) :

```json
{
  "granted": true,
  "forkIds": [1, 2],
  "deniedFork": null,
  "message": "Fourchettes attribuees a P1"
}
```

Réponse (refus) :

```json
{
  "granted": false,
  "forkIds": [],
  "deniedFork": 2,
  "message": "Fourchette 2 deja detenue par P2"
}
```

L'acquisition est **tout ou rien** : si une fourchette est indisponible, aucune n'est
attribuée.

### `POST /api/forks/acquire-unsafe`

Même contrat, mais force le chemin non verrouillé (démonstration de la course).

### `POST /api/forks/release`

```json
{ "philosopherId": "P1", "forkIds": [1, 2] }
```

Seules les fourchettes détenues par ce philosophe sont libérées.

### `POST /api/forks/release-unsafe`

Libération naïve, sans contrôle de propriété. Utilisée pour observer une violation.

### `GET /api/forks`

```json
[
  { "forkId": 1, "holderId": "P1", "available": false, "version": 3 },
  { "forkId": 2, "holderId": "P1", "available": false, "version": 2 },
  { "forkId": 3, "holderId": null, "available": true, "version": 1 }
]
```

### `GET /api/forks/{forkId}`

Retourne une fourchette, ou `404`.

### `GET /api/supervisor/info`

```json
{
  "forkCount": 5,
  "locked": true,
  "unsafeDelayMicros": 0,
  "strategy": "SUPERVISEUR_AVEC_VERROU"
}
```

### `GET /api/supervisor/stats`

```json
{
  "forkCount": 5,
  "granted": 120,
  "denied": 8,
  "violations": 0,
  "locked": true,
  "unsafeDelayMicros": 0
}
```

### `GET /api/supervisor/violations`

```json
[
  {
    "forkId": 2,
    "previousHolder": "P2",
    "newHolder": "P1",
    "detectedAt": "2026-10-20T10:15:31Z"
  }
]
```

### `POST /api/supervisor/mode?locked=false`

Bascule le mode. Retourne `info()`.

### `POST /api/supervisor/unsafe-delay?micros=500`

Ajuste la fenêtre de course du chemin non verrouillé. Retourne `info()`.

### `POST /api/supervisor/reset`

Libère toutes les fourchettes, remet les compteurs à zéro.

### `POST /api/supervisor/demo/race`

Paramètres :

| Paramètre | Défaut | Sens |
|---|---:|---|
| `philosophers` | 8 | threads concurrents |
| `rounds` | 200 | itérations par thread |
| `locked` | false | mode testé |
| `forkIds` | `[1,2]` | fourchettes demandées |

Réponse :

```json
{
  "philosophers": 8,
  "rounds": 200,
  "locked": false,
  "granted": 1520,
  "denied": 80,
  "violations": 37,
  "durationMs": 412,
  "details": [
    "Fourchettes demandees : [1, 2]",
    "Mode : NON VERROUILLE",
    "Doubles attributions detectees : 37"
  ]
}
```

`DemoResult` expose aussi un `verdict()` calculé (non sérialisé par défaut, car ce n'est
pas un composant du record).

---

## 4. Coordination (`coordination-service`)

Port : **8083**.

### `POST /api/locks/{lockName}/acquire`

```json
{ "ownerId": "P1", "timeoutMs": 2000, "leaseMs": 30000 }
```

Réponse (succès) :

```json
{
  "granted": true,
  "lockName": "fork-1",
  "leaseId": "1b4e...",
  "ownerId": "P1",
  "message": "Verrou acquis"
}
```

Réponse (refus) : `granted = false`, `leaseId = null`, message explicatif.

### `POST /api/locks/{lockName}/renew`

Le renouvellement exige le propriétaire et le `leaseId` retourné à l'acquisition :

```json
{ "ownerId": "P1", "leaseId": "1b4e...", "leaseMs": 30000 }
```

- `204` : bail prolongé à partir de l'heure du serveur ;
- `409` : bail inconnu, expiré ou identifiants incorrects.

### `POST /api/locks/{lockName}/release`

```json
{ "ownerId": "P1", "leaseId": "1b4e..." }
```

- `200` : `{ "released": true, "lockName": "fork-1", "ownerId": "P1" }` ;
- `409` : bail ou propriétaire incorrect, ou verrou non détenu.

### `GET /api/locks`

```json
[
  {
    "lockName": "fork-1",
    "ownerId": "P1",
    "leaseId": "1b4e...",
    "acquiredAt": "2026-10-20T10:15:30Z",
    "expiresAt": "2026-10-20T10:16:00Z"
  }
]
```

### `GET /api/locks/{lockName}`

Retourne le verrou ou `404`.

### `POST /api/locks/reset`

Libère tous les verrous. Retourne `{ "reset": true, "backend": "local" }`.

### `GET /api/coordination/info`

```json
{
  "backend": "zookeeper",
  "connectString": "zookeeper:2181",
  "namespace": "dining-philosophers",
  "heldLocks": 2
}
```

---

## 5. Graphe (`graph-service`)

Port : **8084** (Master et Workers dans Compose/K8s).

### 5.1 Master

#### `POST /api/master/graph`

Génère un graphe synthétique.

```json
{ "nodes": 1000, "averageDegree": 4, "seed": 42 }
```

Réponse : `GraphPayload`.

```json
{
  "nodes": ["n0", "n1", "n2"],
  "edges": [
    { "from": "n0", "to": "n1" },
    { "from": "n1", "to": "n2" }
  ]
}
```

Le générateur ajoute toujours une chaîne `n0 → n1 → ... → n(n-1)`, puis des arcs
aléatoires jusqu'au degré moyen visé. Pour borner l'usage mémoire, la génération plafonne
à 250 000 arcs ; au-delà, le degré moyen demandé peut ne pas être atteint.

#### `POST /api/master/degree`

```json
{
  "graph": { "nodes": ["n0", "n1"], "edges": [{ "from": "n0", "to": "n1" }] },
  "partitions": 3,
  "strategy": "ROUND_ROBIN"
}
```

`partitions` et `strategy` sont optionnels (valeurs de configuration par défaut).

Réponse :

```json
{
  "nodeCount": 2,
  "edgeCount": 1,
  "partitionCount": 2,
  "crossPartitionEdges": 1,
  "strategy": "ROUND_ROBIN",
  "degrees": { "n0": 1, "n1": 0 },
  "workersUsed": ["worker-1", "worker-2"],
  "attempts": 2,
  "failures": [],
  "degraded": false,
  "durationMs": 3
}
```

#### `POST /api/master/reachability`

```json
{
  "graph": { "nodes": ["n0", "n1", "n2"], "edges": [
    { "from": "n0", "to": "n1" },
    { "from": "n1", "to": "n2" }
  ] },
  "source": "n0",
  "target": "n2",
  "partitions": 3,
  "strategy": "RANGE"
}
```

Réponse :

```json
{
  "source": "n0",
  "target": "n2",
  "reachable": true,
  "visited": 3,
  "iterations": 3,
  "workersUsed": ["worker-1"],
  "durationMs": 4,
  "path": ["n0", "n1", "n2"],
  "degraded": false
}
```

- `source == target` : `reachable = true`, `path = [source]`, `iterations = 0` ;
- cible inatteignable : `reachable = false`, `path = []` ;
- source ou cible inconnue : `400`.

#### `POST /api/master/benchmark`

```json
{
  "nodes": 500,
  "averageDegree": 4,
  "maxWorkers": 3,
  "repetitions": 2,
  "seed": 7,
  "strategy": "ROUND_ROBIN"
}
```

Réponse :

```json
{
  "nodes": 500,
  "edges": 2000,
  "averageDegree": 4.0,
  "sequentialMs": 2,
  "runs": [
    { "workers": 1, "averageMs": 3.5, "minMs": 3, "maxMs": 4, "speedup": 0.57, "correct": true },
    { "workers": 2, "averageMs": 3.0, "minMs": 2, "maxMs": 4, "speedup": 0.67, "correct": true },
    { "workers": 3, "averageMs": 3.2, "minMs": 3, "maxMs": 4, "speedup": 0.63, "correct": true }
  ]
}
```

`correct` compare le résultat distribué à la référence séquentielle. Un `speedup < 1`
est normal pour de petits graphes : le coût de communication domine.

#### `GET /api/master/workers`

```json
[
  { "workerId": "worker-1", "url": "http://graph-worker-1:8084", "status": "UP", "lastSeenMs": 2 },
  { "workerId": "worker-2", "url": "http://graph-worker-2:8084", "status": "DOWN", "lastSeenMs": 2001 }
]
```

`lastSeenMs` est la durée du ping, pas l'âge du dernier contact.

#### `GET /api/master/info`

```json
{
  "role": "MASTER",
  "workerId": "worker-1",
  "transport": "http",
  "strategy": "ROUND_ROBIN",
  "partitions": 3,
  "workers": [
    { "id": "worker-1", "url": "http://graph-worker-1:8084" }
  ],
  "workerTimeoutMs": 2000,
  "maxAttempts": 3
}
```

### 5.2 Worker

#### `GET /api/worker/info`

```json
{
  "workerId": "worker-1",
  "partitions": 1,
  "ownedNodes": 334,
  "completedTasks": 2,
  "faults": { "mode": "NONE", "delayMs": 0, "remainingFailures": 0 }
}
```

#### `POST /api/worker/partitions`

Reçoit une partition (appelé par le Master).

```json
{
  "workerId": "worker-1",
  "partition": 0,
  "adjacency": { "n0": ["n1", "n2"] }
}
```

Réponse : `{ "accepted": true, "workerId": "worker-1", "partition": 0, "nodes": 1 }`.

#### `POST /api/worker/degree`

Corps : `DegreeTask`.

```json
{ "taskId": "degree-uuid-0", "partition": 0, "adjacency": { "n0": ["n1"] } }
```

Réponse : `DegreeResult`.

```json
{
  "taskId": "degree-uuid-0",
  "workerId": "worker-1",
  "partition": 0,
  "degrees": { "n0": 1 },
  "durationMs": 0
}
```

Le résultat est mis en cache par `taskId` : un appel répété retourne le même résultat.

#### `POST /api/worker/expand`

Corps : `ExpansionRequest`.

```json
{ "taskId": "bfs-1-worker-1", "frontier": ["n0"] }
```

Réponse : `ExpansionResult`.

```json
{
  "taskId": "bfs-1-worker-1",
  "workerId": "worker-1",
  "successors": { "n0": ["n1"] },
  "handled": ["n0"]
}
```

Un nœud non possédé n'apparaît ni dans `successors` ni dans `handled`.

#### `POST /api/worker/fault`

Injection de panne (tests de résilience).

```json
{ "mode": "FLAKY", "delayMs": 0, "failures": 2 }
```

Modes : `NONE`, `ERROR` (échec systématique), `FLAKY` (échec des `failures` prochains
appels), `SLOW` (délai `delayMs`). Réponse : `GET /api/worker/info`.

#### `POST /api/worker/reset`

Efface l'état des partitions, le cache et les pannes.

```json
{ "reset": true, "workerId": "worker-1" }
```

---

## 6. Actuator

Chaque service expose :

| Endpoint | Description |
|---|---|
| `/actuator/health` | état de santé, détails activés |
| `/actuator/info` | informations d'application |
| `/actuator/metrics` | métriques Micrometer |
| `/actuator/prometheus` | format Prometheus |
| `/actuator/loggers` | consultation/modification des niveaux (philosophe, superviseur) |

Exemple :

```powershell
Invoke-RestMethod http://localhost:8084/actuator/health
```

---

## 7. Codes d'erreur

| Code | Cas |
|---|---|
| `400` | paramètre invalide, corps manquant, nœud inconnu, mode inconnu, graphe vide |
| `404` | fourchette, verrou ou ressource inexistante |
| `409` | libération d'un verrou avec un mauvais bail ou par un autre propriétaire |
| `500` | panne inattendue d'un Worker |
| `503` | calcul distribué incomplet (résultats manquants) |

Le corps suit `ProblemDetail` (RFC 9457), avec `title`, `status`, `detail` et
éventuellement `instance`.
