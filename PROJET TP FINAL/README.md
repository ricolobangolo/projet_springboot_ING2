# Le dîner des philosophes en microservices

**Projet final Master Informatique — Spring Boot 4 / Java 21 — 6 modules Maven — 125 tests**

Ce dépôt transforme le classique « dîner des philosophes » en système distribué :
chaque philosophe est un microservice autonome, chaque fourchette devient un **droit
d'accès** (jeton ou verrou), et le même socle sert à comparer cinq stratégies
d'exclusion mutuelle, à observer un système réparti et à exécuter un calcul
**Master-Worker** sur un grand graphe.

Ce README est conçu pour **comprendre le projet et le défendre à l'oral**. Il contient
le pitch, les concepts, les choix d'architecture, les preuves d'exécution, un scénario
de démonstration minuté et les questions/réponses les plus probables.

| Indicateur | Valeur |
|---|---|
| Modules Maven | 6 (`dining-common` + 5 services) |
| Tests par défaut | **125** (+1 test Docker optionnel = 126) |
| Services lancés en local | 9 (4 services + 5 philosophes) |
| Ports locaux | 8081-8084 et 8091-8095 |
| Build validé | `BUILD SUCCESS`, 0 échec, 0 erreur, 0 test ignoré |
| Déploiements | processus locaux, Docker Compose, Kubernetes |
| CI/CD | GitHub Actions (build, images, tests Docker manuels) |

---

## Sommaire

1. [Le pitch de 2 minutes](#1-le-pitch-de-2-minutes)
2. [Le problème et ce qu'il faut garantir](#2-le-problème-et-ce-quil-faut-garantir)
3. [Vue d'ensemble : ce que le projet démontre](#3-vue-densemble--ce-que-le-projet-démontre)
4. [Architecture](#4-architecture)
5. [Démarrage, commandes et preuves](#5-démarrage-commandes-et-preuves)
6. [Les stratégies d'accès aux fourchettes](#6-les-stratégies-daccès-aux-fourchettes)
7. [Le protocole distribué à jetons en détail](#7-le-protocole-distribué-à-jetons-en-détail)
8. [ZooKeeper et les verrous distribués](#8-zookeeper-et-les-verrous-distribués)
9. [Comparaison des trois approches](#9-comparaison-des-trois-approches)
10. [Architecture Master-Worker](#10-architecture-master-worker)
11. [Observabilité](#11-observabilité)
12. [Tests : quoi, pourquoi, comment](#12-tests--quoi-pourquoi-comment)
13. [DevOps : Docker, Kafka, Kubernetes, CI/CD](#13-devops--docker-kafka-kubernetes-cicd)
14. [Démonstration pas à pas pour l'oral](#14-démonstration-pas-à-pas-pour-loral)
15. [Questions d'oral et réponses](#15-questions-doral-et-réponses)
16. [Bugs corrigés, pièges et diagnostic](#16-bugs-corrigés-pièges-et-diagnostic)
17. [Limites assumées et pistes d'amélioration](#17-limites-assumées-et-pistes-damélioration)
18. [Glossaire](#18-glossaire)
19. [Structure du dépôt et documentation](#19-structure-du-dépôt-et-documentation)
20. [Filiation avec les TP 1 à 5](#20-filiation-avec-les-tp-1-à-5)

---

## 1. Le pitch de 2 minutes

> « Le dîner des philosophes est un problème classique d'exclusion mutuelle : cinq
> philosophes, cinq fourchettes, et pour manger il en faut deux. Une version naïve
> produit des violations : deux philosophes utilisent la même fourchette en même temps.
> Le projet reprend ce problème, mais à l'échelle d'un système distribué : chaque
> philosophe est un microservice, il n'y a pas de mémoire partagée, et les messages
> peuvent être perdus ou dupliqués.
>
> J'implémente et je compare cinq stratégies : le mode naïf, le superviseur naïf de la
> section 2, le superviseur central atomique, un protocole pair à pair à jetons avec
> horloge de Lamport, et des verrous distribués ZooKeeper. Le protocole à jetons est le cœur
> du projet : ordre total logique, préemption, idempotence et engagement atomique du repas.
> J'ajoute un moniteur
> qui reconstruit l'état à partir d'événements et détecte les conflits, puis un service
> Master-Worker qui calcule le degré et l'accessibilité d'un graphe en parallèle, avec
> retry, redistribution et repli local en cas de panne.
>
> Le tout fait 125 tests, se lance en un double-clic sous Windows, se déploie avec
> Docker Compose ou Kubernetes, et passe par une CI GitHub Actions. Les limites sont
> assumées et documentées : transfert incertain, Master non répliqué, moniteur en
> mémoire. »

**Les trois choses à montrer absolument :**

1. le tableau de bord avec cinq philosophes en mode `TOKEN` et zéro conflit ;
2. le superviseur non verrouillé qui produit des violations, puis verrouillé qui n'en
   produit plus ;
3. le calcul Master-Worker : degré exact, chemin BFS, benchmark et repli en cas de panne.

---

## 2. Le problème et ce qu'il faut garantir

### 2.1 Énoncé

- `N = 5` philosophes `P1..P5` autour d'une table.
- `N = 5` fourchettes `F1..F5`, une entre chaque paire de voisins.
- Un philosophe alterne trois états : `THINKING`, `HUNGRY`, `EATING`.
- Pour manger, `Pi` a besoin de `Fi` et `F(i+1)` (indices circulaires).
- Chaque philosophe est ici un **microservice** : son état est local, ses interactions
  passent par HTTP.

### 2.2 Les quatre propriétés à garantir

| Propriété | Sens | Où elle est vérifiée |
|---|---|---|
| **Exclusion mutuelle** | une fourchette n'est jamais détenue par deux philosophes | `ForkRegistry` verrouillé, `TokenProtocol`, `TokenNetworkConcurrencyTest` |
| **Progrès / absence d'interblocage** | si un philosophe a faim, quelqu'un finit par manger | préemption des jetons, ordre total de Lamport |
| **Absence de famine** | tout philosophe finit par obtenir les deux fourchettes | files FIFO logiques, verrou équitable |
| **Attente bornée** | l'attente ne croît pas indéfiniment | ordre total + retransmissions à priorité constante |

### 2.3 Pourquoi c'est plus difficile en distribué

- Pas de mémoire partagée : l'état des fourchettes doit être **reconstruit** ou
  **délégué**.
- Les messages peuvent être **dupliqués**, **retardés** ou **perdus**.
- Il n'y a pas d'horloge globale fiable : on utilise une **horloge logique de Lamport**.
- Un processus peut tomber : il faut décider entre **sûreté** (ne jamais dupliquer un
  droit) et **disponibilité** (ne jamais bloquer une fourchette).

Le projet ne cache pas ce compromis : en cas de transfert incertain, il choisit la
sûreté et **gèle** le jeton. C'est une limite documentée, pas un oubli.

---

## 3. Vue d'ensemble : ce que le projet démontre

| Attendu du sujet | Implémentation | Où le voir |
|---|---|---|
| Version naïve | mode `NAIVE`, chacun mange sans ressource partagée | `philosopher-service` |
| Superviseur, version non protégée | `ForkRegistry.acquireUnsafe`, délai de course configurable | `supervisor-service` |
| Section critique protégée | verrou équitable, acquisition tout ou rien | `ForkRegistry.acquireLocked` |
| Exclusion mutuelle distribuée | protocole à jetons, Lamport, préemption | `TokenProtocol` |
| Comparaison ZooKeeper | backend local + Curator/ZooKeeper | `coordination-service` |
| Observation | événements, reconstruction, conflits, famine, SSE | `monitor-service` |
| Calcul distribué | partitionnement, degré, BFS, benchmark | `graph-service` |
| DevOps | Docker, Compose, Kafka, Kubernetes, CI/CD | racine + `k8s/` + `.github/` |

Le fil rouge pédagogique :

```text
comportement naïf  →  superviseur central  →  pair à pair à jetons  →  coordination externe
      (bug)              (verrou)                (protocole)              (ZooKeeper)
                                    ↘
                              calcul Master-Worker et observabilité
```

---

## 4. Architecture

### 4.1 Les six modules

| Module | Port | Rôle |
|---|---:|---|
| `dining-common` | — | contrats partagés : événements, horloge de Lamport, DTO jetons, DTO graphe, DTO verrous |
| `philosopher-service` | 8090 (8091-8095 en local) | boucle de vie et cinq stratégies d'accès aux fourchettes |
| `monitor-service` | 8081 | ingestion d'événements, état reconstruit, conflits, tableau de bord SSE |
| `supervisor-service` | 8082 | attribution centralisée des fourchettes, mode verrouillé/non verrouillé, scénario de course |
| `coordination-service` | 8083 | verrous distribués avec baux : backend local ou ZooKeeper |
| `graph-service` | 8084 | Master-Worker : partitionnement, degré, accessibilité, benchmark, résilience |

`dining-common` ne dépend d'aucun autre module. Il ne contient **aucune logique
d'infrastructure** : uniquement des records, enums et petites classes partagées. C'est
ce qui permet aux cinq services d'être indépendants tout en parlant le même langage.

### 4.2 Schéma

```mermaid
flowchart LR
    subgraph Philosophes["Philosophes 8091-8095 (mode TOKEN)"]
        P1[P1]
        P2[P2]
        P3[P3]
        P4[P4]
        P5[P5]
    end

    P1 <-->|demandes et jetons HTTP| P2
    P2 <-->|demandes et jetons HTTP| P3
    P3 <-->|demandes et jetons HTTP| P4
    P4 <-->|demandes et jetons HTTP| P5
    P5 <-->|demandes et jetons HTTP| P1

    P1 -->|événements HTTP| M[monitor 8081]
    P2 --> M
    P3 --> M
    P4 --> M
    P5 --> M

    P1 -->|mode SUPERVISED| S[supervisor 8082]
    P1 -->|mode ZOOKEEPER| C[coordination 8083]
    C --> ZK[(ZooKeeper)]
    P1 -.->|optionnel| K[(Kafka)]
    K -.-> M

    G[graph Master 8084] -->|tâches| W1[Worker 1]
    G -->|tâches| W2[Worker 2]
    G -->|tâches| W3[Worker 3]
```

### 4.3 Choix structurants

- **Transport nominal HTTP** : lisible, observable, sans dépendance obligatoire.
- **Kafka optionnel** : illustre l'asynchrone sans imposer un broker pour compiler ou
  tester.
- **Configuration externe** : `application.yml` + variables d'environnement, valeurs par
  défaut utilisables sans infrastructure.
- **Threads virtuels** activés dans les cinq services : la boucle d'un philosophe bloque
  longtemps, mais chaque requête garde un thread léger.
- **Erreurs HTTP** au format Problem Details (RFC 9457), traduites par un
  `ApiExceptionHandler` par service.
- **Pas d'authentification ni de TLS** : laboratoire pédagogique, limites explicites.

### 4.4 Les trois topologies

| Topologie | Commande | Particularités |
|---|---|---|
| Locale | `DEMARRER.bat --run` ou `scripts/run-local.ps1` | 9 processus, transport graphe `in-process`, coordination `local` |
| Docker Compose | `docker compose up --build` | ZooKeeper + Kafka + 5 philosophes + Master + 3 Workers |
| Kubernetes | `kubectl apply -k k8s/` | StatefulSet Workers, sondes Actuator, ConfigMap, 5 Deployments philosophes |

En local, les philosophes sont sur `8091..8095`. Dans Compose et Kubernetes, chaque
philosophe écoute sur `8090` **à l'intérieur de son conteneur** ; seul `philosopher-1`
est publié sur `localhost:8090`. Cela évite de confondre « port du service » et « port
d'exposition ».

---

## 5. Démarrage, commandes et preuves

### 5.1 Prérequis

| Outil | Version | Obligatoire |
|---|---|---|
| JDK | 21+ (le build force `--release 21`) | oui |
| Maven | 3.9+ | oui |
| Docker Desktop | récent | non (Compose, Testcontainers) |
| kubectl + cluster | 1.27+ | non (Kubernetes) |
| PowerShell | 5.1+ / 7+ | oui pour les scripts |

### 5.2 `DEMARRER.bat` : le point d'entrée Windows

```bat
DEMARRER.bat            REM menu interactif
DEMARRER.bat --check    REM vérification seule, aucune installation
DEMARRER.bat --test     REM compile et lance les 125 tests
DEMARRER.bat --run      REM compile et démarre les 9 services locaux
DEMARRER.bat --stop     REM arrête proprement les services locaux
DEMARRER.bat --docker   REM affiche les instructions Docker
```

Ce que fait le script :

1. vérifie Windows, winget, Java, Maven, Git, Python et Docker ;
2. propose d'installer les outils obligatoires via winget (élévation UAC **uniquement**
   dans ce cas) ;
3. détecte un `JAVA_HOME` valide, y compris si la variable pointe vers un JDK cassé ;
4. lance l'action demandée et renvoie un **code de sortie non nul** en cas d'échec de
   `--check`, `--test` ou `--run` ;
5. `--stop` cible uniquement les jars du projet et les fenêtres `dining-local-*.ps1`,
   jamais tous les processus Java de la machine.

> **Ne pas utiliser** `taskkill /F /IM java.exe` : cela tue aussi l'IDE, Maven et les
> autres applications Java. `--stop` est le bon outil.

### 5.3 Preuves d'exécution (machine de validation)

Configuration mesurée : Windows 11, Temurin **21.0.13**, Maven **3.9.9**, sans Docker
Desktop.

| Vérification | Résultat |
|---|---|
| `DEMARRER.bat --check` | toutes les dépendances obligatoires présentes, code 0 |
| `DEMARRER.bat --test` | `BUILD SUCCESS`, **125 tests**, 0 échec, 0 erreur |
| Répartition | 10 + 25 + 15 + 13 + 13 + 49 |
| `DEMARRER.bat --run` | 9 ports ouverts, 9 health `UP`, dashboard HTTP 200 |
| `DEMARRER.bat --stop` | 0 port occupé, 0 processus Java du projet, 0 fenêtre restante |

```text
dining-common ......... 10
philosopher-service ... 25
monitor-service ....... 15
supervisor-service .... 13
coordination-service .. 13
graph-service ......... 49
TOTAL ................. 125
```

### 5.4 Commandes manuelles

```powershell
# Build complet : compilation + tests + jars exécutables
mvn -B clean verify

# Un module avec ses dépendances (toujours -am)
mvn -B -pl philosopher-service -am test

# Une classe de test
mvn -B -pl philosopher-service -am -Dtest=TokenNetworkConcurrencyTest test

# Inclure le test Testcontainers (nécessite Docker)
mvn -B test -Dexcluded.groups=integration-desactivee
```

Les jars produits sont exécutables :

```powershell
java -jar monitor-service/target/monitor-service-1.0.0.jar
java -jar philosopher-service/target/philosopher-service-1.0.0.jar
```

### 5.5 Démarrage local sans Docker

```powershell
.\scripts\run-local.ps1
```

Le script compile, puis ouvre une fenêtre PowerShell par service :

| Service | URL |
|---|---|
| Tableau de bord | http://localhost:8081 |
| Superviseur | http://localhost:8082 |
| Coordination | http://localhost:8083 |
| Graphe (transport `in-process`) | http://localhost:8084 |
| Philosophes P1..P5 | http://localhost:8091 à 8095 |

Les philosophes sont configurés en `TOKEN`, avec la table des pairs injectée par
`SPRING_APPLICATION_JSON`. La coordination utilise le backend `local` et le graphe le
transport `in-process` : aucun ZooKeeper, Kafka ou Docker n'est requis.

Démo HTTP :

```powershell
.\scripts\demo.ps1 -Philosopher http://localhost:8091
```

### 5.6 Docker Compose

```powershell
docker compose up --build
# ou
.\scripts\run-docker.ps1
```

| Service | Port hôte | Rôle |
|---|---:|---|
| `zookeeper` | 2181 | coordination |
| `kafka` | 9092 | événements asynchrones |
| `monitor` | 8081 | observation |
| `supervisor` | 8082 | fourchettes centralisées |
| `coordination` | 8083 | verrous ZooKeeper |
| `philosopher-1..5` | 8090 (P1 seulement) | mode `TOKEN` |
| `graph-master` | 8084 | Master |
| `graph-worker-1..3` | interne | Workers |

### 5.7 Kubernetes

```powershell
docker compose build
kubectl apply -k k8s/
kubectl -n dining get pods,svc
kubectl -n dining port-forward svc/graph-master 8084:8084
```

Avec `kind` ou `minikube`, charger explicitement les images :

```powershell
kind load docker-image dining/graph-service:1.0.0
```

---

## 6. Les stratégies d'accès aux fourchettes

Le mode se choisit par configuration (`PHILOSOPHER_MODE`) ou à chaud :

```powershell
Invoke-RestMethod -Method Post "http://localhost:8091/api/philosopher/mode?mode=TOKEN"
```

Valeurs acceptées : `NAIVE`, `SUPERVISED_NAIVE`, `SUPERVISED`, `TOKEN`, `ZOOKEEPER`. Le changement est
effectif au cycle suivant ; une valeur inconnue retourne `400`.

### 6.1 `NAIVE` : le point de départ

Chaque philosophe mange quand il le décide. Aucune ressource n'est partagée, donc rien
n'empêche deux philosophes d'utiliser la même fourchette. C'est volontairement faux :
cela donne la référence « avant correction » et permet de comprendre pourquoi le
problème existe.

- Avantage : aucun coût, aucune coordination.
- Inconvénient : viole l'exclusion mutuelle.
- Usage : démonstration et comparaison.

### 6.2 `SUPERVISED_NAIVE` : reproduction de l'interblocage du §2

Le philosophe demande la première fourchette seule, puis la seconde dans un deuxième
appel HTTP. Si la seconde est refusée, il **conserve la première** et réessaie plus tard.
Deux philosophes peuvent donc tenir chacun une fourchette et attendre celle de l'autre :
c'est l'interblocage naïf que le sujet demande d'observer.

Ce mode est pédagogique et opt-in ; il n'est pas utilisé par le script de démarrage par
défaut. Voir `NaiveSupervisedStrategyTest` et
`ForkRegistryTest.naiveSingleForkAcquisitionCanDeadlock`.

### 6.3 `SUPERVISED` : superviseur central

`supervisor-service` tient un registre des cinq fourchettes. Un philosophe demande ses
deux fourchettes en une seule opération ; la réponse est **tout ou rien** :

```json
{ "philosopherId": "P1", "forkIds": [1, 2] }
```

```json
{
  "granted": false,
  "forkIds": [],
  "deniedFork": 2,
  "message": "Fourchette 2 deja detenue par P2"
}
```

#### Version non protégée

`acquireUnsafe` lit l'état, attend un délai configurable
(`app.supervisor.unsafe-delay-micros`), puis écrit. Entre la lecture et l'écriture,
plusieurs threads peuvent voir la même fourchette comme libre : c'est exactement la
faille de la section 3.1 du sujet.

Le délai artificiel rend la course **reproductible** : sans lui, elle dépendrait de
l'ordonnancement et pourrait ne jamais apparaître en démonstration.

#### Version protégée

`acquireLocked` exécute la même séquence sous un `ReentrantLock(true)` **équitable**.
Vérification et réservation sont atomiques. Aucune double attribution n'est possible.

Le registre expose aussi :

- `GET /api/forks` : état de chaque fourchette (`holderId`, `available`, `version`) ;
- `GET /api/supervisor/stats` : accordées, refusées, violations ;
- `GET /api/supervisor/violations` : liste des doubles attributions détectées ;
- `POST /api/supervisor/mode?locked=true|false` : bascule à chaud ;
- `POST /api/supervisor/demo/race` : scénario concurrent paramétrable.

#### Scénario de course

```powershell
# Mode non verrouillé : des violations apparaissent
Invoke-RestMethod -Method Post `
  "http://localhost:8082/api/supervisor/demo/race?philosophers=8&rounds=200&locked=false"

# Remise à zéro puis mode verrouillé : zéro violation
Invoke-RestMethod -Method Post "http://localhost:8082/api/supervisor/reset"
Invoke-RestMethod -Method Post `
  "http://localhost:8082/api/supervisor/demo/race?philosophers=8&rounds=200&locked=true"
```

#### Limites

- point de défaillance unique : si le superviseur tombe, plus personne ne mange ;
- centralisation : tout le trafic passe par un service ;
- le verrou est **local au superviseur** : il ne suffit pas si plusieurs superviseurs
  existent.

C'est néanmoins une solution simple, efficace, et une excellente référence de
comparaison.

### 6.3 `TOKEN` : protocole pair à pair

Chaque philosophe possède **un jeton** (le droit d'utiliser sa fourchette). Aucun
service central : les philosophes s'envoient des demandes et des jetons par HTTP.

Le protocole est détaillé en section 7. En résumé :

1. `Pi` possède `Fi` et son jeton.
2. Pour manger, il diffuse une demande horodatée à tous ses pairs.
3. Chaque détenteur de jeton sert la plus ancienne demande.
4. Si un philosophe détient un jeton mais n'a pas commencé à manger, il le cède à une
   demande plus ancienne : c'est la **préemption**, qui casse l'attente circulaire.
5. Le passage à `eating = true` et la vérification finale sont **atomiques**.
6. Les demandes et transferts sont **idempotents** (identifiants uniques).

### 6.4 `ZOOKEEPER` : coordination externe

Les fourchettes deviennent des verrous nommés `fork-1..fork-N` dans
`coordination-service`. Le contrat est indépendant du backend :

```java
LockResponse acquire(String lockName, LockRequest request);
boolean release(String lockName, LockReleaseRequest request);
List<LockState> locks();
```

- backend `local` : un `Semaphore(1, true)` par verrou, bail et reaper ;
- backend `zookeeper` : `InterProcessSemaphoreMutex` Curator, chemin `/locks/fork-N`,
  namespace `dining-philosophers`.

Détails en section 8.

---

## 7. Le protocole distribué à jetons en détail

C'est le cœur technique du projet. Il répond à la section 3.3 du sujet : garantir
l'exclusion mutuelle **sans superviseur central**.

### 7.1 Modèle et hypothèses

- `N` philosophes `P1..PN`, `N` fourchettes `F1..FN`.
- `Pi` est le **propriétaire initial** de `Fi` et de son jeton.
- Par défaut `Pi` veut `Fi` et `F(i+1)` ; la liste est configurable.
- Les philosophes se connaissent par une table `peers` : identifiant → URL.
- Le réseau peut perdre une réponse, retarder un message ou rendre un pair
  indisponible. Les messages peuvent être **dupliqués**.
- Aucun processus n'a d'horloge globale fiable.

Une fourchette n'est pas une ressource physique partagée : c'est un **droit d'accès**
matérialisé par un jeton unique. Le jeton est soit chez son propriétaire, soit chez un
seul emprunteur. Il n'est jamais dupliqué.

### 7.2 Horloge de Lamport et ordre total

`LamportClock` implémente la règle classique :

```text
tick()          : clock = clock + 1
update(remote)  : clock = max(clock, remote) + 1
```

L'ordre total utilisé pour comparer deux demandes est :

```text
(lamportClock, requesterId)
```

Le second critère départage deux demandes de même horodatage. Sans lui, deux demandes
concurrentes pourraient être ordonnées différemment selon le récepteur, ce qui casserait
la cohérence globale.

Propriété importante : si `a → b` (causalité), alors `clock(a) < clock(b)`. En revanche,
l'inverse n'est pas vrai : Lamport donne un ordre **total compatible avec la causalité**,
pas une datation physique.

### 7.3 Structures de données

| Structure | Rôle |
|---|---|
| `ForkToken` | présence du jeton et détenteur courant |
| `ForkRequestQueue` | file ordonnée par `(lamport, requesterId)` pour une fourchette |
| `queues` | une file par fourchette |
| `forkLocks` | un verrou par fourchette |
| `borrowedTokens` | jetons empruntés actuellement détenus |
| `seenRequestIds` / `seenTransferIds` | idempotence |
| `mealMonitor` | décision manger/céder et engagement atomique |
| `myRequest` | demande active du philosophe |
| `eating` | repas commencé |

### 7.4 Déroulement d'un repas

```text
1. Pi crée une demande (requestId, Pi, Lamport, [Fi, Fi+1])
2. Pi la diffuse à tous ses pairs
3. Chaque pair :
     - met à jour son horloge de Lamport
     - déduplique par requestId
     - insère la demande dans la file de chaque fourchette concernée
     - appelle dispatch() pour céder un jeton s'il y a lieu
4. Pi attend que les deux jetons soient présents (timeout 2500 ms)
5. Une fois les deux jetons là, il marque eating = true et mange
6. À la fin, il libère : eating = false, restitution des jetons empruntés, dispatch()
```

### 7.5 Préemption : comment éviter l'interblocage

Scénario classique : `P1` détient `F1` et attend `F2` ; `P2` détient `F2` et attend
`F3` ; ... ; `P5` détient `F5` et attend `F1`. Attente circulaire, interblocage.

Règle du projet :

> Si un philosophe détient un jeton, qu'il ne l'utilise pas encore (`eating = false`),
> et qu'une demande **plus ancienne** selon l'ordre total concerne ce jeton, il le cède
> immédiatement et poursuit son attente.

Comme l'ordre total est acyclique, le plus ancien demandeur finit toujours par obtenir
les deux jetons. L'attente circulaire est brisée.

Cas symétrique : si la demande locale est plus ancienne (ou égale), le philosophe garde
le jeton. C'est ce que vérifie :

```java
if (TokenRequest.TOTAL_ORDER.compare(myRequest, next) <= 0) {
    return; // je garde le jeton
}
// sinon : préemption
```

### 7.6 Le bug historique et sa correction

**Symptôme observé** par `TokenNetworkConcurrencyTest` :

```text
fourchette 2 détenue par P2 et par P1
```

**Cause** : une fenêtre entre la vérification finale des jetons et le marquage
`eating = true`. Un philosophe venait d'obtenir ses deux jetons, mais n'avait pas encore
marqué son repas comme commencé. Dans cet intervalle, `dispatch()` pouvait préempter un
jeton au profit d'une demande plus ancienne. Résultat : deux philosophes pouvaient
utiliser la même fourchette.

**Correction** : engagement atomique sous `mealMonitor`.

```java
synchronized (mealMonitor) {
    while (!allTokensHeld(forks)) {
        mealMonitor.wait(remainingMs);
    }
    eating = true; // engagement atomique avec la vérification
}
```

`dispatch()` prend le **même** moniteur avant de décider de céder un jeton. La décision
« manger » et la décision « céder » ne peuvent donc plus s'entrelacer.

**Leçon** : un test de concurrence qui vérifie un invariant global (aucune fourchette
doublement détenue) vaut mieux qu'une relecture attentive ; le bug était subtil et
n'apparaissait pas dans les tests séquentiels.

### 7.7 Ordre des verrous

Deux verrous :

- `forkLocks[forkId]` : protège l'état d'une fourchette et l'unicité du transfert ;
- `mealMonitor` : protège la décision manger/céder et l'engagement du repas.

L'ordre est **toujours** `forkLock → mealMonitor`. Les appels réseau sont effectués
**hors** des verrous. Cette discipline évite :

- les interblocages locaux entre deux threads ;
- les blocages prolongés pendant un timeout HTTP ;
- les cycles d'attente entre philosophes.

### 7.8 Idempotence

- Chaque demande porte un `requestId` unique.
- Chaque transfert porte un `transferId` unique.
- Un doublon est ignoré (mais une demande peut être réinsérée dans la file : elle a pu
  être servie puis perdue).
- Le destinataire d'un transfert mal adressé répond `accepted = false` sans modifier son
  état.

L'idempotence est indispensable : HTTP peut réémettre une requête après un timeout alors
que le serveur l'a déjà traitée.

### 7.9 Pannes, timeouts et restitution

| Situation | Comportement |
|---|---|
| Un pair ne répond pas | retry HTTP |
| Les jetons n'arrivent pas dans `token-timeout-ms` (2500 ms) | retransmission avec le **même** horodatage, jusqu'à 4 tentatives |
| Échec après toutes les tentatives | restitution des jetons déjà obtenus, `acquire` retourne `false` |
| Transfert incertain (réponse perdue) | le jeton n'est **pas** restauré localement : gel par sûreté |
| Redémarrage d'un philosophe | il repart avec ses jetons initiaux ; les jetons prêtés sont perdus |

Conserver le même horodatage lors des retransmissions est essentiel pour l'**équité** :
la priorité d'une demande ne se dégrade pas avec le temps.

### 7.10 Sûreté vs disponibilité

Si l'accusé de réception d'un transfert est perdu, deux hypothèses sont possibles :

1. le destinataire a reçu le jeton ;
2. il ne l'a pas reçu.

Restaurer le jeton localement dans le doute créerait **deux copies** du droit, donc une
violation possible de l'exclusion mutuelle. Le projet choisit de ne pas le restaurer :
la fourchette peut rester indisponible jusqu'à intervention. C'est un compromis
**sûreté avant disponibilité**, explicitement documenté.

Une amélioration possible : protocole de récupération à trois phases avec journal
persistant, ou génération de jetons (fencing tokens) avec un service de récupération.

### 7.11 Ce qu'il faut savoir dire

- Le jeton n'est pas la fourchette : c'est le **droit** de l'utiliser.
- L'ordre total `(Lamport, id)` rend les décisions déterministes.
- La préemption casse l'attente circulaire.
- L'engagement atomique évite la double utilisation.
- Les retransmissions gardent la priorité d'origine.
- Le transfert incertain est le point faible assumé : sûreté avant disponibilité.

---

## 8. ZooKeeper et les verrous distribués

### 8.1 Contrat

`coordination-service` expose un contrat unique, quel que soit le backend :

```text
POST /api/locks/{lockName}/acquire   { ownerId, timeoutMs, leaseMs }
POST /api/locks/{lockName}/release   { ownerId, leaseId }
GET  /api/locks
GET  /api/coordination/info
```

Une acquisition réussie retourne un `leaseId`. La libération exige le bon `leaseId` et
le bon propriétaire ; sinon `409 Conflict`.

### 8.2 Backend local

- un `Semaphore(1, true)` par verrou ;
- libération possible depuis un autre thread (indispensable en HTTP) ;
- bail avec `leaseId`, expiration et **reaper** planifié ;
- aucun prérequis d'infrastructure.

Le reaper libère un verrou dont le bail a expiré, ce qui évite qu'un client mort bloque
une fourchette indéfiniment.

### 8.3 Backend ZooKeeper

- `InterProcessSemaphoreMutex` de Curator, **non réentrant** ;
- chemin `/locks/fork-N` dans le namespace `dining-philosophers` ;
- bail applicatif au-dessus du verrou : le reaper libère après expiration ;
- si la session ZooKeeper expire, Curator supprime les nœuds éphémères et libère les
  verrous.

### 8.4 Pourquoi pas `InterProcessMutex` ?

`InterProcessMutex` est **réentrant** et mémorise le thread propriétaire. Dans un serveur
HTTP, l'acquisition et la libération peuvent être traitées par **deux threads
différents** : la libération échouerait. `InterProcessSemaphoreMutex` n'a pas cette
contrainte, tout en garantissant l'exclusion mutuelle.

### 8.5 Baux et session

Deux mécanismes se complètent :

| Mécanisme | Portée | Effet |
|---|---|---|
| Bail applicatif (`leaseMs`) | logique métier | le reaper libère un verrou trop longtemps détenu |
| Session ZooKeeper | infrastructure | si le client meurt, les nœuds éphémères disparaissent |

Le bail applicatif est nécessaire car le verrou ZooKeeper seul ne sait pas si le client
est encore **vivant mais bloqué** ou s'il a réellement terminé.

### 8.6 Ce qu'il faut savoir dire

- ZooKeeper fournit l'exclusion mutuelle, pas la politique de repas.
- Le bail évite les verrous orphelins.
- La session ZooKeeper gère la mort du client.
- Le service de coordination est un point de défaillance unique s'il n'est pas répliqué.

---

## 9. Comparaison des trois approches

| Critère | Superviseur | Jetons | ZooKeeper |
|---|---|---|---|
| Point de défaillance unique | oui | non | oui (service de coordination) |
| Complexité du protocole | faible | élevée | moyenne (déléguée) |
| Messages par repas | 2 requêtes HTTP | diffusion à N-1 pairs + transferts | 2 requêtes HTTP |
| Équité | verrou équitable local | ordre de Lamport | ordre des nœuds ZooKeeper |
| Tolérance aux pannes | aucune | partielle (messages perdus) | session ZK + baux |
| Déploiement | trivial | trivial | infrastructure requise |
| Idéal pour | prototypage, comparaison | système pair à pair | production avec infrastructure |

Le projet ne prétend pas qu'une solution est « meilleure ». Il montre le **compromis**
entre simplicité, couplage, disponibilité et coût de déploiement.

---

## 10. Architecture Master-Worker

### 10.1 Rôles et transport

`graph-service` peut être `MASTER`, `WORKER` ou `BOTH` (`GRAPH_ROLE`). Le transport est :

- `http` : REST entre microservices (Compose, Kubernetes) ;
- `in-process` : Workers simulés dans la même JVM (local, tests, benchmark).

Chaque Worker possède un identifiant et une URL. En Kubernetes, les Workers sont un
`StatefulSet` à 3 réplicas avec identité stable `graph-worker-0..2`.

### 10.2 Partitionnement

`GraphPartitioner` propose trois stratégies :

| Stratégie | Principe | Propriété |
|---|---|---|
| `RANGE` | intervalles contigus dans l'ordre des nœuds | simple, localité, dépend de l'ordre |
| `ROUND_ROBIN` | distribution cyclique | équilibrage à ±1 nœud |
| `HASH` | hachage mélangé du nom | stable et indépendant de l'ordre |

Chaque partition contient les nœuds attribués et leur liste de successeurs. Les arcs
sortants vers d'autres partitions restent visibles : le nœud cible n'est jamais recalculé
ailleurs, donc le degré sortant est compté **exactement une fois**.

### 10.3 Degré distribué

```text
1. Le Master découpe le graphe en k partitions.
2. Il affecte chaque partition à un Worker (préférence partition.index % workers).
3. Il envoie la partition (liste d'adjacence) puis la tâche DegreeTask.
4. Chaque Worker calcule le degré sortant de ses nœuds.
5. Le Master fusionne les résultats partiels.
```

Points importants :

- la tâche porte un identifiant unique `degree-<uuid>-<partition>` ;
- le Worker met le résultat en cache par `taskId` (idempotence) ;
- le Master vérifie qu'aucun nœud ne manque ; sinon il échoue explicitement (`503` ou
  exception métier) au lieu de retourner un résultat partiel silencieux ;
- `crossPartitionEdges` mesure le coût de communication du découpage.

### 10.4 Accessibilité : BFS distribué

Le Master exécute un BFS **par frontières** :

```text
frontière = {source}
tant que frontière non vide :
    répartir les nœuds de la frontière entre les Workers propriétaires
    chaque Worker renvoie les successeurs des nœuds qu'il possède
    le Master déduplique les nœuds visités et mémorise un parent
    construire la nouvelle frontière
    si la cible est visitée : terminer
reconstruire le chemin à partir des parents
```

Propriétés :

- `source == target` : `reachable = true`, `path = [source]`, `iterations = 0` ;
- cible inatteignable : `reachable = false`, `path = []` ;
- source ou cible inconnue : `400` ;
- le chemin retourné est valide mais pas nécessairement le plus court si un Worker a
  échoué et que l'expansion locale a changé l'ordre de découverte.

### 10.5 Tolérance aux pannes

| Mécanisme | Portée |
|---|---|
| Timeout | un appel Master → Worker ne bloque pas indéfiniment (`2000 ms`) |
| Retry | `max-attempts = 3` avec backoff (`100 ms`) |
| Circuit breaker | par Worker, ouverture après 50 % d'échec sur 10 appels, 5 s |
| Redistribution | la partition est renvoyée à un autre Worker |
| Repli local | si aucun Worker ne répond, le Master calcule lui-même |
| Idempotence | cache par `taskId` côté Worker |
| Injection de pannes | `NONE`, `ERROR`, `FLAKY`, `SLOW` côté Worker |

Quand le repli local est utilisé, la réponse porte `degraded = true`. Le résultat reste
**correct** ; seule la parallélisation est perdue. C'est une distinction importante à
l'oral : *dégradé* ne veut pas dire *faux*.

### 10.6 Benchmark

`POST /api/master/benchmark` compare :

- une référence **séquentielle** ;
- 1 à `maxWorkers` Workers ;
- `repetitions` exécutions par configuration ;
- `speedup = sequentialMs / averageMs` ;
- `correct =` résultat distribué identique à la référence.

Sur de petits graphes, `speedup < 1` est normal : la sérialisation JSON, le transport et
la coordination dépassent le temps de calcul. Le benchmark illustre les **limites du
parallélisme**, pas une performance absolue.

### 10.7 Limites

- le Master n'est **pas répliqué** : sa panne arrête le calcul ;
- pas de persistance des partitions ni des résultats ;
- le transport `in-process` ne simule pas la latence réseau réelle ;
- le benchmark local inclut le transport et la sérialisation.

---

## 11. Observabilité

### 11.1 Modèle d'événements

`PhilosopherEvent` est le seul format d'observation :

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

Types : `THINKING`, `HUNGRY`, `EATING`, `DONE`, `FORK_ACQUIRED`, `FORK_RELEASED`,
`FORK_DENIED`, `TOKEN_SENT`, `TOKEN_RECEIVED`, `REQUEST_SENT`, `REQUEST_RECEIVED`,
`LOCK_ACQUIRED`, `LOCK_RELEASED`, `LOCK_DENIED`, `ERROR`.

### 11.2 Ingestion

- `POST /api/events` : un événement, réponse `202 Accepted` ;
- `POST /api/events/batch` : lot ;
- déduplication par `eventId` ;
- bornes : 2000 événements par philosophe, 20000 au total, 50000 identifiants suivis.

Un doublon retourne `accepted = false`, `duplicate = true`, toujours en `202` : ce n'est
pas une erreur, c'est le comportement attendu d'un système idempotent.

### 11.3 Reconstruction de l'état

`DashboardService` rejoue l'historique de chaque philosophe :

| Événement | Effet |
|---|---|
| `HUNGRY` | mémorise le début d'attente |
| `EATING` | incrémente les repas, calcule l'attente |
| `DONE` / `THINKING` | remet l'état à `THINKING` |
| `FORK_ACQUIRED` / `LOCK_ACQUIRED` | ajoute les fourchettes détenues |
| `FORK_RELEASED` / `LOCK_RELEASED` | les retire |

Le tableau de bord expose aussi :

- `starved` : philosophes dont l'attente dépasse le seuil de famine ;
- `forkConflicts` : doubles détentions détectées ;
- `totalDenials` : refus ;
- `averageWaitMs` : attente moyenne `HUNGRY → EATING`.

### 11.4 SSE

`GET /api/events/stream` diffuse :

- un événement `connected` à l'abonnement ;
- un événement `event` par nouvel événement ;
- un commentaire `heartbeat` toutes les 15 secondes.

Le tableau de bord utilise `EventSource`. SSE a été préféré à WebSocket car le flux est
**unidirectionnel** serveur → client, texte, et se reconnecte automatiquement.

### 11.5 Kafka optionnel

Kafka est un **canal supplémentaire**, jamais obligatoire :

- HTTP reste le transport nominal ;
- si `KAFKA_ENABLED=true`, le même événement est publié sur `dining.events` ;
- si `MONITOR_KAFKA_ENABLED=true`, le moniteur consomme Kafka ;
- la déduplication par `eventId` évite le double comptage.

Topics déclarés : `dining.events`, `dining.token-requests`, `dining.token-transfers`,
`graph.tasks`, `graph.results`. Seul `dining.events` est réellement produit/consommé ;
les autres documentent une extension possible.

### 11.6 Limites

- l'ordre d'arrivée n'est pas garanti entre philosophes : la détection de conflit est
  **best effort**, pas une preuve formelle ;
- les historiques sont bornés ;
- le tableau de bord utilise l'ordre d'arrivée, pas l'ordre causal de Lamport ;
- les événements perdus ne sont pas rejoués ;
- le moniteur est un **observateur**, pas une source de vérité.

---

## 12. Tests : quoi, pourquoi, comment

### 12.1 Répartition des 125 tests

| Module | Tests | Classes principales |
|---|---:|---|
| `dining-common` | 10 | `LamportClockTest` (4), `ForkRequestQueueTest` (4), `GraphPayloadTest` (2) |
| `philosopher-service` | 25 | `TokenProtocolTest` (6), `PhilosopherControllerTest` (5), `PhilosopherAgentTest` (3), `NaiveSupervisedStrategyTest` (5), `SupervisedStrategyTest` (3), `ZookeeperStrategyTest` (2), `TokenNetworkConcurrencyTest` (1) |
| `monitor-service` | 15 | `DashboardServiceTest` (5), `MonitorControllerTest` (5), `EventStoreTest` (4), `MonitorSseIntegrationTest` (1) |
| `supervisor-service` | 13 | `ForkRegistryTest` (8), `SupervisorControllerTest` (5) |
| `coordination-service` | 13 | `LocalLockManagerTest` (6), `LockControllerTest` (4), `ZookeeperLockManagerTest` (3) |
| `graph-service` | 49 | `GraphPartitionerTest` (11), `MasterServiceTest` (11), `MasterControllerTest` (8), `WorkerServiceTest` (8), `GraphGeneratorTest` (6), `HttpWorkerTransportTest` (5) |
| **Total** | **125** | |

Le test `ZookeeperLockManagerDockerTest` ajoute 1 test lorsqu'il est activé, soit **126**
avec Docker. Le test HTTP multi-instances est tagué `integration-http` et s'exécute à part.

### 12.2 Les tests à connaître

#### `TokenNetworkConcurrencyTest`

C'est le test le plus important du protocole :

- 5 philosophes, 5 jetons, 5 repas par philosophe ;
- réseau en mémoire synchrone ;
- threads virtuels ;
- vérifie que chaque philosophe obtient ses 5 repas ;
- vérifie qu'aucune fourchette n'est détenue par deux philosophes au même instant ;
- vérifie que le test se termine en moins de 90 secondes (pas d'interblocage).

C'est lui qui a révélé le bug de la fenêtre entre vérification et `eating = true`.

#### `ForkRegistryTest.lockedModeIsAtomic` / `unsafeModeAllowsDoubleAllocation`

Le test lance plusieurs threads sur le registre :

- mode verrouillé : zéro violation ;
- mode non verrouillé : au moins une double attribution, sinon la fenêtre de course
  n'est pas réellement testée.

#### `HttpWorkerTransportTest`

Le transport construit son propre `RestClient` avec des timeouts, donc
`MockRestServiceServer` ne peut pas l'intercepter. Le test démarre un **vrai serveur HTTP
JDK** sur un port éphémère. Il vérifie : appel nominal, retry, ouverture du disjoncteur,
timeout, ping.

#### `ZookeeperLockManagerTest`

Démarre un **vrai serveur ZooKeeper en mémoire** avec `curator-test`, sans Docker :

- acquisition, bail, libération ;
- exclusion mutuelle entre deux clients Curator distincts ;
- expiration d'un bail et réattribution.

C'est ce test qui permet de dire que le backend ZooKeeper est couvert même sans Docker.

### 12.3 Commandes

```powershell
mvn -B test                                            # tests locaux
mvn -B clean verify                                    # build + tests + jars
mvn -B -pl philosopher-service -am test                # un module
mvn -B -pl philosopher-service -am -Dtest=TokenNetworkConcurrencyTest test
mvn -B test -Dexcluded.groups=integration-http          # inclut le test Docker
mvn -B -pl philosopher-service -am -Dtest=PhilosopherHttpIntegrationTest `
  -Dsurefire.failIfNoSpecifiedTests=false -Dgroups=integration-http `
  -Dexcluded.groups=docker test                        # 3 philosophes HTTP réels
```

> Toujours utiliser `-pl <module> -am`. Sans `-am`, Maven ne construit pas
> `dining-common` et le module échoue sur une dépendance non résolue.

### 12.4 Reproductibilité

- pas de dépendance à l'ordre d'exécution ;
- pas de port fixe pour les tests ;
- délais courts mais suffisants ;
- assertions sur des invariants, pas sur des timings précis ;
- pannes injectées de manière déterministe (`ERROR`, `FLAKY`, `SLOW`).

### 12.5 Ce qui n'est pas testé

| Point | Raison | Piste |
|---|---|---|
| Perte de messages HTTP | réseau en mémoire fiable | proxy fautif, chaos testing |
| Transfert incertain de jeton | comportement conservateur volontaire | serveur qui perd la réponse |
| Panne du Master | non répliqué | leader election, réplication |
| Montée en charge réelle | hors périmètre | JMH / Gatling |
| Sécurité | hors périmètre | authentification, TLS |
| Persistance après redémarrage | moniteur en mémoire | Kafka + base |

### 12.6 Interpréter un échec

1. Lire `module/target/surefire-reports/com.ing2...Test.txt`.
2. Vérifier s'il s'agit d'un test `docker` lancé sans Docker.
3. Pour un échec de concurrence, relancer la classe plusieurs fois.
4. Pour un échec de port, vérifier 8081-8084 et 8091-8095.
5. Pour un échec de contexte Spring, lire la cause racine (propriété ou bean
   conditionnel).

---

## 13. DevOps : Docker, Kafka, Kubernetes, CI/CD

### 13.1 Dockerfile générique

Un seul `Dockerfile` construit n'importe lequel des cinq services :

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

Points à savoir :

- **multi-stage** : le JDK Maven reste dans l'étape de build, l'image finale ne contient
  que le JRE et le jar ;
- les `ARG` déclarés avant le premier `FROM` doivent être **re-déclarés** dans chaque
  étape, sinon `${MODULE}` est vide et le build échoue ;
- `COPY . .` simplifie le build multi-module ; `.dockerignore` exclut les `target/` ;
- pas de couche de cache Maven dédiée : une optimisation serait de copier d'abord les
  `pom.xml` ;
- l'image ne crée pas d'utilisateur non-root dédié : à faire avant la production.

### 13.2 Docker Compose

Le Compose démarre la plateforme complète :

- réseau bridge `dining`, résolution par nom de service ;
- ZooKeeper 3.9.3 et Kafka 3.9.1 en mode KRaft (un seul nœud combiné
  `broker,controller`) ;
- 5 philosophes en `TOKEN`, avec tables de pairs croisées ;
- Master + 3 Workers en transport HTTP ;
- moniteur avec consommation Kafka activée ;
- coordination en backend `zookeeper`.

`depends_on` garantit l'ordre de démarrage du conteneur, **pas** que le service est prêt.
Les clients ont des timeouts courts et des retries ; pour un démarrage plus robuste, il
faudrait des healthchecks et `condition: service_healthy`.

### 13.3 Kafka

- Kafka est un **canal optionnel** d'événements ;
- un seul topic est réellement utilisé : `dining.events` ;
- le mode KRaft évite ZooKeeper pour le cluster Kafka ;
- un seul broker, réplication 1 : suffisant pour la démo, pas pour la production.

### 13.4 Kubernetes

Le kustomization agrège :

```text
namespace.yaml
configmap.yaml
infrastructure.yaml   # ZooKeeper + Kafka
services.yaml         # monitor, supervisor, coordination
graph.yaml            # StatefulSet Workers + Deployment Master
philosophers.yaml     # 5 Deployments + Services
```

Particularités :

- `StatefulSet` `graph-worker` : 3 réplicas, Service headless, identité stable ;
- Master : 1 réplica, URLs des Workers dans des variables ;
- philosophes : identité fixe, ce ne sont **pas** des réplicas interchangeables ;
- ConfigMap `dining-config` : URLs internes, Kafka, transport ;
- sondes `readiness` et `liveness` sur `/actuator/health` ;
- requests/limits explicites.

Limites : ZooKeeper 1 réplica, Kafka 1 broker, Master 1 réplica, pas de TLS/auth, pas de
NetworkPolicy, pas de PVC.

### 13.5 CI/CD GitHub Actions

Fichier `.github/workflows/ci.yml`.

| Job | Déclencheur | Contenu |
|---|---|---|
| `build` | push, PR, manuel | JDK 21 Temurin, cache Maven, `mvn -B -ntp verify`, rapports Surefire |
| `docker` | après `build` | matrice des 5 modules, `push: false` |
| `integration-docker` | manuel | `mvn test -Dexcluded.groups=integration-desactivee` |

La CI ne déploie pas, ne pousse pas d'images, ne fait pas d'analyse de sécurité ni de
test de charge. Ce sont des ajouts naturels pour une mise en production.

### 13.6 `verify_devops.py`

Sans Docker ni cluster, le script vérifie 400+ invariants :

- `Dockerfile` : `ARG` re-déclarés, chemin du jar, `EXPOSE ${PORT}` ;
- Compose : modules, images, ports, réseau, `depends_on`, variables, URLs internes ;
- Kubernetes : images, `containerPort`, sondes, sélecteurs, ConfigMap, ressources ;
- cohérence croisée avec les `application.yml`.

```powershell
python scripts/verify_devops.py
python scripts/verify_devops.py --verbose
```

Code retour `1` si une incohérence est détectée : utilisable en CI.

---

## 14. Démonstration pas à pas pour l'oral

Durée cible : 8 à 12 minutes. Garder un terminal, un navigateur et le dashboard ouverts.

### Étape 0 — Vérification (30 s)

```bat
DEMARRER.bat --check
```

Dire : « le script vérifie Java 21, Maven, Git, Python et Docker ; Docker est optionnel.
Un `JAVA_HOME` cassé est détecté et corrigé. »

### Étape 1 — Démarrage (1 min 30)

```bat
DEMARRER.bat --run
```

- 9 fenêtres s'ouvrent (une par service) ;
- le navigateur ouvre http://localhost:8081 ;
- attendre que les philosophes soient `EATING`/`THINKING`.

Vérification rapide :

```powershell
Invoke-RestMethod http://localhost:8081/api/dashboard | ConvertTo-Json -Depth 5
```

Dire : « cinq philosophes en mode `TOKEN`, zéro conflit, les repas progressent. »

### Étape 2 — Protocole à jetons (1 min)

```powershell
Invoke-RestMethod http://localhost:8091/api/token/state | ConvertTo-Json -Depth 5
Invoke-RestMethod http://localhost:8091/api/philosopher | ConvertTo-Json -Depth 5
```

Montrer :

- `ownedFork` et `ownedTokenPresent` ;
- `borrowedTokens` ;
- `pendingRequests` ;
- `lamportClock` qui avance ;
- `averageWaitMs`.

Dire : « le jeton est un droit, pas la fourchette ; les demandes sont ordonnées par
Lamport et identifiant ; la préemption casse l'attente circulaire. »

### Étape 3 — Superviseur : course vs verrou (1 min 30)

```powershell
# Mode non verrouillé
Invoke-RestMethod -Method Post `
  "http://localhost:8082/api/supervisor/demo/race?philosophers=8&rounds=200&locked=false"

# Reset puis mode verrouillé
Invoke-RestMethod -Method Post "http://localhost:8082/api/supervisor/reset"
Invoke-RestMethod -Method Post `
  "http://localhost:8082/api/supervisor/demo/race?philosophers=8&rounds=200&locked=true"
```

Attendu :

| Mode | `violations` |
|---|---:|
| non verrouillé | > 0 |
| verrouillé | 0 |

Dire : « le délai `unsafe-delay-micros` rend la fenêtre de course reproductible. En mode
verrouillé, vérification et réservation sont atomiques sous un verrou équitable. »

### Étape 4 — Graphe Master-Worker (2 min)

```powershell
$graph = Invoke-RestMethod -Method Post http://localhost:8084/api/master/graph `
    -ContentType application/json -Body '{"nodes":1000,"averageDegree":4,"seed":42}'

$degreeBody = @{ graph = $graph; partitions = 3 } | ConvertTo-Json -Depth 20 -Compress
$degree = Invoke-RestMethod -Method Post http://localhost:8084/api/master/degree `
    -ContentType application/json -Body $degreeBody
$degree | ConvertTo-Json -Depth 5
```

Montrer :

- `nodeCount = 1000` ;
- `degrees` contient exactement 1000 entrées ;
- `workersUsed` ;
- `crossPartitionEdges` ;
- `degraded = false`.

Puis l'accessibilité :

```powershell
$reachBody = @{ graph = $graph; source = "n0"; target = "n999"; partitions = 3 } |
    ConvertTo-Json -Depth 20 -Compress
$reach = Invoke-RestMethod -Method Post http://localhost:8084/api/master/reachability `
    -ContentType application/json -Body $reachBody
$reach | ConvertTo-Json -Depth 5
```

Montrer `reachable = true`, `visited`, `iterations`, `path`.

Puis le benchmark :

```powershell
Invoke-RestMethod -Method Post http://localhost:8084/api/master/benchmark `
    -ContentType application/json `
    -Body '{"nodes":500,"averageDegree":4,"maxWorkers":3,"repetitions":2,"seed":7}' |
    ConvertTo-Json -Depth 5
```

Dire : « le benchmark compare la référence séquentielle et 1 à 3 Workers ; `correct`
vérifie que le résultat distribué est identique. Sur un petit graphe, le speedup peut
être inférieur à 1 : le transport domine. »

### Étape 5 — Panne et repli (1 min, Compose idéalement)

En transport HTTP (Compose) :

```powershell
# Injecter une panne sur un Worker
Invoke-RestMethod -Method Post http://localhost:8091/api/worker/fault `
    -ContentType application/json -Body '{"mode":"ERROR"}'
```

Puis relancer un calcul de degré : `degraded = true`, résultat toujours correct.

En local `in-process`, les Workers sont des objets internes au Master : l'endpoint
`/api/worker/fault` agit sur le Worker HTTP local, pas sur les Workers logiques du
transport `in-process`. Pour une démonstration de panne réaliste, utiliser Compose ou
Kubernetes.

### Étape 6 — Coordination (1 min)

```powershell
$body = '{"ownerId":"P1","timeoutMs":1000,"leaseMs":30000}'
$lock = Invoke-RestMethod -Method Post http://localhost:8083/api/locks/fork-1/acquire `
    -ContentType application/json -Body $body
$lock | ConvertTo-Json

# Deuxième acquisition : refus
Invoke-RestMethod -Method Post http://localhost:8083/api/locks/fork-1/acquire `
    -ContentType application/json -Body '{"ownerId":"P2","timeoutMs":1000,"leaseMs":30000}'

# Libération avec le bon bail
Invoke-RestMethod -Method Post http://localhost:8083/api/locks/fork-1/release `
    -ContentType application/json -Body (@{ ownerId = "P1"; leaseId = $lock.leaseId } | ConvertTo-Json)
```

Dire : « backend local par défaut ; en Compose, le même contrat utilise Curator et
ZooKeeper. `InterProcessSemaphoreMutex` est non réentrant, ce qui est indispensable en
HTTP. »

### Étape 7 — Arrêt propre (30 s)

```bat
DEMARRER.bat --stop
```

Puis :

```powershell
@(8081,8082,8083,8084,8091,8092,8093,8094,8095 |
  Where-Object { Get-NetTCPConnection -LocalPort $_ -State Listen -ErrorAction SilentlyContinue })
```

Attendu : aucun port. Dire : « `--stop` ne tue que les jars du projet, pas tous les
processus Java. »

### Plan B

| Problème | Réaction |
|---|---|
| Un service ne répond pas | consulter sa fenêtre / son log, vérifier le port |
| Port occupé | `--stop`, puis relancer |
| Dashboard vide | vérifier `MONITOR_URL` et les logs philosophes |
| `degraded = true` | normal si un Worker est tombé ; vérifier `/api/master/workers` |
| Philosophes bloqués en `HUNGRY` | vérifier `/api/token/state` et la table des pairs |

---

## 15. Questions d'oral et réponses

### 15.1 Conception et architecture

**Pourquoi des microservices pour un problème philosophique ?**
Le problème sert de prétexte : l'objectif est de montrer les difficultés d'un système
réparti (pas de mémoire partagée, messages perdus, pannes). Chaque philosophe est
autonome, ce qui rend les stratégies comparables et déployables indépendamment.

**Pourquoi six modules ?**
Un module de contrats partagés (`dining-common`) et cinq services déployables. Cela évite
les dépendances croisées et permet de compiler ou tester un service sans les autres.

**Pourquoi `dining-common` ne dépend de rien ?**
Il ne contient que des records, enums et classes utilitaires. Aucun framework
d'infrastructure : les services restent libres de leur transport.

**Pourquoi les threads virtuels ?**
La boucle d'un philosophe bloque longtemps (attente, sommeil). Les threads virtuels
permettent d'en avoir beaucoup sans coût mémoire, tout en gardant un modèle de code
simple.

**Comment la configuration est-elle gérée ?**
`application.yml` + variables d'environnement, avec des valeurs par défaut utilisables
sans infrastructure. Les propriétés sont regroupées dans des `@ConfigurationProperties`
validées.

**Pourquoi HTTP plutôt que gRPC ou messages ?**
HTTP/JSON est lisible, observable et sans génération de code. Kafka est ajouté comme
canal optionnel pour illustrer l'asynchrone.

**Pourquoi Problem Details ?**
Format standard RFC 9457, lisible par les clients, avec `title`, `status`, `detail`,
`instance`. Chaque service a un `ApiExceptionHandler`.

**Où sont les points de défaillance unique ?**
Le superviseur, le service de coordination (s'il n'est pas répliqué) et le Master. Le
protocole à jetons n'en a pas, mais il est plus complexe.

### 15.2 Protocole à jetons

**Qu'est-ce qu'un jeton ?**
Le droit d'utiliser une fourchette. Il est unique et se trouve soit chez son
propriétaire, soit chez un seul emprunteur. La fourchette physique n'est jamais
partagée en mémoire.

**Pourquoi une horloge de Lamport ?**
Parce qu'il n'y a pas d'horloge globale fiable. Lamport fournit un ordre total compatible
avec la causalité, suffisant pour ordonner les demandes de façon déterministe.

**Pourquoi `(lamportClock, requesterId)` et pas seulement Lamport ?**
Deux demandes peuvent avoir le même compteur. Le départage par identifiant garantit que
tous les nœuds choisissent le même ordre.

**Comment évitez-vous l'interblocage ?**
Par préemption : un philosophe qui détient un jeton mais n'a pas commencé à manger le
cède à une demande plus ancienne. L'ordre total étant acyclique, l'attente circulaire ne
peut pas persister.

**Comment évitez-vous la famine ?**
Les demandes sont servies dans l'ordre FIFO logique. Une retransmission conserve son
horodatage d'origine, donc sa priorité ne se dégrade pas.

**Pourquoi le bug de concurrence est-il intéressant ?**
Il montrait une fenêtre entre la vérification des jetons et `eating = true`. Un jeton
pouvait être préempté juste après la vérification. La correction est un engagement
atomique sous `mealMonitor`, partagé avec `dispatch()`. C'est un vrai bug de protocole,
pas un bug de code applicatif.

**Comment garantissez-vous qu'un jeton n'est pas dupliqué ?**
Un seul détenteur à la fois, transferts idempotents par `transferId`, décision et
marquage atomiques sous `forkLock`, et jamais de restauration locale en cas de transfert
incertain.

**Que se passe-t-il si la réponse d'un transfert est perdue ?**
Le jeton est **gelé** : on ne le restaure pas localement pour ne jamais créer deux
copies. La fourchette peut devenir indisponible. C'est le compromis sûreté avant
disponibilité.

**Pourquoi ne pas utiliser Raft ?**
Raft donnerait un consensus fort, mais c'est disproportionné pour le sujet et beaucoup
plus complexe. Le projet préfère montrer un protocole pair à pair compréhensible, avec
ses limites.

**Que se passe-t-il si un philosophe redémarre ?**
Il repart avec ses jetons initiaux. Les jetons qu'il avait prêtés sont perdus : c'est une
limite de l'absence de persistance.

**Combien de messages par repas ?**
Une diffusion à N-1 pairs pour la demande, puis des transferts de jetons. C'est plus
coûteux qu'un superviseur (2 requêtes), mais sans point central.

### 15.3 Superviseur et ZooKeeper

**Pourquoi un superviseur central ?**
C'est la solution la plus simple et une excellente référence : elle montre le verrou, la
section critique et la course. Elle sert de comparaison aux approches distribuées.

**Comment le superviseur garantit-il l'exclusion mutuelle ?**
Un `ReentrantLock(true)` équitable protège vérification et réservation. L'acquisition de
deux fourchettes est tout ou rien : si une est prise, aucune n'est attribuée.

**Pourquoi un verrou équitable ?**
Pour éviter la famine : les threads sont servis dans l'ordre d'arrivée.

**Pourquoi le mode non verrouillé existe-t-il ?**
Pour reproduire la faille de la section 3.1 et prouver que le correctif est nécessaire.
Le délai configurable rend la course reproductible.

**Pourquoi ZooKeeper ?**
Pour déléguer la coordination à un système éprouvé, avec nœuds éphémères et sessions.
Cela montre une alternative industrielle au protocole maison.

**Pourquoi `InterProcessSemaphoreMutex` et pas `InterProcessMutex` ?**
Parce que `InterProcessMutex` est réentrant et lié au thread. En HTTP, acquisition et
libération peuvent être deux threads différents ; la libération échouerait.

**Que se passe-t-il si la session ZooKeeper expire ?**
Curator supprime les nœuds éphémères, donc les verrous sont libérés. Le bail applicatif
gère en plus les clients vivants mais bloqués.

**Superviseur, jetons ou ZooKeeper : lequel choisir ?**
Cela dépend du compromis : simplicité (superviseur), absence de point central (jetons),
infrastructure éprouvée (ZooKeeper). Le projet montre les trois, sans dogme.

### 15.4 Master-Worker et graphe

**Pourquoi trois stratégies de partitionnement ?**
Pour comparer les propriétés : `RANGE` est simple et local, `ROUND_ROBIN` équilibre,
`HASH` est stable et indépendant de l'ordre des nœuds.

**Comment garantissez-vous un degré exact ?**
Chaque nœud n'appartient qu'à une partition. Son degré sortant est calculé une seule fois
par le Worker propriétaire, y compris pour les arcs vers d'autres partitions. Le Master
fusionne sans double comptage et vérifie qu'aucun nœud ne manque.

**Comment fonctionne le BFS distribué ?**
Le Master envoie la frontière courante aux Workers propriétaires. Chaque Worker renvoie
les successeurs des nœuds qu'il possède. Le Master déduplique, mémorise les parents et
construit la frontière suivante.

**Que signifie `degraded = true` ?**
Qu'un Worker a échoué et que le Master a calculé localement une partie du résultat. Le
résultat reste correct ; seule la parallélisation est perdue.

**Comment testez-vous les pannes ?**
Injection `ERROR`, `FLAKY`, `SLOW` côté Worker ; tests de retry, disjoncteur, timeout,
redistribution et repli local.

**Pourquoi le Master n'est-il pas répliqué ?**
C'est une limite assumée. Une réplication demanderait une élection de leader et une
gestion d'état, hors périmètre pédagogique.

**Pourquoi le speedup est-il parfois inférieur à 1 ?**
Parce que le benchmark inclut la sérialisation JSON, le transport et la coordination. Sur
un petit graphe, ce coût dépasse le temps de calcul.

**Le résultat distribué est-il vérifié ?**
Oui : le benchmark compare chaque exécution à la référence séquentielle et expose
`correct`.

### 15.5 Tests et qualité

**Pourquoi 125 tests ?**
Le nombre n'est pas un objectif : les tests couvrent les invariants qui comptent
(exclusion mutuelle, progression, équité, idempotence, pannes, exactitude des calculs).

**Comment testez-vous la concurrence de façon fiable ?**
Avec un invariant global (aucune fourchette doublement détenue), des threads virtuels, un
réseau synchrone et un délai contrôlé pour la course du superviseur. Le test est répété
et doit se terminer dans un délai borné.

**Pourquoi Testcontainers est-il exclu par défaut ?**
Parce que Docker n'est pas toujours disponible. Le backend ZooKeeper est déjà couvert par
un serveur en mémoire (`curator-test`). Le test conteneurisé valide l'image de
déploiement, pas la logique.

**Comment savoir si un test a échoué ?**
Lire le rapport Surefire du module. Pour un test de concurrence, relancer plusieurs fois.
Pour un port occupé, vérifier les processus locaux.

**Qu'est-ce qui n'est pas testé ?**
La perte réelle de messages, le transfert incertain, la panne du Master, la charge, la
sécurité et la persistance. Ces limites sont documentées.

### 15.6 DevOps et production

**Pourquoi un Dockerfile générique ?**
Pour éviter cinq fichiers presque identiques. `MODULE` et `PORT` sont passés en
`--build-arg`, avec re-déclaration dans chaque étape.

**Pourquoi Kafka n'est-il pas obligatoire ?**
Pour que le projet compile, se teste et se démontre sans infrastructure. Kafka illustre
l'asynchrone quand il est disponible.

**Pourquoi `depends_on` ne suffit-il pas ?**
Il attend le démarrage du conteneur, pas la disponibilité du service. Il faudrait des
healthchecks et `condition: service_healthy`.

**Comment déployez-vous sur Kubernetes ?**
`kubectl apply -k k8s/` après avoir construit les images. Les Workers sont un
StatefulSet, le Master un Deployment, les philosophes des Deployments à identité fixe.

**Quelles sont les limites de sécurité ?**
Pas de TLS, pas d'authentification, pas de gestion de secrets, endpoints de démonstration
ouverts (`/reset`, `/fault`, `/demo/race`). Ce n'est pas prêt pour la production.

**Que feriez-vous avant une mise en production ?**
TLS et authentification, protection des endpoints de démo, secrets gérés, NetworkPolicies,
ZooKeeper et Kafka répliqués, Master répliqué ou élu, persistance des événements, scan
d'images, observabilité centralisée.

**Quelle serait la prochaine étape technique ?**
Un protocole de récupération des jetons gelés, une réplication du Master, et une
persistance des événements pour rejouer l'historique.

---

## 16. Bugs corrigés, pièges et diagnostic

### 16.1 Le bug de concurrence du protocole

Voir section 7.6. C'est le bug le plus pédagogique du projet : un test d'invariant a
révélé une fenêtre de quelques instructions entre vérification et engagement.

### 16.2 La course du superviseur

Le mode non verrouillé doit produire des violations, sinon la démonstration ne prouve
rien. Le délai `unsafe-delay-micros` élargit la fenêtre entre lecture et écriture. En
mode verrouillé, le même scénario doit produire zéro violation.

### 16.3 `--stop` tuait son propre processus

Le motif de recherche (`philosopher-service-1.0.0.jar`, etc.) apparaissait aussi dans la
ligne de commande du processus PowerShell qui exécutait le stop. Le filtre
`Name -eq 'java.exe'` a été ajouté : seuls les vrais processus Java du projet sont
arrêtés.

### 16.4 `JAVA_HOME` cassé et shim Oracle

Un `JAVA_HOME` pointant vers une jonction morte provoquait un échec de `java -version`
avec le code `-1073740791` (`0xC0000409`). Le script détecte un `JAVA_HOME` invalide,
cherche un JDK 21 installé et le remplace. Le shim Oracle
(`C:\Program Files\Common Files\Oracle\Java\javapath`) peut aussi masquer le bon JDK :
le script privilégie un chemin explicite.

### 16.5 `mvn -pl` sans `-am`

Maven ne construit pas `dining-common` et le module échoue sur une dépendance non
résolue. Toujours utiliser `-pl <module> -am`.

### 16.6 Ports occupés

Un service résiduel occupe 8081-8084 ou 8091-8095. Utiliser `DEMARRER.bat --stop`, puis
vérifier :

```powershell
Get-NetTCPConnection -LocalPort 8081 -State Listen
```

### 16.7 Docker absent

Sans Docker Desktop :

- Compose, Kubernetes et Testcontainers ne sont pas disponibles ;
- les 125 tests locaux passent quand même ;
- `ZookeeperLockManagerTest` couvre ZooKeeper en mémoire ;
- Kafka n'est pas disponible : le test TP3 correspondant est ignoré proprement.

### 16.8 Les scripts des TP

| Dossier | Script | Particularité |
|---|---|---|
| `PROJET TP 1` | `DEMARRER.bat` | deux instances de `hello-service` sur 8080 et 8081 |
| `PROJET TP 3` | `DEMARRER.bat` | Kafka requis pour le run complet ; `--check` échoue proprement sans broker |
| `PROJET TP 4` | `DEMARRER.bat` | Eureka 8761 + client 8080 ; l'enregistrement prend ~30 s |
| `PROJET TP 5` | `DEMARRER.bat` | client résilient ; mode `--slow` pour observer le fallback |
| `PROJET TP FINAL` | `DEMARRER.bat` | 9 services, `--run`, `--stop`, `--check`, `--test`, `--docker` |

Tous les scripts utilisent le même principe : détection de JDK, vérification des outils,
arrêt propre, pas de `pause` en mode non interactif.

---

## 17. Limites assumées et pistes d'amélioration

| Limite | Impact | Piste |
|---|---|---|
| Transfert incertain | jeton gelé, fourchette indisponible | récupération à trois phases, journal persistant |
| Master non répliqué | panne = arrêt du calcul | leader election, réplication d'état |
| Moniteur en mémoire | perte d'historique au redémarrage | Kafka + base, rejeu |
| Pas de persistance des jetons | redémarrage = jetons prêtés perdus | journalisation et récupération |
| Un seul ZooKeeper/Kafka | pas de tolérance à la panne | ensembles 3 nœuds, réplication |
| Pas de TLS/auth | non production | OAuth2/mTLS, secrets, NetworkPolicy |
| Endpoints de démo ouverts | risque en production | profils, activation conditionnelle |
| Benchmark local | mesures non absolues | JMH, séparer calcul/transport |
| Pas de charge réelle | pas de dimensionnement | Gatling, HPA |

Le projet est un **laboratoire pédagogique** : il montre les mécanismes, les compromis et
les limites, pas une plateforme prête pour la production.

---

## 18. Glossaire

| Terme | Définition |
|---|---|
| **Exclusion mutuelle** | une ressource n'est utilisée que par un acteur à la fois |
| **Interblocage** | attente circulaire où personne ne progresse |
| **Famine** | un acteur n'obtient jamais la ressource |
| **Jeton** | droit d'accès unique à une fourchette |
| **Verrou** | mécanisme qui protège une section critique |
| **Horloge de Lamport** | compteur logique qui ordonne les événements selon la causalité |
| **Ordre total** | ordre déterministe entre tous les événements, ici `(Lamport, id)` |
| **Préemption** | retrait d'un droit à un détenteur qui ne l'utilise pas encore |
| **Idempotence** | réappliquer une opération ne change pas le résultat |
| **Bail (lease)** | droit temporaire avec expiration |
| **Reaper** | tâche qui libère les baux expirés |
| **Session ZooKeeper** | connexion identifiée ; sa mort supprime les nœuds éphémères |
| **Partition** | sous-ensemble de nœuds confié à un Worker |
| **BFS** | parcours en largeur, utilisé pour l'accessibilité |
| **Speedup** | accélération par rapport au calcul séquentiel |
| **Circuit breaker** | coupe les appels vers un service en échec |
| **Backoff** | délai croissant entre deux tentatives |
| **Dégradé** | résultat correct obtenu sans parallélisme complet |
| **SPOF** | point unique de défaillance |
| **KRaft** | mode Kafka sans ZooKeeper |
| **Testcontainers** | tests avec de vrais conteneurs Docker |
| **SSE** | Server-Sent Events, flux texte serveur → client |

---

## 19. Structure du dépôt et documentation

```text
.
├─ DEMARRER.bat                 installation/vérification + menu Windows
├─ pom.xml                     reactor Maven
├─ dining-common/              contrats partagés
├─ philosopher-service/        philosophes et cinq stratégies
├─ monitor-service/            observabilité et tableau de bord
├─ supervisor-service/         superviseur de fourchettes
├─ coordination-service/       verrous local / ZooKeeper
├─ graph-service/              Master-Worker (degré, accessibilité)
├─ docker-compose.yml          plateforme complète
├─ Dockerfile                  image générique (ARG MODULE, PORT)
├─ k8s/                        namespace, ConfigMap, infrastructure, services
├─ scripts/                    build, run-local, demo, tests Docker, validation DevOps
├─ docs/                       architecture, protocole, tests, DevOps, API
├─ rapport/                    rapport technique LaTeX + PDF
└─ .github/workflows/ci.yml    CI/CD
```

Documentation détaillée :

- [Architecture et choix de conception](docs/architecture.md)
- [Protocole distribué à jetons](docs/protocole-jetons.md)
- [Stratégie de tests et résultats](docs/tests.md)
- [DevOps, Kafka, Kubernetes, CI/CD](docs/devops.md)
- [Référence API détaillée](docs/api.md)
- [Rapport technique (Markdown)](docs/rapport-technique.md)
- [Rapport technique (PDF)](rapport/rapport-technique.pdf)

---

## 20. Filiation avec les TP 1 à 5

Le projet final réutilise les briques vues progressivement :

| TP | Sujet | Ce qui est réutilisé dans le final |
|---|---|---|
| TP 1 | deux instances d'un microservice Spring Boot | modèle de service, ports, scripts de démarrage |
| TP 3 | messagerie Kafka | événements asynchrones optionnels |
| TP 4 | Eureka (registre et découverte) | non repris : URLs explicites pour rester simple |
| TP 5 | client résilient (retry, fallback) | timeouts, retries, disjoncteur, repli local |
| TP FINAL | dîner des philosophes distribué | synthèse : concurrence, protocoles, graphe, DevOps |

Cette progression est utile à l'oral : elle montre que le projet final n'est pas un
exercice isolé, mais l'assemblage de compétences vues en TP.

---

**Fin du guide.** Pour une démonstration, commencer par `DEMARRER.bat --check`, puis
`--run`, et suivre la section 14. Pour approfondir un point, les documents de `docs/`
entrent dans le détail.
