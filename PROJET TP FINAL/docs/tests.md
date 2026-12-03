# Stratégie de tests et résultats

Le projet compte **144 tests exécutés par défaut** (145 avec le test Docker) répartis
sur les six modules. Un test HTTP multi-instances supplémentaire est disponible sous le
tag `integration-http` et s'exécute séparément. L'objectif n'est pas d'atteindre un pourcentage de couverture
artificiel, mais de vérifier les propriétés qui comptent :

- l'**exclusion mutuelle** (une fourchette n'est jamais utilisée deux fois) ;
- la **progression** (pas d'interblocage) ;
- l'**équité** (pas de famine) ;
- la **tolérance aux pannes** (timeout, retry, disjoncteur, repli) ;
- la **cohérence des calculs** (degré, accessibilité, partitionnement) ;
- la **robustesse des API** (validation, erreurs, idempotence).

> **Versions** : Spring Boot 4 s'appuie sur **JUnit 6**, successeur de JUnit 5 avec la
> même API `org.junit.jupiter`, et sur Mockito 5. Les tests restent donc écrits avec les
> annotations et assertions demandées par le sujet (`@Test`, `assertThat`, `mock`,
> `verify`).

---

## 1. Commandes

```powershell
# Tous les tests locaux (sans Docker)
mvn -B test

# Build complet (compile + tests + jars)
mvn -B clean verify

# Un module (avec ses dépendances)
mvn -B -pl philosopher-service -am test

# Une classe
mvn -B -pl philosopher-service -am -Dtest=TokenNetworkConcurrencyTest `
  -Dsurefire.failIfNoSpecifiedTests=false test

# Inclure les tests marqués "docker" (Testcontainers), sans lancer le test multi-HTTP
mvn -B test -Dexcluded.groups=integration-http
# ou
.\scripts\test-docker.ps1

# Test HTTP de trois microservices philosophes réels (ports éphémères)
mvn -B -pl philosopher-service -am -Dtest=PhilosopherHttpIntegrationTest `
  -Dsurefire.failIfNoSpecifiedTests=false -Dgroups=integration-http `
  -Dexcluded.groups=docker test
```

Le paramètre `excluded.groups` est défini dans le `pom.xml` racine à
`docker,integration-http`. Le job CI n'exécute donc pas le test HTTP multi-contextes dans
la suite parallèle ordinaire ; il est lancé séparément avec les paramètres ci-dessus.

> **Important** : utilisez toujours `-pl <module> -am`. Sans `-am`, Maven ne construit
> pas `dining-common`, et le module échoue sur une dépendance non résolue.

---

## 2. Répartition

| Module | Tests | Classes |
|---|---:|---|
| `dining-common` | 10 | `LamportClockTest` (4), `ForkRequestQueueTest` (4), `GraphPayloadTest` (2) |
| `philosopher-service` | 34 | `TokenProtocolTest` (6), `PhilosopherControllerTest` (5), `PhilosopherAgentTest` (11), `NaiveSupervisedStrategyTest` (5), `SupervisedStrategyTest` (3), `ZookeeperStrategyTest` (3), `TokenNetworkConcurrencyTest` (1) |
| `monitor-service` | 16 | `DashboardServiceTest` (6), `MonitorControllerTest` (5), `EventStoreTest` (4), `MonitorSseIntegrationTest` (1) |
| `supervisor-service` | 19 | `ForkRegistryTest` (12), `SupervisorControllerTest` (7) |
| `coordination-service` | 16 | `LocalLockManagerTest` (7), `LockControllerTest` (5), `ZookeeperLockManagerTest` (4) |
| `graph-service` | 49 | `GraphPartitionerTest` (11), `MasterServiceTest` (11), `MasterControllerTest` (8), `WorkerServiceTest` (8), `GraphGeneratorTest` (6), `HttpWorkerTransportTest` (5) |
| **Total** | **144** | |

Le test `ZookeeperLockManagerDockerTest` ajoute **1 test** lorsqu'il est activé,
soit **145** avec Docker. `PhilosopherHttpIntegrationTest` est exclu par défaut et
ajouté à part lors de son exécution dédiée.

---

## 3. Tests unitaires

### `dining-common`

| Test | Propriété vérifiée |
|---|---|
| `tickIncrements` | l'horloge de Lamport est strictement croissante |
| `updateAppliesMaxPlusOne` | règle `max(local, remote) + 1` |
| `causalOrderIsPreserved` | si `a → b` alors `clock(a) < clock(b)` |
| `tickIsThreadSafe` | pas de perte d'incrément sous concurrence |
| `buildsAdjacency` | construction de la liste d'adjacence |
| `nodesFromEdgesAreIncluded` | les nœuds présents uniquement dans un arc sont retenus |
| `servesInLogicalOrder` | file ordonnée par `(lamport, id)` |
| `tiesBrokenByIdentifier` | départage déterministe |
| `duplicateRequestIsIgnored` | idempotence par `requestId` |
| `removeRequesterClearsPending` | retrait des demandes d'un philosophe |

### `supervisor-service`

| Test | Propriété vérifiée |
|---|---|
| `acquiresFreeFork` | allocation nominale |
| `lockedModeDeniesTakenFork` | refus si la fourchette est déjà prise |
| `acquireBothIsAllOrNothing` | les deux fourchettes sont obtenues ou aucune |
| `naiveSingleForkAcquisitionCanDeadlock` | §2 : P1 tient F1, P2 tient F2, chacun attend l'autre |
| `cannotReleaseForkOfAnother` | un philosophe ne peut pas libérer la fourchette d'autrui |
| `lockedModeIsAtomic` | aucune double attribution en mode verrouillé |
| `unsafeModeAllowsDoubleAllocation` | la course est bien reproduite en mode non verrouillé |
| `releaseMakesForkAvailableAgain` | libération correcte |
| `resetWaitsForUnsafeAcquisition`, `modeSwitchWaitsForUnsafeAcquisition` | reset et changement de mode attendent les opérations en cours |
| `invalidPhilosopherIdIsDenied`, `unsafeDelayIsBounded` | validation et limites de charge |

### `monitor-service`

| Test | Propriété vérifiée |
|---|---|
| `recordsEvents` | stockage et compteurs |
| `ignoresDuplicates` | idempotence par `eventId` |
| `historyIsBounded` | borne par philosophe |
| `allRespectsLimit` | limite de lecture |
| `reconstructsState` | état courant reconstruit |
| `delayedEventIsReplayedBySourceTimestamp` | un événement retardé ne fait pas régresser l'état |
| `detectsStarvation` | seuil de famine |
| `tracksHeldForks` | fourchettes détenues |
| `detectsMutualExclusionViolation` | conflit détecté sur le flux global |
| `countsDenials` | comptage des refus |
| `eventIsStreamed` | SSE : un événement arrive au client |

### `philosopher-service`

| Test | Propriété vérifiée |
|---|---|
| `acquiresAndReturnsTokens` | cycle nominal d'acquisition/libération |
| `preemptsTokenForOlderRequest` | préemption par une demande plus ancienne |
| `keepsTokenAgainstNewerRequest` | pas de préemption par une demande plus récente |
| `failsAfterTimeout` | échec propre après timeout |
| `deduplicatesRequests` | idempotence des demandes |
| `rejectsTransferForAnotherPhilosopher` | un transfert mal adressé est refusé |
| `runsLifecycle` | boucle de vie complète |
| `lostLeasePreventsMeal` | l'activité s'arrête après perte du bail |
| `restartWaitsForPreviousLoopToFinish` | redémarrage différé sans chevauchement de boucles |
| `switchesMode` | changement de stratégie à chaud |
| `grantedBySupervisor` / `deniedBySupervisor` | mode `SUPERVISED` |
| `supervisorFailureIsHandled` | superviseur indisponible → refus propre |
| `acquiresForksOneByOne` / `keepsFirstForkWhenSecondDenied` | `SUPERVISED_NAIVE` : deux appels et conservation de la première fourchette |
| `releasesForksOneByOne` / `supervisorFailureIsHandled` | libération séquentielle et panne tolérée en mode naïf |
| `acquiresAndReleasesLeases` | mode `ZOOKEEPER` avec baux |
| `renewsLeasesWhileOwned` | renouvellement des baux pendant un repas |
| `releasesFirstLeaseWhenSecondIsDenied` | pas de fuite de verrou |
| `exposesStatus`, `startsAndStops`, `switchesMode`, `rejectsUnknownMode`, `exposesConfiguration` | API de pilotage |

### `graph-service`

| Test | Propriété vérifiée |
|---|---|
| `coversAllNodesExactlyOnce` | partitionnement exhaustif et disjoint |
| `mergedDegreeIsExact` | pas de double comptage |
| `rangeIsBalanced`, `roundRobinIsBalanced` | équilibrage |
| `countsCrossPartitionEdges` | comptage des arcs inter-partitions |
| `emptyGraph`, `partitionsBoundedByNodeCount` | cas limites |
| `distributedDegreeMatchesSequential` | résultat identique au calcul séquentiel |
| `allStrategiesAgree` | RANGE/ROUND_ROBIN/HASH cohérents |
| `reachabilityReturnsValidPath` | chemin valide |
| `unreachableTarget` | cible non atteignable |
| `sameSourceAndTarget` | cas dégénéré |
| `survivesWorkerFailureByRedistribution` | redistribution après panne |
| `fallsBackLocallyWhenAllWorkersFail` | repli local |
| `reachabilitySurvivesWorkerFailure` | BFS dégradé mais correct |
| `reportsWorkerStatus` | état des Workers |
| `rejectsEmptyGraph`, `rejectsUnknownSource` | validation |
| `degreeEndpoint`, `reachabilityEndpoint`, `unreachableEndpoint`, `generationEndpoint`, `benchmarkEndpoint`, `workersEndpoint`, `infoEndpoint` | API Master |
| `computesDegrees`, `cachesTaskResults`, `expandsOwnedNodesOnly` | logique Worker |
| `errorFaultFailsAllOperations`, `flakyFaultRecovers`, `slowFaultDelaysResponse` | injection de pannes |
| `exposesStatus`, `resetClearsEverything` | diagnostic et remise à zéro |
| `nominalCall`, `retriesFailedCalls`, `circuitBreakerOpens`, `timeoutIsEnforced`, `pingDetectsAvailableWorker` | transport HTTP et résilience |
| `deterministic`, `seedChangesGraph`, `containsConnectingChain` | générateur de graphes |

### `coordination-service`

| Test | Propriété vérifiée |
|---|---|
| `acquiresFreeLock` | acquisition nominale |
| `deniesHeldLock` | exclusion mutuelle |
| `releaseRequiresMatchingLease` | un bail incorrect ne libère pas |
| `expiredLeaseFreesLock` | expiration du bail |
| `renewalExtendsLeaseAndChecksOwner` | renouvellement authentifié du bail local |
| `mutualExclusionUnderContention` | concurrence sur un même verrou |
| `exposesBackend` | backend `local` |
| `acquireAndRelease`, `secondAcquisitionDenied`, `releaseWithWrongLeaseConflicts`, `exposesInfo`, `lockOwnerAndLeaseIdsAreRequired` | API REST, validation et renouvellement |
| `acquiresAndReleasesWithRealZookeeper`, `renewsLeaseAndRejectsPreviousSessionAfterExpiration` | serveur ZooKeeper en mémoire : bail, renouvellement et invalidation après perte de session |
| `excludesTwoClientsOnTheSameFork` | exclusion mutuelle entre deux clients Curator distincts et reset face à une acquisition en cours |
| `releasesExpiredLease` | le reaper libère un bail expiré et rend la fourchette |

---

## 4. Tests de concurrence et de course

### `TokenNetworkConcurrencyTest`

C'est le test le plus important du protocole.

**Dispositif** : 5 philosophes, 5 jetons, réseau en mémoire synchrone, 5 repas par
philosophe, exécution dans des threads virtuels.

**Vérifications** :

1. chaque philosophe obtient bien 5 repas ;
2. aucune fourchette n'est détenue par deux philosophes au même instant
   (`ForkUsageTracker`) ;
3. le test se termine dans un délai de 90 secondes (pas d'interblocage).

**Ce qu'il a révélé** : une première version du protocole permettait à un jeton d'être
préempté entre la vérification finale et le marquage `eating = true`. Le test a produit
une violation `fourchette 2 détenue par P2 et par P1`. La correction (engagement atomique
sous `mealMonitor`) est décrite dans [`protocole-jetons.md`](protocole-jetons.md#7-sûreté-en-concurrence).

**Limite** : le réseau en mémoire est synchrone ; il ne simule ni latence ni perte de
messages. Les tests HTTP et le mode Compose couvrent partiellement ce cas.

### `ForkRegistryTest.lockedModeIsAtomic` / `unsafeModeAllowsDoubleAllocation`

Le test lance plusieurs threads sur le même registre :

- en mode verrouillé, le nombre de violations doit rester nul ;
- en mode non verrouillé, au moins une double attribution doit apparaître (sinon la
  fenêtre de course n'est pas réellement testée).

Le délai `unsafe-delay-micros` est utilisé pour rendre la course reproductible sans
dépendre de l'ordonnancement du système.

### `RaceDemoService`

Le scénario `POST /api/supervisor/demo/race` exécute `philosophes × rounds` demandes
concurrentes. Il est utilisé par les tests de contrôleur et par la démonstration.

---

## 5. Tests de résilience

| Mécanisme | Test | Ce qui est vérifié |
|---|---|---|
| Retry | `HttpWorkerTransportTest.retriesFailedCalls` | 3 appels, succès au 3e |
| Circuit breaker | `circuitBreakerOpens` | ouverture après échecs, aucun appel réseau ensuite |
| Timeout | `timeoutIsEnforced` | un Worker lent déclenche `WorkerUnavailableException` |
| Redistribution | `MasterServiceTest.survivesWorkerFailureByRedistribution` | la partition est confiée à un autre Worker |
| Repli local | `fallsBackLocallyWhenAllWorkersFail` | résultat correct, `degraded = true` |
| Panne Worker | `errorFaultFailsAllOperations` | toutes les opérations échouent |
| Panne intermittente | `flakyFaultRecovers` | récupération après N échecs |
| Lenteur | `slowFaultDelaysResponse` | délai injecté respecté |
| Superviseur absent | `supervisorFailureIsHandled` | refus propre, pas d'exception non gérée |
| Coordination absente | `ZookeeperStrategy` (mock) | refus et libération du premier bail |
| Transfert incertain | non testé unitairement | comportement documenté, pas de duplication |

### `HttpWorkerTransportTest`

Le transport construit son propre `RestClient` avec des timeouts, donc
`MockRestServiceServer` ne peut pas l'intercepter. Le test démarre un **vrai serveur HTTP
JDK** (`com.sun.net.httpserver.HttpServer`) sur un port éphémère. Cela rend le test
représentatif du comportement réseau, sans dépendance externe.

---

## 6. Tests d'intégration Spring

| Test | Contexte |
|---|---|
| `MonitorControllerTest` | `@SpringBootTest` + `MockMvc` construit sur le contexte web |
| `MonitorSseIntegrationTest` | abonnement SSE réel et réception d'un événement |
| `PhilosopherControllerTest` | contexte Spring complet, agent démarré/arrêté |
| `PhilosopherHttpIntegrationTest` | trois contextes Spring sur ports distincts, diffusion/transfert de jetons HTTP et événements vers un moniteur HTTP stub |
| `MasterControllerTest` | contexte graph, transport in-process |
| `SupervisorControllerTest` | contexte superviseur, scénario de course |
| `LockControllerTest` | contexte coordination, backend local |
| `ZookeeperLockManagerTest` | serveur ZooKeeper en mémoire (`curator-test`), sans Docker |
| `ZookeeperLockManagerDockerTest` | Testcontainers + ZooKeeper réel (optionnel) |

> Spring Boot 4 ne fournit plus `@AutoConfigureMockMvc` dans le même package. Les tests
> utilisent `@SpringBootTest` + `WebApplicationContext` + `MockMvcBuilders.webAppContextSetup`.

---

## 7. ZooKeeper : test local et test Docker

### 7.1 Test par défaut, sans Docker

`ZookeeperLockManagerTest` démarre un serveur ZooKeeper en mémoire avec
`org.apache.curator.test.TestingServer`. Il exerce le **vrai** backend Curator
(`InterProcessSemaphoreMutex`) sans infrastructure externe :

1. acquisition, exposition de l'état et libération avec le bon bail ;
2. exclusion mutuelle entre deux clients Curator distincts ;
3. expiration d'un bail et réattribution de la fourchette.

Ce test s'exécute donc avec `mvn verify`, sur n'importe quelle machine.

### 7.2 Test conteneurisé optionnel

`ZookeeperLockManagerDockerTest` démarre un conteneur `zookeeper:3.9.2`, configure le
backend `zookeeper` via `@DynamicPropertySource`, puis vérifie :

1. acquisition par `P1` ;
2. refus pour `P2` ;
3. libération par `P1` avec le bon bail ;
4. acquisition par `P2` après libération.

Le test est annoté `@Tag("docker")` et exclu par défaut : il valide l'image de
déploiement, pas la logique applicative déjà couverte en mémoire.

---

## 8. Résultats attendus

```text
[INFO] Reactor Summary:
[INFO] Dining Philosophers Microservices ......... SUCCESS
[INFO] dining-common ............................. SUCCESS (10 tests)
[INFO] philosopher-service ....................... SUCCESS (34 tests)
[INFO] monitor-service ........................... SUCCESS (16 tests)
[INFO] supervisor-service ........................ SUCCESS (19 tests)
[INFO] coordination-service ...................... SUCCESS (16 tests)
[INFO] graph-service ............................. SUCCESS (49 tests)
[INFO] BUILD SUCCESS
```

Les tests sont conçus pour être **reproductibles** :

- pas de dépendance à l'ordre d'exécution ;
- pas de port fixe (sauf services démarrés manuellement) ;
- délais courts mais suffisants ;
- assertions sur des invariants, pas sur des timings précis.

### Avertissements connus

- Mockito peut afficher un avertissement d'auto-attache de l'agent Byte Buddy. Il est
  sans effet sur les résultats. On peut l'éviter avec
  `-XX:+EnableDynamicAgentLoading` dans `argLine`.
- Les téléchargements Maven peuvent échouer ponctuellement sur un réseau instable :
  relancer la commande suffit.

---

## 9. Ce qui n'est pas testé

| Point | Raison | Piste |
|---|---|---|
| Perte de messages HTTP | le réseau en mémoire est fiable | proxy fautif, chaos testing |
| Transfert incertain de jeton | comportement volontairement conservateur | test avec serveur qui perd la réponse |
| Panne du Master | non répliqué | scénario Kubernetes, leader election |
| Montée en charge réelle | hors périmètre pédagogique | benchmark JMH/Gatling |
| Sécurité | hors périmètre | tests d'authentification, TLS |
| Persistance après redémarrage | moniteur en mémoire | Kafka + base |

---

## 10. Interpréter un échec

1. Lire le rapport Surefire :
   `module/target/surefire-reports/com.ing2...Test.txt`.
2. Vérifier s'il s'agit d'un test `docker` exécuté sans Docker.
3. Pour un échec de concurrence, relancer la classe plusieurs fois :
    `1..5 | % { mvn -q -pl philosopher-service -am -Dtest=TokenNetworkConcurrencyTest -Dsurefire.failIfNoSpecifiedTests=false test }`.
4. Pour un échec de port, vérifier qu'aucun service local n'occupe 8081-8084 ou 8091-8095.
5. Pour un échec de contexte Spring, consulter la cause racine dans les logs (souvent
   une propriété de configuration ou un bean conditionnel).

---

## 11. Couverture fonctionnelle

| Exigence du sujet | Test(s) |
|---|---|
| Version naïve | `RaceDemoService`, `unsafeModeAllowsDoubleAllocation` |
| Section critique verrouillée | `lockedModeIsAtomic` |
| Protocole à jetons | `TokenProtocolTest`, `TokenNetworkConcurrencyTest` |
| ZooKeeper | `LocalLockManagerTest`, `ZookeeperLockManagerTest`, `ZookeeperLockManagerDockerTest` |
| Moniteur / événements | `EventStoreTest`, `DashboardServiceTest`, `MonitorSseIntegrationTest` |
| Degré distribué | `MasterServiceTest`, `GraphPartitionerTest` |
| Accessibilité | `MasterServiceTest` |
| Tolérance aux pannes | `HttpWorkerTransportTest`, tests de panne Worker |
| API REST | tests de contrôleurs des cinq services |
| Configuration | `PhilosopherControllerTest.exposesConfiguration`, `MasterControllerTest.infoEndpoint` |
