# Rapport technique

## Le dîner des philosophes en microservices

**Du comportement naïf à l'exclusion mutuelle distribuée, puis au calcul
Master-Worker**

> Version PDF (11 pages) : [`rapport/rapport-technique.pdf`](../rapport/rapport-technique.pdf).
> Source LaTeX : [`rapport/rapport-technique.tex`](../rapport/rapport-technique.tex).

Projet pédagogique – Master Informatique

| | |
|---|---|
| Stack | Java 21, Spring Boot 4.1.1, Maven multi-module |
| Modules | 6 (`dining-common` + 5 services) |
| Tests | 144 tests locaux, 1 test HTTP multi-instances et 1 test Docker optionnels |
| Déploiement | Docker Compose, Kubernetes, GitHub Actions |
| Dépôt | code source, scripts, manifests et documentation |

---

## Résumé

Ce projet implémente le problème du dîner des philosophes sous la forme d'un système de
microservices Spring Boot. Il couvre trois familles de solutions :

1. **supervision centralisée** : un superviseur attribue les fourchettes, d'abord dans
   une version non protégée, puis dans une version verrouillée ;
2. **exclusion mutuelle distribuée** : un protocole pair à pair à jetons, fondé sur une
   horloge de Lamport, un ordre total et une règle de préemption ;
3. **coordination externe** : des verrous distribués Apache Curator/ZooKeeper, avec un
   backend local équivalent pour les tests et les démonstrations sans infrastructure.

Le projet étend ensuite ces services avec une architecture **Master-Worker** pour
calculer le degré des nœuds d'un grand graphe et résoudre le problème d'accessibilité par
un BFS distribué, avec tolérance aux pannes et repli local.

L'ensemble est testé (144 tests par défaut), conteneurisé, orchestré et intégré dans une chaîne CI/CD.

---

## Table des matières

1. [Introduction et objectifs](#1-introduction-et-objectifs)
2. [Analyse du sujet](#2-analyse-du-sujet)
3. [Architecture générale](#3-architecture-générale)
4. [Philosophes, moniteur et horloge logique](#4-philosophes-moniteur-et-horloge-logique)
5. [Supervision centralisée](#5-supervision-centralisée)
6. [Protocole distribué à jetons](#6-protocole-distribué-à-jetons)
7. [Comparaison avec ZooKeeper](#7-comparaison-avec-zookeeper)
8. [Tests et validation](#8-tests-et-validation)
9. [Architecture Master-Worker](#9-architecture-master-worker)
10. [DevOps et exploitation](#10-devops-et-exploitation)
11. [Difficultés et solutions](#11-difficultés-et-solutions)
12. [Résultats](#12-résultats)
13. [Limites et améliorations](#13-limites-et-améliorations)
14. [Conclusion](#14-conclusion)
15. [Annexes](#15-annexes)

---

## 1. Introduction et objectifs

### 1.1 Contexte

Le dîner des philosophes est un problème classique de synchronisation. `N` philosophes
alternent réflexion et repas. Pour manger, chacun a besoin de deux fourchettes ; il y a
`N` fourchettes et chaque philosophe en partage une avec chacun de ses voisins. Une
solution naïve peut produire :

- une **violation d'exclusion mutuelle** : deux philosophes utilisent la même fourchette ;
- un **interblocage** : chacun détient une fourchette et attend la seconde ;
- une **famine** : un philosophe est indéfiniment contourné.

Le projet transpose ce problème dans un système réel : plusieurs processus, des appels
HTTP, des pannes, des délais et des observations asynchrones.

### 1.2 Objectifs

| Objectif | Critère de réussite |
|---|---|
| Modéliser la boucle de vie | états `THINKING`, `HUNGRY`, `EATING` observables |
| Montrer la faille naïve | violations reproductibles et mesurées |
| Corriger par section critique | aucune violation en mode verrouillé |
| Concevoir un protocole distribué | exclusion mutuelle, pas d'interblocage, équité |
| Comparer à ZooKeeper | deux implémentations du même contrat |
| Tester | unitaires, intégration, concurrence, résilience |
| Calculer sur un graphe | degré exact, accessibilité, tolérance aux pannes |
| Déployer | Docker, Kafka, Kubernetes, CI/CD |

### 1.3 Contraintes

- Spring Boot pour chaque microservice ;
- communication HTTP entre philosophes pour le protocole à jetons ;
- aucun superviseur central dans le mode `TOKEN` ;
- fonctionnement sans infrastructure pour les tests et la démonstration locale ;
- documentation et code en français.

---

## 2. Analyse du sujet

Le tableau ci-dessous relie chaque section du sujet à une implémentation concrète.

| Section | Exigence | Implémentation | Preuve |
|---|---|---|---|
| 1 | Boucle penser/faim/manger | `PhilosopherAgent` | `PhilosopherAgentTest` |
| 2 | Philosophes gâtés, moniteur, horloge logique | `NaiveStrategy`, `MonitorService`, `LamportClock` | tests moniteur + horloge |
| 2 | Superviseur naïf, failles | `ForkRegistry.acquireUnsafe`, `RaceDemoService` | `ForkRegistryTest`, `SupervisorControllerTest` |
| 3.1 | Sans verrou | chemin `unsafe` avec fenêtre de course | `unsafeModeAllowsDoubleAllocation` |
| 3.2 | Avec verrou | `ReentrantLock` équitable | `lockedModeIsAtomic` |
| 3.3 | Protocole à jetons | `TokenProtocol` | `TokenProtocolTest`, `TokenNetworkConcurrencyTest` |
| 3.4 | ZooKeeper | `coordination-service`, Curator | `ZookeeperLockManagerTest`, test Docker |
| 4 | Tests unitaires/intégration/concurrence/panne | 144 tests, plus un test HTTP multi-instances à part | `docs/tests.md` |
| 4.5 | Analyse des résultats, limites | ce rapport + `docs/tests.md` | section 8 |
| 5.1 | Architecture Master-Worker | `graph-service` | `MasterServiceTest` |
| 5.2 | Partitionnement | `GraphPartitioner` (RANGE, ROUND_ROBIN, HASH) | `GraphPartitionerTest` |
| 5.3 | Degré par Worker | `WorkerService.computeDegree` | `WorkerServiceTest` |
| 5.4 | Fusion sans double comptage | listes d'adjacence locales | `mergedDegreeIsExact` |
| 5.5 | Communication inter-services | transport HTTP + in-process | `HttpWorkerTransportTest` |
| 5.6 | Panne d'un Worker | retry, redistribution, repli local | tests de résilience |
| 5.7 | Performance | benchmark 1..N Workers | section 9.6 |
| 5.8 | Accessibilité | BFS distribué | `MasterServiceTest` |
| 6 | Docker, Kafka, K8s, CI/CD, supervision | `Dockerfile`, Compose, `k8s/`, workflow | section 10 |
| 7 | Livrables | code, rapport, tests | ce dépôt |

### 2.1 Superviseur naïf de la section 2

Le mode `SUPERVISED_NAIVE` reproduit explicitement le scénario demandé : chaque
philosophe acquiert sa première fourchette par un appel HTTP, puis demande la seconde
dans un autre appel. En cas de refus, il conserve la première fourchette ; P1 peut donc
tenir F1 pendant que P2 tient F2, chacun attendant l'autre. Cette variante est opt-in,
afin de garder le mode `SUPERVISED` atomique pour les démonstrations sans interblocage.
`NaiveSupervisedStrategyTest` vérifie la séquence des requêtes, et
`ForkRegistryTest.naiveSingleForkAcquisitionCanDeadlock` établit le cycle d'attente.

Le mode `SUPERVISED` demande toujours les deux fourchettes en un seul appel : il s'agit
de la variante corrigée, tout-ou-rien, des sections 3.1/3.2.

Le superviseur ne décide jamais si un philosophe « peut manger » et ne suit pas l'état
des repas : il ne gère que la propriété des fourchettes. C'est conforme à la consigne.

---

## 3. Architecture générale

### 3.1 Modules

```text
dining-common          contrats, domaine, horloge, DTO
philosopher-service    boucle de vie + 5 stratégies
monitor-service        événements, reconstruction, conflits, SSE
supervisor-service     registre de fourchettes, course, verrou
coordination-service   verrous distribués (local / ZooKeeper)
graph-service          Master-Worker (degré, accessibilité, benchmark)
```

`dining-common` est une bibliothèque : elle ne démarre pas de contexte Spring et ne
dépend d'aucun service. Les cinq services sont déployables indépendamment.

### 3.2 Styles architecturaux

| Style | Où | Justification |
|---|---|---|
| Microservices | les cinq services | processus, déploiement et pannes indépendants |
| API REST | toutes les interactions | simplicité, observabilité, Testcontainers |
| Événements asynchrones | HTTP + Kafka optionnel | découplage de l'observation |
| Stratégie | `EatingStrategy` | cinq modes interchangeables |
| Maître-ouvrier | `graph-service` | parallélisation et tolérance aux pannes |
| Backend interchangeable | coordination | local pour les tests, ZooKeeper en déploiement |

### 3.3 Topologie

```text
                        ┌──────────────┐
                        │   monitor    │◀── HTTP / Kafka
                        └──────▲───────┘
                               │
     ┌──────────┬──────────────┼──────────────┬──────────┐
     │          │              │              │          │
    P1         P2             P3             P4         P5
     │          │              │              │          │
     └──────────┴──────────────┴──────────────┴──────────┘
              protocole à jetons (HTTP pair à pair)

     supervisor      coordination ── ZooKeeper
     graph-master ── graph-worker-1/2/3
```

Les URL sont fournies par configuration. Il n'y a pas de découverte de services : ce
choix réduit les dépendances et rend le système lisible. En contrepartie, un changement
de topologie impose de mettre à jour la configuration (ou le ConfigMap Kubernetes).

### 3.4 Configuration

Chaque service utilise un `@ConfigurationProperties` avec des valeurs par défaut
utilisables sans infrastructure :

- `APP_PHILOSOPHER_MODE` : `NAIVE` par défaut ;
- `COORDINATION_BACKEND` : `local` par défaut ;
- `GRAPH_TRANSPORT` : `in-process` par défaut ;
- `KAFKA_ENABLED` / `MONITOR_KAFKA_ENABLED` : `false` par défaut.

Les valeurs sont validées dans le constructeur du record (bornes, URL par défaut), ce qui
évite les états incohérents au démarrage.

---

## 4. Philosophes, moniteur et horloge logique

### 4.1 Boucle de vie

`PhilosopherAgent` exécute une boucle dans un thread virtuel :

```text
THINKING → HUNGRY → (acquisition) → EATING → DONE → THINKING
                         │
                         └── refus → pause → THINKING
```

Chaque transition produit un `PhilosopherEvent`. Les durées de réflexion et de repas sont
aléatoires dans des bornes configurables. Un arrêt interrompt proprement le thread et
libère les fourchettes.

### 4.2 Horloge de Lamport

`LamportClock` applique :

- `tick()` avant émission : incrément ;
- `update(remote)` à la réception : `max(local, remote) + 1`.

Elle fournit un ordre causal, mais pas un ordre total : deux événements indépendants
peuvent avoir le même horodatage. Le protocole à jetons ajoute donc l'identifiant du
philosophe comme critère de départage.

### 4.3 Moniteur

Le moniteur reçoit les événements par HTTP (`POST /api/events`) et, si activé, par Kafka.
Il :

- déduplique par `eventId` (double transport possible) ;
- borne les historiques (2000 par philosophe, 20000 au total) ;
- reconstruit l'état courant à partir de l'historique ;
- détecte les acquisitions conflictuelles sur le flux global ;
- expose un tableau de bord et un flux SSE.

La reconstruction est volontairement **best effort** : l'ordre d'arrivée entre
philosophes n'est pas garanti, et un événement perdu n'est pas rejoué. Le moniteur est un
observateur, pas une source de vérité.

### 4.4 Première faille : les philosophes gâtés

En mode `NAIVE`, aucune ressource n'est partagée : tous les philosophes mangent
simultanément. C'est le comportement attendu par la section 2, mais il viole l'exclusion
mutuelle dès que les fourchettes sont considérées comme uniques. Le moniteur peut
montrer plusieurs `EATING` simultanés ; le superviseur n'est pas sollicité.

---

## 5. Supervision centralisée

### 5.1 Version naïve

`ForkRegistry.acquireUnsafe` :

1. lit l'état des fourchettes ;
2. attend éventuellement `unsafe-delay-micros` ;
3. écrit l'état.

Entre 1 et 3, plusieurs threads peuvent lire « libre ». La double attribution est
détectée à l'écriture et enregistrée comme `ForkViolation`.

Le scénario `POST /api/supervisor/demo/race` lance `philosophes × rounds` demandes
concurrentes. En mode non verrouillé, des violations apparaissent ; en mode verrouillé,
le compteur reste à zéro.

### 5.2 Version verrouillée

`acquireLocked` exécute la même logique sous un `ReentrantLock(true)` :

- vérification et réservation atomiques ;
- équité entre threads ;
- acquisition tout ou rien : si une fourchette manque, aucune n'est réservée ;
- libération contrôlée : un philosophe ne peut pas libérer la fourchette d'un autre.

### 5.3 Failles recensées

| Faille | Cause | Conséquence | Parade |
|---|---|---|---|
| Double attribution | check-then-act non atomique | deux philosophes mangent avec la même fourchette | verrou |
| Attente circulaire | acquisition fourchette par fourchette | interblocage | acquisition tout ou rien, ou stratégie à jetons |
| Famine | pas d'ordre d'attente | un philosophe peut être toujours refusé | verrou équitable / ordre logique |
| Panne du superviseur | point central | plus aucune attribution | protocole distribué ou réplication |
| Libération abusive | pas de contrôle de propriétaire | un philosophe libère la fourchette d'un autre | vérification du détenteur |

Les tests couvrent les deux premières lignes ; les autres sont documentées.

---

## 6. Protocole distribué à jetons

### 6.1 Principe

Chaque philosophe `Pi` possède la fourchette `Fi` et son jeton. Pour manger, il diffuse
une demande horodatée à tous ses pairs. Les pairs mémorisent la demande et transfèrent
leur jeton s'il n'est pas utilisé, ou si la demande est plus ancienne que la leur.

Le protocole ne dépend d'aucun service central. Il est décrit en détail dans
[`protocole-jetons.md`](protocole-jetons.md).

### 6.2 Ordre total et équité

```text
(lamportClock, requesterId)
```

Cet ordre est total et déterministe. Les demandes sont servies en FIFO logique. Une
retransmission conserve le même `requestId` et le même horodatage : la priorité ne se
dégrade pas avec le temps.

### 6.3 Préemption et absence d'interblocage

Un philosophe qui détient un jeton mais n'a pas commencé à manger le cède à une demande
plus ancienne. Le graphe d'attente est alors strictement ordonné par priorité croissante :
un cycle est impossible.

Cette règle est la clé de l'absence d'interblocage. Elle est implémentée dans `dispatch`
et testée par `preemptsTokenForOlderRequest` / `keepsTokenAgainstNewerRequest`.

### 6.4 Sûreté : le bug découvert par les tests

Lors du test de concurrence à 5 philosophes, une violation est apparue :

```text
fourchette 2 détenue par P2 et par P1
```

**Cause** : `acquire` vérifiait les deux jetons, puis marquait `eating = true` après le
retour de `awaitTokens`. Entre les deux, un thread HTTP pouvait exécuter `dispatch` et
préempter le jeton possédé, car `eating` était encore faux. Les deux philosophes
croyaient alors détenir la fourchette.

**Solution** : déplacer l'engagement `eating = true` **dans** `awaitTokens`, sous
`mealMonitor`, et faire prendre à `dispatch` sa décision sous le même moniteur. La
vérification finale et l'engagement sont désormais atomiques.

Ce bug illustre l'intérêt des tests de concurrence : une relecture seule ne l'aurait pas
forcément révélé. Il est documenté dans le rapport et couvert par un test de
non-régression.

### 6.5 Discipline de verrous

- un verrou par fourchette (`forkLock`) pour l'unicité du jeton ;
- `mealMonitor` pour la décision manger/céder ;
- ordre constant `forkLock → mealMonitor` ;
- **aucun appel réseau sous verrou** ;
- envoi effectué après la libération, pour ne pas bloquer les autres opérations.

### 6.6 Pannes

- retransmission de la demande avec le même identifiant ;
- timeout et restitution des jetons déjà obtenus ;
- transfert idempotent ;
- en cas de transfert incertain, le jeton est **gelé** plutôt que dupliqué.

Ce dernier point est un compromis sûreté/disponibilité : une fourchette peut devenir
indisponible si l'accusé de réception est perdu. Le choix est assumé et documenté.

### 6.7 Scénario

Avec `P1` voulant `[F1,F2]` et `P2` voulant `[F2,F3]` :

```text
P1 possède F1, demande F2
P2 possède F2, mange avec F3
P3 demande F3 : P2 diffère
P2 termine, rend F3, cède F2 à P1
P1 mange avec F1 et F2
P3 obtient F3
```

La préemption ne s'applique qu'avant le début du repas.

---

## 7. Comparaison avec ZooKeeper

### 7.1 Implémentation

Le `coordination-service` expose un contrat unique :

```java
LockResponse acquire(String lockName, LockRequest request);
boolean renew(String lockName, LockRenewalRequest request);
boolean release(String lockName, LockReleaseRequest request);
```

Deux backends :

- `local` : sémaphore équitable, baux, reaper. Aucun prérequis.
- `zookeeper` : `InterProcessSemaphoreMutex` Curator, baux applicatifs.

Le choix du verrou **non réentrant** est important : dans un serveur HTTP, l'acquisition
et la libération peuvent être traitées par des threads différents. `InterProcessMutex`
(mémento du thread propriétaire) échouerait à la libération.

### 7.2 Baux

Chaque acquisition crée un `leaseId` et une expiration. Un reaper libère les baux
expirés. Cela couvre le cas d'un philosophe qui disparaît sans libérer.

Si la session ZooKeeper expire, Curator libère les nœuds éphémères. Le reaper applicatif
est un complément, pas un substitut à la surveillance de session.

### 7.3 Comparaison

| Critère | Superviseur | Jetons | ZooKeeper |
|---|---|---|---|
| Décision | centralisée | distribuée | centralisée (service de coordination) |
| Point de défaillance unique | oui | non | oui |
| Messages par repas | 2 | N-1 + transferts | 4 de prise/libération + renouvellements périodiques |
| Équité | verrou équitable | ordre Lamport | ordre des nœuds |
| Complexité applicative | faible | élevée | moyenne |
| Infrastructure | aucune | aucune | ZooKeeper |
| Tolérance aux pannes | faible | partielle | session + baux |

### 7.4 Ce que la comparaison montre

- Le superviseur et ZooKeeper sont **simples à utiliser** mais introduisent un point
  central.
- Le protocole à jetons est **autonome** mais demande de raisonner sur les messages, les
  doublons et les pannes.
- ZooKeeper apporte des garanties fortes (ordre, sessions) au prix d'une infrastructure
  et d'un couplage opérationnel.
- Aucune solution n'est universellement meilleure : le choix dépend du besoin de
  disponibilité, du nombre de participants et du coût d'exploitation.

---

## 8. Tests et validation

### 8.1 Stratégie

| Niveau | Outils | Objectif |
|---|---|---|
| Unitaire | JUnit 6 (API Jupiter, compatible JUnit 5), AssertJ, Mockito | logique isolée, cas limites |
| Intégration | Spring Boot Test, MockMvc | contexte, API, SSE |
| Concurrence | threads virtuels, barrières | exclusion mutuelle, progression |
| Résilience | serveur HTTP réel, pannes injectées | timeout, retry, disjoncteur, repli |
| Docker | Testcontainers | ZooKeeper réel |
| ZooKeeper local | `curator-test` (`TestingServer`) | vrai backend Curator sans Docker |

### 8.2 Résultats

```text
dining-common ............. 10 tests
philosopher-service ....... 34 tests
monitor-service ........... 16 tests
supervisor-service ........ 19 tests
coordination-service ...... 16 tests
graph-service ............. 49 tests
-------------------------------------
Total .................... 144 tests
```

Tous les tests par défaut passent. Le test Docker ajoute 1 test (145 au total) et vérifie
l'acquisition/libération réelle avec ZooKeeper. Le même contrat est déjà couvert
sans Docker par `ZookeeperLockManagerTest`, qui démarre un serveur ZooKeeper en
mémoire avec `curator-test`.

`PhilosopherHttpIntegrationTest` est un test supplémentaire, exclu de la suite par défaut :
il démarre trois instances Spring Boot sur des ports libres et vérifie la diffusion des
demandes, le transfert des jetons et les événements reçus par un moniteur HTTP local.
Il se lance avec le tag `integration-http` (commande dans `docs/tests.md`).

### 8.3 Propriétés vérifiées

- exclusion mutuelle sur les fourchettes (test de concurrence à 5 philosophes) ;
- progression (le test se termine, pas d'interblocage) ;
- équité (chaque philosophe obtient ses 5 repas) ;
- idempotence des demandes, transferts et événements ;
- exactitude du degré distribué (comparaison au calcul séquentiel) ;
- validité du chemin d'accessibilité ;
- redistribution et repli local en cas de panne ;
- ouverture du disjoncteur et respect du timeout ;
- API REST et validation des erreurs.

### 8.4 Limites de la validation

Les tests ne constituent pas une **preuve formelle**. En particulier :

- le réseau en mémoire est fiable et synchrone ;
- les pannes sont injectées, pas aléatoires ;
- la famine n'est vérifiée que sur une exécution bornée ;
- le transfert incertain n'est pas simulé par un test dédié ;
- le Master n'est pas testé en cas de panne de lui-même.

Une vérification formelle (TLA+, PlusCal) ou du model checking serait nécessaire pour
établir les invariants pour tout ordonnancement. Le rapport distingue donc clairement
« testé » de « prouvé ».

---

## 9. Architecture Master-Worker

### 9.1 Rôle des services

`graph-service` peut être :

- `MASTER` : partitionne, distribue, fusionne ;
- `WORKER` : calcule les tâches reçues ;
- `BOTH` : les deux dans la même JVM (démonstration locale et tests).

### 9.2 Partitionnement

Trois stratégies :

| Stratégie | Avantage | Limite |
|---|---|---|
| `RANGE` | simple, localité | dépend de l'ordre des nœuds |
| `ROUND_ROBIN` | équilibrage à ±1 | ignore la topologie |
| `HASH` | stable, indépendant de l'ordre | coût de hachage |

Chaque Worker reçoit uniquement les nœuds de sa partition et leur liste de successeurs.
Les arcs sortants vers d'autres partitions restent dans la liste du nœud source.

### 9.3 Degré sans double comptage

Le degré sortant d'un nœud se lit dans sa propre liste d'adjacence. Comme chaque nœud
n'appartient qu'à une seule partition, chaque arc n'est compté qu'une fois, même s'il
relie deux partitions. Le Master fusionne les résultats partiels par nœud.

Le test `mergedDegreeIsExact` compare le résultat distribué au calcul séquentiel pour
les trois stratégies.

### 9.4 Accessibilité

Le Master exécute un BFS par frontières :

```text
frontier = {s}
while frontier non vide:
    répartir frontier entre les Workers propriétaires
    chaque Worker renvoie les successeurs de ses nœuds
    fusionner, dédupliquer, mémoriser les parents
    frontier = nouveaux nœuds
```

Le résultat contient `reachable`, `visited`, `iterations`, `path` et `degraded`. Le chemin
est reconstruit à partir de la table des parents.

### 9.5 Pannes

| Panne | Réaction |
|---|---|
| Worker lent | timeout |
| Worker en erreur | retry puis redistribution |
| Tous les Workers en erreur | calcul local, `degraded = true` |
| Réponse tardive | la tâche est relancée ; l'idempotence évite les doublons |
| Résultat dupliqué | cache par `taskId` |

Les identifiants de tâche sont uniques par calcul (`degree-<uuid>-<partition>`). Cela
évite qu'un Worker renvoie le résultat mis en cache d'une exécution précédente.

### 9.6 Performances

Mesures obtenues avec le transport **in-process**, 3 répétitions, graphe généré avec
`averageDegree = 4`, `seed = 42`, 3 Workers configurés :

| Nœuds | Arcs | Séquentiel | 1 Worker | 2 Workers | 3 Workers | Correct |
|---:|---:|---:|---:|---:|---:|---|
| 500 | 2 000 | 2 ms | 15,0 ms (×0,13) | 8,0 ms (×0,25) | 5,7 ms (×0,35) | oui |
| 5 000 | 20 000 | 7 ms | 33,7 ms (×0,21) | 29,3 ms (×0,24) | 22,7 ms (×0,31) | oui |
| 20 000 | 80 000 | 30 ms | 99,0 ms (×0,30) | 98,7 ms (×0,30) | 105,3 ms (×0,28) | oui |

**Interprétation** : le calcul distribué est plus **lent** que le calcul séquentiel sur
ces tailles. Ce n'est pas un bug :

- le graphe est petit et le calcul de degré est trivial (une lecture de liste) ;
- le transport in-process copie et sérialise les partitions ;
- le Master ajoute la coordination, les futures et la fusion ;
- le benchmark inclut la génération et la mesure de référence.

Le parallélisme devient intéressant lorsque le calcul par nœud est coûteux ou que le
graphe est très grand. Le benchmark permet de tracer la tendance et de discuter la
limite : **le coût de communication domine le calcul**.

Un BFS sur 2 000 nœuds avec 3 partitions donne :

```text
reachable = true
visited = 834
iterations = 5
path = 6 nœuds
degraded = false
durée = 10 ms
```

### 9.7 Ce que le Master-Worker apporte

- découpage et distribution des données ;
- calcul parallèle et fusion ;
- tolérance aux pannes avec résultat toujours correct ;
- mesure des compromis performance/robustesse.

---

## 10. DevOps et exploitation

### 10.1 Docker

- `Dockerfile` multi-stage générique, paramétré par `MODULE` et `PORT`, avec `ARG`
  re-déclarés dans chaque étape ;
- image finale JRE uniquement ;
- `-XX:MaxRAMPercentage=75`, `ExitOnOutOfMemoryError` ;
- `.dockerignore` pour exclure les artefacts ;
- `scripts/verify_devops.py` valide statiquement Dockerfile, Compose et Kubernetes
  (images, ports, variables, sélecteurs, sondes) sans Docker.

### 10.2 Compose

La plateforme complète démarre :

- ZooKeeper ;
- Kafka KRaft ;
- moniteur, superviseur, coordination ;
- 5 philosophes en mode `TOKEN` ;
- Master et 3 Workers de graphe.

Les philosophes publient à la fois en HTTP et sur Kafka ; le moniteur déduplique.

### 10.3 Kubernetes

- namespace, ConfigMap, Deployments, StatefulSet, Services ;
- sondes `readiness`/`liveness` sur Actuator ;
- ressources requests/limits ;
- Workers avec identité stable (`graph-worker-0..2`) ;
- Master configuré avec les URL stables.

Les limites (ZooKeeper/Kafka mono-nœud, Master non répliqué, absence de TLS) sont
documentées : c'est un déploiement pédagogique, pas une plateforme de production.

### 10.4 CI/CD

GitHub Actions :

1. `build` : JDK 21, `mvn verify`, publication des rapports Surefire ;
2. `docker` : construction des 5 images en matrice ;
3. `integration-docker` : tests Testcontainers sur déclenchement manuel.

### 10.5 Supervision et gestion des pannes

- Actuator : health, metrics, Prometheus ;
- tableau de bord SSE ;
- journaux stdout compatibles Docker/K8s ;
- timeouts courts, retries, disjoncteurs ;
- repli local côté graphe ;
- baux et reaper côté coordination.

---

## 11. Difficultés et solutions

### 11.1 Spring Boot 4 et JUnit 6

**Difficulté** : les API de test ont changé (`@AutoConfigureMockMvc` n'est plus au même
endroit), Spring Boot 4 utilise Jackson 3 (`tools.jackson.databind`) et JUnit 6.

**Solution** : construire `MockMvc` manuellement à partir du `WebApplicationContext`,
utiliser les nouveaux packages Jackson, et aligner les versions via le parent Spring
Boot. Les tests ont été migrés et passent.

### 11.2 `MockRestServiceServer` et `RestClient` personnalisé

**Difficulté** : `ZookeeperStrategyTest` échouait avec
`Cannot add expectations after actual requests are made`. Les expectations de libération
étaient déclarées après l'appel à `acquire`.

**Solution** : déclarer toutes les expectations **avant** l'exécution, puis appeler
`acquire`, `release` et `verify`. Le test vérifie aussi que le premier bail est libéré
si le second est refusé.

### 11.3 Race dans le protocole à jetons

**Difficulté** : le test de concurrence a révélé une double utilisation de fourchette.

**Solution** : engagement atomique du repas sous `mealMonitor`, décision de céder un
jeton sous le même moniteur, ordre de verrous constant. Le test a été conservé comme
non-régression et exécuté plusieurs fois pour vérifier l'absence de flakiness.

### 11.4 Cache et idempotence du Worker

**Difficulté** : le transport in-process est un singleton Spring ; un cache par
`taskId` fixe renvoyait le résultat d'un graphe précédent pour une nouvelle exécution.

**Solution** : identifiants de tâche uniques par calcul
(`degree-<uuid>-<partition>`), ce qui permet de garder le cache pour les retries sans
collision entre calculs.

### 11.5 ZooKeeper non réentrant

**Difficulté** : `InterProcessMutex` mémorise le thread propriétaire ; la libération
HTTP arrive sur un autre thread.

**Solution** : `InterProcessSemaphoreMutex`, verrou non réentrant, libéralisable depuis
un autre thread.

### 11.6 Kafka optionnel et double ingestion

**Difficulté** : Kafka ne doit pas être un prérequis, mais le sujet demande de la
communication asynchrone.

**Solution** : activation conditionnelle (`KAFKA_ENABLED`, `MONITOR_KAFKA_ENABLED`),
transport HTTP nominal, déduplication par `eventId` côté moniteur.

### 11.7 Docker absent

**Difficulté** : Docker n'était pas disponible sur la machine de développement.

**Solution** : tests Testcontainers annotés `@Tag("docker")` et exclus par défaut ;
script `test-docker.ps1` et job CI manuel pour les exécuter dans un environnement
adapté. Le reste de la suite reste exécutable sans Docker.

### 11.8 Chemins Windows et scripts

**Difficulté** : les chemins avec espaces et les différences PowerShell/Maven compliquent
les commandes.

**Solution** : scripts PowerShell avec `Push-Location`/`Pop-Location`, chemins résolus
par `Split-Path`, arguments Maven entre guillemets lorsque nécessaire.

---

## 12. Résultats

### 12.1 Tests

- **144 tests** locaux, tous verts ;
- test HTTP dédié à trois microservices philosophes, diffusion/transfert de jetons et moniteur ;
- **1 test Docker** supplémentaire pour ZooKeeper ;
- test de concurrence à 5 philosophes / 5 repas : aucune violation, aucune famine ;
- test de course du superviseur : violations en mode non verrouillé, zéro en mode
  verrouillé ;
- tests de résilience : retry, disjoncteur, timeout, redistribution, repli local.

### 12.2 Protocole

- exclusion mutuelle vérifiée ;
- préemption et ordre total validés ;
- pas d'interblocage observé sur les scénarios testés ;
- équité observée sur 5 repas par philosophe ;
- limite : transfert incertain non simulé.

### 12.3 Graphe

- degré exact pour les trois stratégies ;
- chemins d'accessibilité valides ;
- résultat correct en cas de panne de Worker (`degraded = true`) ;
- benchmark : pas de gain sur petits graphes, coût de communication dominant.

### 12.4 Déploiement

- images Docker construites pour les 5 services ;
- Compose complet (ZooKeeper, Kafka, philosophes, graphe) ;
- manifests Kubernetes appliqués par kustomize ;
- CI build + images + tests Docker manuels.

---

## 13. Limites et améliorations

| Limite | Impact | Piste |
|---|---|---|
| Transfert incertain | jeton gelé | récupération à trois phases, journal |
| Master non répliqué | panne totale | leader election, Raft |
| Moniteur en mémoire | perte d'historique | Kafka + base, replay |
| Pas de preuve formelle | garanties non exhaustives | TLA+/PlusCal, model checking |
| Réseau de test fiable | pertes non simulées | proxy fautif, chaos testing |
| Pas d'auth/TLS | sécurité | OAuth2, mTLS, NetworkPolicy |
| ZooKeeper/Kafka mono-nœud | pas de haute disponibilité | clusters répliqués |
| Benchmark local | pas de gain mesuré | JMH, cluster réel, grands graphes |
| Deux étapes du superviseur non utilisées par défaut | écart au protocole naïf | mode deux étapes configurable |

---

## 14. Conclusion

Le projet couvre l'ensemble du sujet :

- il montre **concrètement** la faille d'un superviseur naïf et la corrige par une
  section critique verrouillée ;
- il conçoit un **protocole distribué à jetons** complet, avec horloge logique, ordre
  total, préemption, retransmission et gestion des pannes ;
- il compare cette solution à **ZooKeeper** via un contrat commun et deux backends ;
- il valide les propriétés par **144 tests**, dont un test de concurrence qui a révélé
  puis permis de corriger un bug réel ;
- il étend l'architecture en **Master-Worker** pour le degré et l'accessibilité, avec
  tolérance aux pannes et benchmark ;
- il fournit une chaîne **DevOps** complète (Docker, Kafka, Kubernetes, CI/CD).

La principale leçon est que la correction d'un système distribué ne repose pas seulement
sur un verrou ou un protocole : elle dépend de la discipline de concurrence, de la
gestion des messages perdus, de l'observation et de tests capables de reproduire les
courses. Les limites restantes (transfert incertain, absence de preuve formelle, Master
non répliqué) sont explicitées et ouvrent des pistes de travail.

---

## 15. Annexes

### 15.1 Commandes

```powershell
mvn -B clean verify
.\scripts\run-local.ps1
docker compose up --build
kubectl apply -k k8s/
mvn -B test -Dexcluded.groups=integration-http
```

### 15.2 Ports

| Service | Port |
|---|---:|
| monitor | 8081 |
| supervisor | 8082 |
| coordination | 8083 |
| graph | 8084 |
| philosopher | 8090 (8091-8095 en local) |

### 15.3 Documents liés

- [README](../README.md)
- [Architecture](architecture.md)
- [Protocole à jetons](protocole-jetons.md)
- [Tests](tests.md)
- [DevOps](devops.md)
- [API](api.md)

### 15.4 Glossaire

| Terme | Définition |
|---|---|
| **Jeton** | droit exclusif d'utiliser une fourchette |
| **Horloge de Lamport** | compteur logique qui ordonne causalement les événements |
| **Section critique** | code qui ne doit pas s'exécuter simultanément |
| **Préemption** | retrait d'un jeton à un philosophe qui n'a pas commencé à manger |
| **Bail (lease)** | droit temporaire, expirant automatiquement |
| **BFS** | parcours en largeur |
| **Partition** | sous-ensemble de nœuds confié à un Worker |
| **Disjoncteur** | mécanisme qui arrête les appels vers un service en échec |
| **Dégradé** | résultat correct mais calculé localement faute de Workers |

### 15.5 Références

- Spring Boot – documentation officielle : <https://docs.spring.io/spring-boot/>
- Apache ZooKeeper : <https://zookeeper.apache.org/>
- Recettes ZooKeeper : <https://zookeeper.apache.org/doc/current/recipes.html>
- Apache Curator : <https://curator.apache.org/docs/recipes/>
- Testcontainers avec Spring Boot :
  <https://docs.spring.io/spring-boot/reference/testing/testcontainers.html>
- Resilience4j : <https://github.com/resilience4j/resilience4j>
- Notes sur l'exclusion mutuelle distribuée :
  <https://people.cs.rutgers.edu/~pxk/classes/417/notes/mutex.html>
