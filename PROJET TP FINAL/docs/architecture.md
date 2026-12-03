# Architecture

## 1. Vue d'ensemble

Le projet est un **système distribué de démonstration** construit autour du dîner des
philosophes. Il ne se limite pas à une simulation locale : chaque acteur est un
microservice autonome, communique par HTTP, et peut être déployé avec Docker Compose ou
Kubernetes.

L'objectif pédagogique est double :

1. montrer **pourquoi** une ressource partagée sans protection produit des violations ;
2. comparer plusieurs familles de solutions (centralisée, pair à pair, coordonnée par
   ZooKeeper), puis appliquer les mêmes principes à un calcul distribué Master-Worker.

Le système est organisé en six modules Maven :

```text
dining-common
   ↑        ↑         ↑          ↑           ↑
philosopher monitor supervisor coordination graph
   service   service   service     service     service
```

`dining-common` ne dépend d'aucun autre module. Il contient les contrats partagés :
événements, horloge de Lamport, messages du protocole à jetons, DTO du graphe et DTO des
verrous. Les cinq services sont indépendants et ne se connaissent que par ces contrats et
par des URL configurées.

### Contraintes de conception

| Contrainte | Conséquence |
|---|---|
| Fonctionner sans infrastructure (démo locale, tests) | ZooKeeper, Kafka et Docker sont **optionnels** ; des backends en mémoire existent. |
| Chaque service doit rester démontrable seul | Un philosophe peut tourner sans moniteur ; le moniteur peut tourner sans Kafka. |
| Les tests doivent être déterministes | Les attentes sont bornées, les pannes injectées sont contrôlées, les tests Docker sont séparés. |
| Le code doit rester lisible | Pas de framework de messaging obligatoire, pas de découverte de services, pas d'abstraction inutile. |
| Les services doivent être observables | Actuator, health checks, métriques Prometheus, journalisation structurée, tableau de bord SSE. |

---

## 2. Rôles des modules

### `dining-common`

Bibliothèque partagée, sans Spring Boot exécutable.

| Élément | Rôle |
|---|---|
| `PhilosopherEvent`, `EventType` | Format d'observation commun à tous les services |
| `LamportClock` | Horloge logique pour l'ordre causal des demandes |
| `TokenRequest`, `TokenTransfer` | Messages du protocole distribué |
| `ForkToken`, `ForkRequestQueue` | État local d'un jeton et file de demandes ordonnée |
| `GraphPayload`, `Edge`, `Partition` | Représentation du graphe échangé entre Master et Workers |
| `LockRequest`, `LockResponse`, `LockState` | Contrat du service de coordination |
| `Ids`, `Topics` | Génération d'identifiants et noms de topics Kafka |

### `philosopher-service`

Port **8090** en conteneur (8091 à 8095 dans le script local).

- exécute la boucle de vie `THINKING → HUNGRY → EATING → THINKING` dans un thread
  virtuel ;
- choisit une stratégie d'accès aux fourchettes via le pattern `EatingStrategy` ;
- publie chaque transition vers le moniteur (HTTP, éventuellement Kafka) ;
- expose une API de pilotage : démarrage, arrêt, changement de mode à chaud, état.

Les cinq stratégies suivantes sont disponibles :

| Mode | Classe | Principe | Dépendance |
|---|---|---|---|
| `NAIVE` | `NaiveStrategy` | aucune synchronisation, les repas se chevauchent volontairement | aucune |
| `SUPERVISED_NAIVE` | `NaiveSupervisedStrategy` | acquiert chaque fourchette à part et conserve la première en cas de refus de la seconde ; interblocage possible (§2) | `supervisor-service` |
| `SUPERVISED` | `SupervisedStrategy` | demande des deux fourchettes au superviseur | `supervisor-service` |
| `TOKEN` | `TokenStrategy` | protocole pair à pair à jetons, horodaté Lamport | autres philosophes |
| `ZOOKEEPER` | `ZookeeperStrategy` | verrou distribué `fork-N` avec bail | `coordination-service` |

### `monitor-service`

Port **8081**.

- reçoit les événements par HTTP (`POST /api/events`) et, si activé, par Kafka ;
- déduplique par `eventId` (un événement peut arriver par les deux canaux) ;
- conserve un historique borné par philosophe et un flux global ;
- reconstruit l'état courant, les repas, les attentes et détecte les conflits de
  fourchettes ;
- pousse les événements en temps réel via **SSE** et sert un tableau de bord statique.

### `supervisor-service`

Port **8082**.

- registre central des `N` fourchettes ;
- deux chemins volontairement conservés :
  - `acquireUnsafe` : lecture puis écriture sans verrou, avec une fenêtre de course
    configurable, pour reproduire la faille ;
  - `acquireLocked` : même séquence protégée par un `ReentrantLock` équitable ;
- comptabilise les doubles attributions et expose un scénario de course reproductible.

### `coordination-service`

Port **8083**.

- contrat unique `DistributedLockManager` ;
- backend `local` : sémaphores équitables en mémoire + baux + reaper ;
- backend `zookeeper` : `InterProcessSemaphoreMutex` Curator, verrou non réentrant ;
- l'acquisition et la libération peuvent arriver sur des threads HTTP différents, d'où
  le choix d'un sémaphore / verrou non réentrant plutôt qu'un `ReentrantLock`.

### `graph-service`

Port **8084**.

- peut être `MASTER`, `WORKER` ou `BOTH` ;
- le Master partitionne un graphe, envoie des tâches aux Workers et fusionne les
  résultats ;
- les Workers ne connaissent que les partitions reçues ;
- transport `http` (déploiement) ou `in-process` (démonstration et tests) ;
- tolérance aux pannes : timeout, retry, disjoncteur, redistribution, repli local.

---

## 3. Topologie de déploiement

### Local, sans Docker

```text
monitor       :8081
supervisor    :8082
coordination  :8083  (backend local)
graph         :8084  (transport in-process)
philosophes   :8091..8095  (mode TOKEN, pairs configurés par HTTP)
```

Le script `scripts/run-local.ps1` lance un processus Java par service. Il n'y a ni
ZooKeeper ni Kafka : le mode `ZOOKEEPER` utilise le backend local et les événements
passent uniquement par HTTP.

### Docker Compose

```text
                    ┌──────────────┐
                    │  monitor     │◀── HTTP + Kafka
                    └──────▲───────┘
                           │
   ┌───────────┬───────────┼───────────┬───────────┐
   │           │           │           │           │
 P1          P2          P3          P4          P5      (mode TOKEN)
   │           │           │           │           │
   └─────┬─────┴─────┬─────┴─────┬─────┴─────┬─────┘
         │           │           │           │
   supervisor   coordination   kafka      zookeeper
                    │
              graph-master ── graph-worker-1/2/3
```

Chaque philosophe possède sa propre URL de pairs, injectée par variable
d'environnement. Le réseau Docker `dining` fournit la résolution DNS par nom de service.

### Kubernetes

- `graph-worker` est un **StatefulSet** de 3 réplicas avec un Service headless ;
- le Master est un Deployment d'un réplica, configuré avec les URL stables
  `graph-worker-0.graph-workers`, etc. ;
- les cinq philosophes sont des Deployments séparés (identité fixe `P1`..`P5`) ;
- un ConfigMap fournit les URL internes et active Kafka ;
- les sondes `readiness`/`liveness` utilisent `/actuator/health` ;
- les ressources sont bornées (requests/limits).

Les manifests sont volontairement simples : ils illustrent le déploiement, pas une
plateforme de production (voir les limites dans `docs/devops.md`).

---

## 4. Cycle de vie d'un philosophe

```text
        ┌───────────┐
        │ THINKING  │
        └─────┬─────┘
              │ fin de réflexion
              ▼
        ┌───────────┐   échec / refus
        │  HUNGRY   │──────────────┐
        └─────┬─────┘              │
              │ acquisition OK     │
              ▼                    │
        ┌───────────┐              │
        │  EATING   │              │
        └─────┬─────┘              │
              │ libération          │
              ▼                    │
        ┌───────────┐              │
        │  DONE     │──────────────┘
        └───────────┘
```

Chaque transition émet un `PhilosopherEvent` avec :

- un `eventId` unique (idempotence côté moniteur) ;
- un horodatage Lamport (ordre causal) ;
- un horodatage physique (diagnostic uniquement) ;
- la liste des fourchettes concernées ;
- un texte explicatif.

Le philosophe ne bloque jamais indéfiniment : chaque stratégie a un délai maximal, et
les appels HTTP ont des timeouts courts. Un échec d'acquisition produit
`FORK_DENIED`, puis une pause avant le cycle suivant.

### Pourquoi une boucle dans un thread virtuel ?

Le philosophe passe l'essentiel de son temps à attendre (réflexion, repas, réponse d'un
pair). Un thread virtuel offre un modèle de programmation séquentiel simple, sans pool
de threads dimensionné à la main. Les appels concurrents du protocole à jetons restent
exécutés par les threads HTTP de Spring ; les structures partagées sont donc
explicitement synchronisées.

---

## 5. Supervision centralisée

### Version naïve

`ForkRegistry.acquireUnsafe` effectue :

1. la lecture de l'état des fourchettes demandées ;
2. une fenêtre d'attente optionnelle (`unsafe-delay-micros`) ;
3. l'écriture de l'état.

Entre 1 et 3, un autre thread peut lire le même état « libre » et réserver la même
fourchette. Deux philosophes se croient alors propriétaires. Le registre détecte la
double attribution au moment de l'écriture et enregistre une `ForkViolation`.

Cette version est **volontairement** conservée : elle sert de témoin expérimental et
permet de vérifier que le test de concurrence est capable de détecter une régression.

### Version verrouillée

`acquireLocked` exécute exactement la même logique sous un `ReentrantLock(true)` :

- la vérification et la réservation sont atomiques ;
- le mode équitable évite qu'un demandeur soit indéfiniment contourné ;
- une fourchette détenue par un autre philosophe n'est jamais libérée par erreur.

Le test `ForkRegistryTest` vérifie les deux comportements : violations attendues en mode
non verrouillé, aucune en mode verrouillé.

### Limite du superviseur

Le superviseur est un **point central** : s'il tombe, plus personne ne mange. C'est
précisément ce que les protocoles distribués cherchent à éviter. Le projet conserve
néanmoins cette solution, car elle est simple, efficace et constitue une référence de
comparaison.

---

## 6. Protocole distribué à jetons

Le protocole est décrit en détail dans [`protocole-jetons.md`](protocole-jetons.md).
Les choix structurants sont :

1. **Un jeton par fourchette**, détenu initialement par le philosophe propriétaire.
2. **Aucun coordinateur** : les philosophes s'envoient des demandes et des jetons.
3. **Ordre total logique** `(lamportClock, requesterId)` : les demandes sont ordonnées de
   manière déterministe.
4. **Préemption** : un philosophe qui détient un jeton mais n'a pas commencé à manger le
   cède à une demande plus ancienne. Cela casse l'attente circulaire.
5. **Engagement atomique du repas** : le passage à `eating = true` et la vérification
   finale des jetons sont protégés par le même moniteur que la décision de céder un
   jeton. Sans cela, un jeton pouvait être préempté entre la vérification et le début du
   repas, ce qui produisait une double utilisation.
6. **Transferts idempotents** : chaque demande et chaque transfert porte un identifiant
   unique ; les doublons sont ignorés.
7. **Sûreté avant disponibilité** : si un transfert reste incertain (réponse perdue), le
   jeton n'est pas restauré localement, pour ne jamais créer deux copies du droit.

### Ordre des verrous

Deux verrous sont utilisés :

- `forkLocks[forkId]` : protège l'état d'une fourchette et l'unicité du transfert ;
- `mealMonitor` : protège la décision « manger / céder » et l'engagement du repas.

L'ordre est toujours `forkLock → mealMonitor`. Les appels réseau sont effectués **hors**
des verrous. Cette discipline évite les interblocages locaux et les blocages prolongés
pendant un timeout HTTP.

---

## 7. Coordination par ZooKeeper

Le service de coordination expose un contrat indépendant du backend :

```java
LockResponse acquire(String lockName, LockRequest request);
boolean renew(String lockName, LockRenewalRequest request);
boolean release(String lockName, LockReleaseRequest request);
List<LockState> locks();
```

### Backend local

La stratégie choisit un bail d'au moins 30 secondes et l'allonge au-delà de la durée
maximale configurée d'un repas.

- un `Semaphore(1, true)` par verrou ;
- libération possible depuis un autre thread (indispensable en HTTP) ;
- bail avec `leaseId`, expiration, renouvellement authentifié et reaper planifié ;
- utilisé par défaut, donc aucun prérequis d'infrastructure.

### Backend ZooKeeper

La stratégie choisit un bail d'au moins 30 secondes et l'allonge au-delà de la durée
maximale configurée d'un repas.

- `InterProcessSemaphoreMutex` Curator, non réentrant ;
- chemin `/locks/fork-N` dans le namespace `dining-philosophers` ;
- bail applicatif renouvelé pendant le repas ; le reaper libère un verrou dont le bail a expiré ;
- si la session ZooKeeper expire, Curator libère les nœuds éphémères et le gestionnaire
  invalide ses baux locaux ; un ancien détenteur ne peut alors plus les renouveler.

Le philosophe arrête son repas si le renouvellement échoue. Une pause du processus au-delà
de l'expiration peut invalider le bail ; toute application qui protège des écritures
externes doit en plus appliquer un jeton de fencing à la ressource concernée.

### Pourquoi ne pas utiliser directement `InterProcessMutex` ?

`InterProcessMutex` est réentrant et mémorise le thread propriétaire. Dans un serveur
HTTP, l'acquisition et la libération peuvent être traitées par deux threads différents :
la libération échouerait. `InterProcessSemaphoreMutex` n'a pas cette contrainte.

### Comparaison avec le protocole à jetons

| Critère | Superviseur | Jetons | ZooKeeper |
|---|---|---|---|
| Point de défaillance unique | oui | non | oui (service de coordination) |
| Complexité du protocole | faible | élevée | moyenne (déléguée) |
| Messages par repas | 2 requêtes HTTP | diffusion à N-1 pairs + transferts | 4 requêtes de prise/libération + renouvellements périodiques |
| Équité | verrou équitable local | ordre Lamport | ordre des nœuds ZooKeeper |
| Tolérance aux pannes | aucune | partielle (messages perdus) | session ZK, baux |
| Déploiement | trivial | trivial | infrastructure requise |

Le projet ne prétend pas qu'une solution est « meilleure » : il montre le compromis
entre simplicité, couplage et disponibilité.

---

## 8. Observabilité

### Modèle d'événements

`PhilosopherEvent` est le seul format d'observation. Il est volontairement plat et
sérialisable en JSON, sans dépendance à un framework.

Types utilisés :

- cycle de vie : `THINKING`, `HUNGRY`, `EATING`, `DONE` ;
- fourchettes : `FORK_ACQUIRED`, `FORK_RELEASED`, `FORK_DENIED` ;
- jetons : `REQUEST_SENT`, `REQUEST_RECEIVED`, `TOKEN_SENT`, `TOKEN_RECEIVED` ;
- verrous : `LOCK_ACQUIRED`, `LOCK_RELEASED`, `LOCK_DENIED` ;
- erreurs : `ERROR`.

### Reconstruction de l'état

`DashboardService` rejoue l'historique de chaque philosophe :

- `HUNGRY` mémorise l'instant de début d'attente ;
- `EATING` incrémente le nombre de repas, calcule l'attente et indique les fourchettes
  utilisées ;
- `DONE` / `THINKING` remettent l'état à `THINKING` et libèrent les fourchettes suivies ;
- `FORK_ACQUIRED` / `LOCK_ACQUIRED` ajoutent les fourchettes détenues ;
- `FORK_RELEASED` / `LOCK_RELEASED` les retirent.

La détection de conflit parcourt le flux global : si une acquisition intervient alors
qu'un autre philosophe détient déjà la fourchette sans libération intermédiaire, un
`ForkConflict` est produit.

### Limites de l'observation

- l'ordre d'arrivée des événements n'est pas garanti entre philosophes ; la détection de
  conflit est donc **best effort**, pas une preuve formelle ;
- les historiques sont bornés (2000 événements par philosophe, 20000 au total) ;
- l'horloge Lamport donne un ordre causal, mais le tableau de bord utilise l'ordre
  d'arrivée pour rester simple ;
- les événements perdus (moniteur indisponible) ne sont pas rejoués.

---

## 9. Architecture Master-Worker

### Partitionnement

`GraphPartitioner` propose trois stratégies :

| Stratégie | Principe | Propriété |
|---|---|---|
| `RANGE` | intervalles contigus dans l'ordre des nœuds | simple, localité, mais dépend de l'ordre |
| `ROUND_ROBIN` | distribution cyclique | équilibrage à ±1 nœud |
| `HASH` | hachage mélangé du nom | stable et indépendant de l'ordre |

Chaque partition contient les nœuds attribués et leur liste de successeurs. Les arcs
sortants vers d'autres partitions restent visibles : le nœud cible n'est jamais
recalculé ailleurs, donc le degré sortant est compté exactement une fois.

### Degré distribué

1. Le Master découpe le graphe en `k` partitions.
2. Il affecte chaque partition à un Worker (préférence `partition.index % workers`).
3. Il envoie la partition (liste d'adjacence) puis la tâche `DegreeTask`.
4. Chaque Worker calcule le degré sortant de ses nœuds.
5. Le Master fusionne les résultats partiels.

Chaque tâche porte un identifiant unique `degree-<uuid>-<partition>`. Cela permet au
Worker de mettre en cache le résultat pour l'idempotence, sans jamais renvoyer le
résultat d'une autre exécution.

### Accessibilité (BFS distribué)

Le Master exécute un BFS par frontières :

1. la frontière courante est répartie entre les Workers propriétaires des nœuds ;
2. chaque Worker renvoie `successors` pour les nœuds qu'il connaît ;
3. le Master déduplique les nœuds visités et mémorise un parent ;
4. la nouvelle frontière est construite, et ainsi de suite.

En cas d'échec d'un Worker, le Master développe localement les nœuds concernés et passe
`degraded = true`. Le résultat reste correct ; seule la parallélisation est perdue.

### Tolérance aux pannes

| Mécanisme | Portée |
|---|---|
| Timeout | un appel Master → Worker ne bloque pas indéfiniment |
| Retry Resilience4j | `max-attempts` tentatives avec backoff |
| Circuit breaker | par Worker, ouverture après un taux d'échec |
| Redistribution | la partition est renvoyée à un autre Worker |
| Repli local | si aucun Worker ne répond, le Master calcule lui-même |
| Idempotence | cache par `taskId` côté Worker |

Le Master lui-même n'est pas répliqué : c'est une limite assumée du projet.

---

## 10. Choix transverses

### Configuration

Toute la configuration est externe (`application.yml` + variables d'environnement),
avec des valeurs par défaut utilisables sans infrastructure. Les propriétés sont
regroupées dans des `@ConfigurationProperties` validées dans leur constructeur
(valeurs négatives corrigées, URLs par défaut).

### Erreurs HTTP

Chaque service possède un `ApiExceptionHandler` qui traduit les exceptions métier en
réponses JSON :

- `400` : requête invalide (paramètre manquant, graphe vide, nœud inconnu) ;
- `404` : ressource absente ;
- `409` : conflit (libération d'un verrou non détenu) ;
- `500` : erreur interne inattendue.

### Threads et concurrence

- threads virtuels activés dans les cinq services ;
- structures concurrentes (`ConcurrentHashMap`, `CopyOnWriteArrayList`,
  `ConcurrentLinkedDeque`) pour les registres et historiques ;
- verrous explicites lorsque l'atomicité de plusieurs opérations est nécessaire
  (`ForkRegistry`, `TokenProtocol`) ;
- aucun appel réseau sous verrou dans le protocole à jetons.

### Sécurité

Le projet est un laboratoire pédagogique :

- pas d'authentification ni de TLS ;
- pas de gestion de secrets ;
- pas de limitation de débit ;
- les endpoints de démonstration (`/reset`, `/fault`, `/demo/race`) sont ouverts.

Ces points sont documentés dans `docs/devops.md` comme prérequis avant toute mise en
production.

---

## 11. Alternatives étudiées

| Alternative | Avantage | Raison du non-choix |
|---|---|---|
| Un seul service monolithique | simplicité | ne montre pas les problèmes distribués |
| Superviseur unique pour tous les modes | peu de code | ne compare pas les approches |
| Consensus Raft pour les jetons | forte garantie | complexité disproportionnée pour le sujet |
| Kafka obligatoire | découplage | impossible à exécuter sans infrastructure |
| Découverte de services (Eureka, Consul) | dynamicité | surcoût et dépendance non demandés |
| Base de données pour les événements | durabilité | le moniteur est un observateur, pas une source de vérité |

---

## 12. Limites et pistes d'amélioration

1. **Transfert incertain** : un jeton peut être gelé si l'accusé de réception est perdu.
   Une piste serait un mécanisme de récupération à trois phases avec journalisation.
2. **Master non répliqué** : un leader élu (Raft) ou un service de coordination
   externe pourrait assurer la reprise.
3. **Moniteur en mémoire** : un stockage persistant (Kafka + base) permettrait de
   rejouer l'historique après redémarrage.
4. **Absence d'authentification** : à ajouter avant tout déploiement réel.
5. **Baux ZooKeeper** : le reaper applicatif est un complément ; en production, il
   faudrait également surveiller les sessions et les renouvellements.
6. **Benchmark** : les mesures locales incluent le transport et la sérialisation ; un
   vrai banc d'essai séparerait calcul, communication et attente.
