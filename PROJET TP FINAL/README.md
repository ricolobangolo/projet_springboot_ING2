# Le dîner des philosophes en microservices

Projet pédagogique Master Informatique : du comportement naïf d'un philosophe à
l'exclusion mutuelle distribuée, puis au calcul Master-Worker sur un grand graphe.

L'ensemble est implémenté en **Spring Boot 4 / Java 21**, organisé en six modules Maven,
testé (**119 tests**), conteneurisé (Docker), orchestré (Kubernetes) et intégré dans une
chaîne CI/CD GitHub Actions.

---

## Démarrage rapide

**Prérequis** : Java 21+ et Maven 3.9+. Docker Desktop est optionnel (déploiement distribué).

```bat
mvn clean package          REM compiler + 119 tests
DEMARRER.bat --run         REM compiler et lancer la plateforme locale
DEMARRER.bat --test        REM compiler et lancer les tests uniquement
```

| Service | URL |
|---|---|
| Tableau de bord | http://localhost:8081 |
| Superviseur | http://localhost:8082 |
| Coordination | http://localhost:8083 |
| Graphe (Master-Worker) | http://localhost:8084 |
| Philosophes | http://localhost:8091 a 8095 |

**Arrêter** : fermer les fenêtres des services, ou :
```bat
taskkill /F /IM java.exe
```

**Docker** (optionnel) :
```bat
docker compose up --build -d
docker compose down
```

---

## 1. Objectifs couverts

| Section du sujet | Implémentation |
|---|---|
| Philosophes gâtés (aucune ressource partagée) | mode `NAIVE` |
| Superviseur de fourchettes, version naïve | `supervisor-service`, chemin `unsafe` + détection de violations |
| Section critique protégée par verrou | `ForkRegistry` verrouillé (ReentrantLock par fourchette) |
| Exclusion mutuelle distribuée à jetons | `TokenProtocol` dans `philosopher-service` |
| Comparaison avec ZooKeeper | `coordination-service` (Curator / ZooKeeper + backend local) |
| Tests unitaires, intégration, concurrence, panne | 119 tests, ZooKeeper en mémoire, Testcontainers, injection de pannes |
| Architecture Master-Worker (degré, accessibilité) | `graph-service` : partitionnement, degré distribué, BFS distribué, benchmark |
| DevOps (Docker, Kafka, Kubernetes, CI/CD) | `Dockerfile`, `docker-compose.yml`, `k8s/`, `.github/workflows/ci.yml` |

---

## 2. Modules

| Module | Port | Rôle |
|---|---:|---|
| `dining-common` | - | domaine partagé : événements, horloge de Lamport, DTO du protocole à jetons, DTO graphe, verrous |
| `philosopher-service` | 8090 (8091-8095 en local) | boucle de vie du philosophe et quatre stratégies d'accès aux fourchettes |
| `monitor-service` | 8081 | collecte des événements, reconstruction de l'état, détection de conflits, tableau de bord SSE |
| `supervisor-service` | 8082 | attribution centralisée des fourchettes, mode verrouillé / non verrouillé, scénario de course |
| `coordination-service` | 8083 | verrous distribués avec baux : backend local ou Apache Curator/ZooKeeper |
| `graph-service` | 8084 | Master-Worker : partitionnement, degré, accessibilité BFS, benchmark, résilience |

### Modes du philosophe

| Mode | Description | Ressource partagée |
|---|---|---|
| `NAIVE` | aucun accès partagé, tous les philosophes mangent en même temps | aucune |
| `SUPERVISED` | demande des deux fourchettes au superviseur ; refus = nouvel essai | `supervisor-service` |
| `TOKEN` | protocole distribué : chaque philosophe possède un jeton, demandes horodatées Lamport, préemption | aucune (pair à pair) |
| `ZOOKEEPER` | verrous distribués nommés `fork-N`, baux et expiration | `coordination-service` |

Le mode se choisit par configuration (`PHILOSOPHER_MODE`) ou à chaud :

```powershell
Invoke-RestMethod -Method Post "http://localhost:8090/api/philosopher/mode?mode=TOKEN"
```

---

## 3. Architecture

```mermaid
flowchart LR
    subgraph Philosophes
        P1[P1]
        P2[P2]
        P3[P3]
        P4[P4]
        P5[P5]
    end

    P1 <-->|jetons HTTP| P2
    P2 <-->|jetons HTTP| P3
    P3 <-->|jetons HTTP| P4
    P4 <-->|jetons HTTP| P5
    P5 <-->|jetons HTTP| P1

    P1 -->|événements| M[monitor-service :8081]
    P2 --> M
    P3 --> M
    P4 --> M
    P5 --> M

    P1 -->|mode SUPERVISED| S[supervisor-service :8082]
    P1 -->|mode ZOOKEEPER| C[coordination-service :8083]
    C --> ZK[(ZooKeeper)]
    P1 -.->|événements async| K[(Kafka)]
    K -.-> M

    G[graph-service Master :8084] -->|tâches| W1[Worker 1]
    G -->|tâches| W2[Worker 2]
    G -->|tâches| W3[Worker 3]
```

Points importants :

- le transport nominal des événements est **HTTP** ; Kafka est optionnel
  (`KAFKA_ENABLED=true`) et le moniteur déduplique par `eventId` ;
- le moniteur reconstruit l'état courant à partir du journal d'événements et détecte
  les utilisations simultanées d'une même fourchette ;
- le service de coordination expose le **même contrat** avec deux backends
  interchangeables (local pour les tests, ZooKeeper pour le déploiement) ;
- le service de graphe peut être Master, Worker ou les deux ; le transport
  Master → Worker est HTTP en déploiement, en processus pour les tests et benchmarks.

---

## 4. Démarrage rapide

### Windows : un seul double-clic

Sur un PC vierge, double-cliquez sur **`DEMARRER.bat`** (à la racine du projet) :

- il vérifie Windows, winget, Java 21+, Maven, Git, Python et Docker ;
- il **installe automatiquement** les outils obligatoires via `winget`
  (Temurin 21, Maven… et Git par défaut) ;
- il affiche le résultat clairement (`[OK]` / `[MANQUANT]`) puis propose un menu :
  1. compiler et lancer les tests (`mvn -B verify`) ;
  2. compiler et démarrer la plateforme locale (ouvre http://localhost:8081) ;
  3. afficher les instructions Docker ;
  4. quitter.

Modes silencieux : `DEMARRER.bat --check` (vérification seule), `--test`,
`--run`, `--docker`. Une élévation UAC est demandée uniquement pour l'installation
des outils.

### Prérequis

- JDK 21 ou plus récent (le projet compile en `--release 21`)
- Maven 3.9+
- Docker Desktop (optionnel, pour Compose/Testcontainers)
- kubectl + un cluster (optionnel, pour Kubernetes)

### Build et tests

```powershell
mvn -B clean verify
# ou
.\scripts\build.ps1
```

Résultat attendu : six modules compilés, **119 tests** verts, jars exécutables dans
`*/target/`.

### Sans Docker (Windows, processus locaux)

```powershell
.\scripts\run-local.ps1
```

Le script compile puis démarre le moniteur, le superviseur, la coordination, le service
de graphe et cinq philosophes en mode `TOKEN` sur les ports 8091 à 8095.

```powershell
.\scripts\demo.ps1 -Philosopher http://localhost:8091
```

### Avec Docker Compose

```powershell
docker compose up --build
```

Services exposés :

| URL | Service |
|---|---|
| http://localhost:8081 | moniteur + tableau de bord (`/`) |
| http://localhost:8082 | superviseur |
| http://localhost:8083 | coordination (ZooKeeper) |
| http://localhost:8084 | graphe (Master + 3 Workers) |
| http://localhost:8090 | philosophe P1 |

### Kubernetes

```powershell
docker compose build          # construit les images dining/*:1.0.0
kubectl apply -k k8s/
kubectl -n dining get pods
kubectl -n dining port-forward svc/graph-master 8084:8084
```

Avec Docker Desktop, le cluster partage généralement le démon Docker local. Avec
`kind` ou `minikube`, chargez explicitement les images (par exemple
`kind load docker-image dining/graph-service:1.0.0`) ou poussez-les dans un registre
accessible par le cluster.

---

## 5. API principale

### Philosophe

| Méthode | Chemin | Description |
|---|---|---|
| GET | `/api/philosopher` | statut complet (état, repas, attente moyenne, événements) |
| GET | `/api/philosopher/state` | état synthétique |
| POST | `/api/philosopher/start` | démarre la boucle |
| POST | `/api/philosopher/stop` | arrête la boucle |
| POST | `/api/philosopher/mode?mode=TOKEN` | change de stratégie à chaud |
| GET | `/api/philosopher/config` | configuration effective |
| GET | `/api/token/state` | jetons détenus, demandes en attente |
| POST | `/api/token/request` | message du protocole (pair) |
| POST | `/api/token/transfer` | message du protocole (pair) |

### Moniteur

| Méthode | Chemin | Description |
|---|---|---|
| POST | `/api/events` | ingestion d'un événement |
| POST | `/api/events/batch` | ingestion par lot |
| GET | `/api/events?philosopherId=P1&limit=200` | historique |
| GET | `/api/dashboard` | état reconstruit, conflits, famine |
| GET | `/api/dashboard/conflicts` | conflits détectés |
| GET | `/api/events/stream` | flux SSE temps réel |
| GET | `/api/monitor/stats` | compteurs (reçus, stockés, doublons) |

### Superviseur

| Méthode | Chemin | Description |
|---|---|---|
| POST | `/api/forks/acquire` | acquisition dans le mode courant |
| POST | `/api/forks/acquire-unsafe` | force le chemin non verrouillé (démonstration) |
| POST | `/api/forks/release` | libération |
| GET | `/api/forks` | état des fourchettes |
| GET | `/api/supervisor/violations` | violations d'exclusion mutuelle détectées |
| POST | `/api/supervisor/mode?locked=true` | bascule verrouillé / non verrouillé |
| POST | `/api/supervisor/demo/race?philosophers=8&rounds=200&locked=false` | scénario de course |

### Coordination

| Méthode | Chemin | Corps |
|---|---|---|
| POST | `/api/locks/{nom}/acquire` | `{"ownerId":"P1","timeoutMs":2000,"leaseMs":30000}` |
| POST | `/api/locks/{nom}/release` | `{"ownerId":"P1","leaseId":"..."}` |
| GET | `/api/locks` | verrous détenus |
| GET | `/api/coordination/info` | backend, connexion, nombre de verrous |

### Graphe (Master)

| Méthode | Chemin | Description |
|---|---|---|
| POST | `/api/master/graph` | graphe synthétique `{"nodes":1000,"averageDegree":4,"seed":42}` |
| POST | `/api/master/degree` | degré distribué |
| POST | `/api/master/reachability` | accessibilité + chemin |
| POST | `/api/master/benchmark` | comparaison 1..N Workers |
| GET | `/api/master/workers` | état des Workers |
| GET | `/api/master/info` | configuration du Master |

Exemple de calcul de degré :

```powershell
$graph = Invoke-RestMethod -Method Post http://localhost:8084/api/master/graph `
    -ContentType application/json -Body '{"nodes":500,"averageDegree":4,"seed":42}'

$body = @{ graph = $graph; partitions = 3 } | ConvertTo-Json -Depth 20
Invoke-RestMethod -Method Post http://localhost:8084/api/master/degree `
    -ContentType application/json -Body $body
```

Exemple d'accessibilité :

```powershell
$body = @{ graph = $graph; source = "n0"; target = "n499"; partitions = 3 } | ConvertTo-Json -Depth 20
Invoke-RestMethod -Method Post http://localhost:8084/api/master/reachability `
    -ContentType application/json -Body $body
```

Réponse : `reachable`, `visited`, `iterations`, `durationMs`, `path`, `degraded`.

---

## 6. Tests

```powershell
mvn test                                      # tests unitaires et d'intégration locaux
mvn -pl philosopher-service -am test          # un module
mvn test -Dexcluded.groups=integration-desactivee   # inclut les tests Docker
```

Les tests marqués `@Tag("docker")` (Testcontainers / ZooKeeper) sont exclus par défaut.
Le backend ZooKeeper est déjà couvert sans Docker par `ZookeeperLockManagerTest`
(serveur ZooKeeper en mémoire). Le test conteneurisé est exécuté par le job GitHub
Actions `integration-docker` (workflow manuel).

Répartition :

| Module | Tests |
|---|---:|
| `dining-common` | 10 |
| `philosopher-service` | 20 |
| `monitor-service` | 15 |
| `supervisor-service` | 12 |
| `coordination-service` | 13 |
| `graph-service` | 49 |
| **Total** | **119** |

Points testés notables :

- **concurrence** : 5 philosophes / 5 jetons / 5 repas chacun, vérification de
  l'exclusion mutuelle, de la progression et de l'équité ;
- **course** : le superviseur non verrouillé produit des violations, le superviseur
  verrouillé n'en produit aucune ;
- **panne** : injection `ERROR`, `FLAKY`, `SLOW` côté Worker, retry, disjoncteur,
  redistribution et repli local ;
- **protocole** : horloge de Lamport, ordre total, préemption, idempotence des
  demandes et des transferts ;
- **graphe** : les trois stratégies de partitionnement, absence de double comptage,
  BFS, chemin valide, benchmark correct pour 1 à 3 Workers.

Détails : [docs/tests.md](docs/tests.md).

---

## 7. Structure du dépôt

```text
.
├─ DEMARRER.bat                 installation auto des dependances + menu Windows
├─ pom.xml                     reactor Maven
├─ dining-common/              domaine et protocoles partagés
├─ philosopher-service/        philosophes et stratégies
├─ monitor-service/            observabilité et tableau de bord
├─ supervisor-service/         superviseur de fourchettes
├─ coordination-service/       verrous distribués (local / ZooKeeper)
├─ graph-service/              Master-Worker (degré, accessibilité)
├─ docker-compose.yml          plateforme complète
├─ Dockerfile                  image générique (ARG MODULE)
├─ k8s/                        namespace, ConfigMap, infrastructure, services
├─ scripts/                    build, run-local, demo, tests Docker, validation DevOps
├─ docs/                       architecture, protocole, tests, DevOps, rapport
├─ rapport/                    rapport technique LaTeX + PDF
└─ .github/workflows/ci.yml    CI/CD
```

---

## 8. Documentation

- [Architecture et choix de conception](docs/architecture.md)
- [Protocole distribué à jetons](docs/protocole-jetons.md)
- [Stratégie de tests et résultats](docs/tests.md)
- [DevOps, Kafka, Kubernetes, CI/CD](docs/devops.md)
- [Référence API détaillée](docs/api.md)
- [Rapport technique (Markdown)](docs/rapport-technique.md)
- [Rapport technique (PDF, 11 pages)](rapport/rapport-technique.pdf) — source LaTeX :
  [`rapport/rapport-technique.tex`](rapport/rapport-technique.tex)

---

## 9. Limites connues

- **Transfert incertain** : si l'accusé de réception d'un jeton est perdu après que le
  destinataire l'a reçu, le jeton n'est pas restauré localement (pour ne jamais
  dupliquer le droit). La fourchette peut rester indisponible jusqu'à intervention ;
  ce compromis sûreté / disponibilité est assumé et documenté.
- **Baux ZooKeeper** : l'expiration d'un bail est traitée par un reaper applicatif ;
  si la session ZooKeeper expire, Curator libère les verrous éphémères.
- **Master** : en cas de panne totale des Workers, le Master calcule les partitions
  localement (résultat correct, parallélisme dégradé). Le Master lui-même n'est pas
  répliqué.
- **Benchmark** : les mesures locales incluent la sérialisation et le transport ; elles
  illustrent les limites du parallélisme (surcoût, petits graphes), pas une performance
  absolue.
- **Docker** : les tests Testcontainers et Compose nécessitent Docker, absent de
  certaines machines de développement ; ils sont donc exclus par défaut.
