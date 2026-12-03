# DevOps, déploiement et exploitation

Ce document décrit la construction, la conteneurisation, l'orchestration et
l'exploitation du projet. L'objectif est de fournir un chemin reproductible du code
source jusqu'à une plateforme fonctionnelle, sans masquer les limites d'un environnement
de démonstration.

---

## 1. Prérequis

| Outil | Version | Usage |
|---|---|---|
| JDK | 21+ | compilation (`--release 21`), exécution |
| Maven | 3.9+ | build et tests |
| Docker Desktop | récent (optionnel) | images, Compose, Testcontainers ; non requis pour compiler et tester |
| kubectl | 1.27+ | déploiement Kubernetes |
| PowerShell | 5.1+ / 7+ | scripts fournis |

Le projet compile avec Java 21 et a été testé avec un JDK plus récent. Le `pom.xml`
force `maven.compiler.release=21` : les API utilisées doivent donc exister en Java 21.

---

## 2. Build local

```powershell
mvn -B clean verify
```

ou

```powershell
.\scripts\build.ps1
```

Le build produit :

```text
dining-common/target/dining-common-1.0.0.jar
philosopher-service/target/philosopher-service-1.0.0.jar
monitor-service/target/monitor-service-1.0.0.jar
supervisor-service/target/supervisor-service-1.0.0.jar
coordination-service/target/coordination-service-1.0.0.jar
graph-service/target/graph-service-1.0.0.jar
```

Les cinq jars de service sont exécutables (`spring-boot-maven-plugin`) :

```powershell
java -jar monitor-service/target/monitor-service-1.0.0.jar
```

### Profils de test

| Commande | Effet |
|---|---|
| `mvn test` | tests unitaires et d'intégration locaux, sans Docker |
| `mvn verify` | idem + packaging |
| `mvn test -Dexcluded.groups=integration-http` | inclut les tests `@Tag("docker")` |

Le paramètre `excluded.groups` est une propriété Maven surchargeable. Cette commande
exclut uniquement les tests `integration-http` et laisse s'exécuter les tests `docker`.

---

## 3. Image Docker

Le `Dockerfile` est **générique** : il construit n'importe lequel des cinq services avec
les arguments `MODULE` (module Maven) et `PORT` (port HTTP exposé).

```dockerfile
ARG MODULE=philosopher-service
ARG PORT=8080

FROM maven:3.9.9-eclipse-temurin-21 AS build
ARG MODULE
WORKDIR /workspace
COPY . .
RUN mvn -B -ntp -q -pl "${MODULE}" -am -DskipTests package

FROM eclipse-temurin:21-jre
ARG MODULE
ARG PORT
WORKDIR /app
COPY --from=build /workspace/${MODULE}/target/${MODULE}-1.0.0.jar app.jar
EXPOSE ${PORT}
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-XX:+ExitOnOutOfMemoryError", "-jar", "/app/app.jar"]
```

> Les `ARG` déclarés avant le premier `FROM` ne sont **pas** visibles dans les étapes :
> ils doivent être re-déclarés dans chaque stage qui les utilise. Sans cela, `${MODULE}`
> est vide et le build échoue.

Construction manuelle :

```powershell
docker build --build-arg MODULE=monitor-service -t dining/monitor-service:1.0.0 .
docker build --build-arg MODULE=graph-service   -t dining/graph-service:1.0.0 .
```

### Choix et limites

- **Multi-stage** : le JDK Maven reste dans l'étape de build ; l'image finale ne contient
  que le JRE et le jar.
- **`COPY . .`** : le contexte complet est copié, ce qui simplifie le build multi-module.
  `.dockerignore` exclut les `target/`, journaux et fichiers inutiles.
- **Pas de couche de cache Maven dédiée** : le build retélécharge les dépendances à
  chaque changement. Une optimisation consisterait à copier d'abord les `pom.xml`, puis
  le code.
- **Image non-root** : le conteneur tourne avec l'utilisateur par défaut de l'image
  Temurin. Pour la production, créer un utilisateur dédié et ajouter `USER`.
- **`EXPOSE ${PORT}`** documente le port réel de chaque service (8081-8084, 8090).
  Compose et Kubernetes publient de toute façon le port configuré par Spring.
- **Pas de healthcheck Docker** : Compose utilise `depends_on` simple. Kubernetes utilise
  les sondes Actuator.

---

## 4. Docker Compose

```powershell
docker compose up --build
# ou
.\scripts\run-docker.ps1
```

### Services

| Service | Image | Port hôte | Rôle |
|---|---|---:|---|
| `zookeeper` | `zookeeper:3.9.3` | 2181 | coordination |
| `kafka` | `apache/kafka:3.9.1` | 9092 | événements asynchrones |
| `monitor` | `dining/monitor-service:1.0.0` | 8081 | observation |
| `supervisor` | `dining/supervisor-service:1.0.0` | 8082 | fourchettes centralisées |
| `coordination` | `dining/coordination-service:1.0.0` | 8083 | verrous (backend ZooKeeper) |
| `philosopher-1..5` | `dining/philosopher-service:1.0.0` | 8090 (P1) | mode `TOKEN` |
| `graph-master` | `dining/graph-service:1.0.0` | 8084 | Master |
| `graph-worker-1..3` | `dining/graph-service:1.0.0` | interne | Workers |

### Variables importantes

| Variable | Valeur Compose | Effet |
|---|---|---|
| `PHILOSOPHER_MODE` | `TOKEN` | protocole pair à pair |
| `KAFKA_ENABLED` | `true` | double publication HTTP + Kafka |
| `MONITOR_KAFKA_ENABLED` | `true` | consommation Kafka côté moniteur |
| `COORDINATION_BACKEND` | `zookeeper` | backend Curator |
| `GRAPH_TRANSPORT` | `http` | Master → Workers par REST |
| `GRAPH_ROLE` | `MASTER` / `WORKER` | rôle du service de graphe |

### Réseau et DNS

Tous les services sont sur le réseau bridge `dining`. La résolution se fait par nom de
service (`monitor`, `kafka`, `graph-worker-1`, ...). Les philosophes reçoivent leurs
paires via `APP_PHILOSOPHER_PEERS_P2`, etc.

### Démarrage

`depends_on` garantit seulement l'ordre de **démarrage du conteneur**, pas que le service
est prêt. Les clients HTTP ont des timeouts courts et des retries ; un philosophe peut
donc démarrer avant que le moniteur soit totalement prêt sans se bloquer. Pour un
démarrage plus robuste, ajouter des healthchecks et `condition: service_healthy`.

### Kafka en mode KRaft

Le service Kafka utilise un seul nœud combiné `broker,controller` :

```text
KAFKA_PROCESS_ROLES=broker,controller
KAFKA_CONTROLLER_QUORUM_VOTERS=1@kafka:9093
```

C'est suffisant pour une démonstration, pas pour un cluster de production (réplication
1, pas de tolérance à la panne du broker).

### Arrêt et nettoyage

```powershell
docker compose down            # arrête et supprime les conteneurs
docker compose down -v         # supprime aussi les volumes
docker compose logs -f monitor # journaux d'un service
```

---

## 5. Kafka

### Rôle

Kafka est un **canal optionnel** d'événements. Le transport nominal reste HTTP :

- HTTP : le philosophe poste chaque événement au moniteur ;
- Kafka : le même événement est publié sur `dining.events` si `KAFKA_ENABLED=true` ;
- le moniteur peut consommer Kafka si `MONITOR_KAFKA_ENABLED=true` ;
- l'`EventStore` déduplique par `eventId`, donc un événement reçu deux fois n'est
  comptabilisé qu'une fois.

### Topics

| Topic | Usage |
|---|---|
| `dining.events` | événements des philosophes |
| `dining.token-requests` | réservé aux demandes de jetons |
| `dining.token-transfers` | réservé aux transferts de jetons |
| `graph.tasks` | réservé aux tâches Master → Worker |
| `graph.results` | réservé aux résultats Worker → Master |

Seul `dining.events` est réellement produit/consommé dans l'implémentation actuelle. Les
autres constantes documentent l'extension possible ; elles ne sont pas utilisées par le
transport HTTP.

### Pourquoi Kafka n'est pas obligatoire

Le projet doit rester exécutable sur une machine sans infrastructure. Le mode HTTP seul
permet :

- les tests unitaires et d'intégration ;
- la démonstration locale ;
- le fonctionnement du moniteur sans broker.

Kafka illustre la communication asynchrone demandée par le sujet, sans imposer un
prérequis à tous les usages.

---

## 6. Kubernetes

### Déploiement

```powershell
docker compose build
kubectl apply -k k8s/
kubectl -n dining get pods,svc
```

Avec Docker Desktop, le cluster partage généralement le démon Docker local. Avec
`kind` ou `minikube`, chargez explicitement les images (par exemple
`kind load docker-image dining/graph-service:1.0.0`) ou poussez-les dans un registre
accessible par le cluster.

Le kustomization agrège :

```text
namespace.yaml
configmap.yaml
infrastructure.yaml   # ZooKeeper + Kafka
services.yaml         # monitor, supervisor, coordination
graph.yaml            # StatefulSet Workers + Deployment Master
philosophers.yaml     # 5 Deployments + Services
```

### Particularités

- **StatefulSet** `graph-worker` : 3 réplicas, Service headless `graph-workers`, identité
  stable `graph-worker-0..2`.
- **Master** : Deployment 1 réplica, URL des Workers codées dans les variables
  `WORKER_1_URL`..`WORKER_3_URL`.
- **Philosophes** : chaque pod a un identifiant fixe et la liste des autres philosophes.
  Ce ne sont pas des réplicas interchangeables : l'identité fait partie du protocole.
- **ConfigMap** `dining-config` : URL internes, activation Kafka, transport HTTP.
- **Sondes** : `readiness` et `liveness` sur `/actuator/health`.
- **Ressources** : requests/limits explicites pour chaque conteneur.

### Commandes utiles

```powershell
kubectl -n dining get pods -w
kubectl -n dining logs deploy/monitor
kubectl -n dining port-forward svc/monitor 8081:8081
kubectl -n dining port-forward svc/graph-master 8084:8084
kubectl -n dining scale statefulset/graph-worker --replicas=5
kubectl delete -k k8s/
```

### Limites Kubernetes

| Point | Limite | Amélioration |
|---|---|---|
| ZooKeeper | 1 réplica | ensemble 3 nœuds, quotas, anti-affinité |
| Kafka | 1 broker KRaft | cluster 3 brokers, réplication 3 |
| Master | 1 réplica | leader election, réplication d'état |
| Images | `1.0.0`, `IfNotPresent` | registre, digest, politique de tirage |
| Secrets | aucun | Secret + External Secrets |
| TLS/auth | aucun | ingress TLS, OAuth2/mTLS |
| Ressources | limites statiques | HPA, requests affinées |
| Stockage | aucun volume | PVC pour Kafka/ZooKeeper |
| Réseau | pas de NetworkPolicy | isolation par namespace/label |

Le déploiement K8s est **pédagogique** : il montre les objets, les sondes et la
configuration, pas une plateforme prête pour la production.

---

## 7. CI/CD GitHub Actions

Fichier : `.github/workflows/ci.yml`, à la racine du dépôt.

### Déclencheurs

- `push` sur `main` / `master` ;
- `pull_request` ;
- `workflow_dispatch` (manuel).

### Jobs

#### `build`

1. checkout ;
2. installation de JDK 21 Temurin avec cache Maven ;
3. `mvn -B -ntp verify` ;
4. publication des rapports Surefire en artefact (7 jours).

#### `docker`

Dépend de `build`. Construit les cinq images en parallèle via une matrice :

```yaml
matrix:
  module:
    - philosopher-service
    - monitor-service
    - supervisor-service
    - coordination-service
    - graph-service
```

Les images ne sont pas poussées (`push: false`) : le job vérifie que chaque Dockerfile
multi-stage fonctionne.

#### `integration-docker`

Uniquement sur `workflow_dispatch`. Exécute :

```bash
mvn -B -ntp test -Dexcluded.groups=integration-http
```

Ce job nécessite Docker sur le runner (disponible sur `ubuntu-latest`) et exécute le test
Testcontainers ZooKeeper.

### Ce que la CI ne fait pas

- pas de déploiement automatique ;
- pas d'analyse de sécurité (SAST, dépendances) ;
- pas de test de charge ;
- pas de publication d'images dans un registre.

Ces ajouts seraient naturels pour une mise en production.

---

## 8. Scripts

| Script | Usage |
|---|---|
| `scripts/build.ps1` | `mvn clean verify` |
| `scripts/run-local.ps1` | compile puis démarre les services masqués et 5 philosophes |
| `scripts/stop-local.ps1` | arrête uniquement les PID enregistrés dont le jar correspond au projet |
| `scripts/run-docker.ps1` | vérifie Docker puis `docker compose up --build` |
| `scripts/test-docker.ps1` | tests avec Testcontainers |
| `scripts/verify_devops.py` | validation statique Dockerfile / Compose / Kubernetes |
| `scripts/demo.ps1` | interroge les services et lance un scénario complet |

### `verify_devops.py`

Sans Docker ni cluster, le script vérifie 400+ invariants qui cassent le plus souvent un
déploiement :

- `Dockerfile` : `ARG` re-déclarés dans chaque stage, chemin du jar, `EXPOSE ${PORT}` ;
- Compose : modules et images, ports publiés cohérents avec `application.yml`, réseau,
  `depends_on`, variables d'environnement, URLs internes, unicité des ports hôte ;
- Kubernetes : images, `containerPort`, sondes, sélecteurs de Service, ConfigMap,
  ressources kustomize, namespace ;
- cohérence croisée entre les manifests et les fichiers `application.yml`.

```powershell
python scripts/verify_devops.py            # résumé
python scripts/verify_devops.py --verbose  # détail des contrôles
```

Code retour `1` si une incohérence est détectée, ce qui permet de l'utiliser en CI.

### `run-local.ps1`

- lance chaque service dans un processus PowerShell masqué ;
- attend la réponse `UP` de `/actuator/health` pour les 9 services avant de confirmer le démarrage ;
- conserve les PID dans `target/local-runtime/services.json` pour permettre un arrêt ciblé ;
- écrit les sorties dans `target/local-logs/` ;
- configure les philosophes sur les ports 8091-8095 ;
- injecte la table des pairs via `SPRING_APPLICATION_JSON` ;
- utilise le backend de coordination local et le transport graphe in-process.

### `demo.ps1`

Enchaîne :

1. tableau de bord du moniteur ;
2. statistiques et violations du superviseur ;
3. informations de coordination ;
4. état d'un philosophe ;
5. génération d'un graphe de 300 nœuds ;
6. calcul distribué du degré ;
7. accessibilité `n0 → n299` ;
8. benchmark 1 à 3 Workers.

---

## 9. Exploitation

### Endpoints Actuator

| Endpoint | Usage |
|---|---|
| `/actuator/health` | sondes Kubernetes, supervision |
| `/actuator/info` | informations d'application |
| `/actuator/metrics` | métriques Micrometer |
| `/actuator/prometheus` | format Prometheus |

Les endpoints exposés sont configurés dans chaque `application.yml`.

### Journaux

Les services journalisent sur stdout, ce qui est adapté à Docker et Kubernetes :

```powershell
docker compose logs -f philosopher-1
kubectl -n dining logs -f deploy/monitor
```

Le niveau est configurable par `logging.level.com.ing2.dining`.

### Diagnostic rapide

| Symptôme | Cause probable | Action |
|---|---|---|
| Philosophes bloqués en `HUNGRY` | jetons non transférés, pairs mal configurés | vérifier `/api/token/state` et les URLs de pairs |
| `degraded = true` côté graphe | Worker indisponible | `GET /api/master/workers`, logs Worker |
| Verrous non libérés | bail non renouvelé, backend ZK | `GET /api/locks`, `GET /api/coordination/info` |
| Moniteur vide | URL du moniteur incorrecte, Kafka non démarré | logs philosophe, `GET /api/monitor/stats` |
| Conflits dans le tableau de bord | mode naïf ou bug de protocole | comparer avec `GET /api/supervisor/violations` |
| Port déjà utilisé | service local résiduel | `Get-NetTCPConnection -LocalPort 8081` |

### Redémarrage propre

```powershell
docker compose restart monitor
docker compose restart philosopher-1
```

Un philosophe redémarre avec ses jetons initiaux. Les jetons qu'il avait prêtés sont
perdus : c'est une limite du protocole sans persistance (voir
`docs/protocole-jetons.md`).

---

## 10. Sécurité et production

Le projet **n'est pas prêt pour la production** en l'état. Avant un déploiement réel :

1. ajouter TLS et authentification (OAuth2/mTLS) ;
2. fermer ou protéger les endpoints de démonstration (`/reset`, `/fault`,
   `/supervisor/demo/race`) ;
3. gérer les secrets via un coffre-fort, pas des variables en clair ;
4. ajouter des NetworkPolicies ;
5. répliquer ZooKeeper et Kafka ;
6. répliquer ou élire le Master ;
7. persister les événements du moniteur ;
8. scanner les images et les dépendances ;
9. définir des ressources et des sondes adaptées à la charge ;
10. mettre en place une observabilité centralisée (logs, métriques, traces).

---

## 11. Résumé du pipeline

```text
code
 │
 ├─ mvn verify ───────────────► tests (144) + jars
 │
 ├─ docker build (MODULE) ────► 5 images
 │
 ├─ docker compose up ────────► plateforme locale
 │
 ├─ kubectl apply -k k8s ─────► plateforme Kubernetes
 │
 └─ GitHub Actions ───────────► build + images + tests Docker manuels
```
