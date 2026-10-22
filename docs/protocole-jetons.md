# Protocole distribué à jetons

Ce document décrit le protocole pair à pair utilisé par le mode `TOKEN` du
`philosopher-service`. Il répond à la section 3.3 du sujet : garantir l'exclusion
mutuelle sur les fourchettes **sans superviseur central**, tout en évitant
l'interblocage et la famine.

---

## 1. Modèle

### Hypothèses

- Il y a `N` philosophes `P1..PN` et `N` fourchettes `F1..FN`.
- Le philosophe `Pi` est le **propriétaire initial** de la fourchette `Fi`.
- Par défaut, `Pi` souhaite `Fi` et `F(i+1)` (ordre circulaire), mais la liste peut être
  configurée (`app.philosopher.forks`).
- Les philosophes se connaissent par une table `peers` : identifiant → URL de base.
- Le réseau peut perdre une réponse, retarder un message ou rendre un pair
  momentanément indisponible. Les messages peuvent être **dupliqués**.
- Aucun processus n'est omniscient : il n'y a pas d'horloge globale fiable.

### Principe du jeton

Une fourchette n'est pas une ressource physique partagée : c'est un **droit d'accès**
matérialisé par un jeton unique. À tout instant, un jeton est :

- soit chez son propriétaire (`tokenPresent = true`) ;
- soit chez un unique emprunteur ;
- soit en transit (le cédant l'a marqué envoyé, le destinataire ne l'a pas encore reçu).

Il n'existe donc jamais deux copies du droit. Un philosophe ne peut manger que
lorsqu'il détient les jetons de ses deux fourchettes.

### Pourquoi ne pas simplement verrouiller les fourchettes localement ?

Un verrou local ne protège rien entre deux processus. Le protocole doit garantir
l'unicité **à l'échelle du système**, avec des messages asynchrones et des pannes.

---

## 2. Messages

### `TokenRequest`

```json
{
  "requestId": "req-7f3c...",
  "requesterId": "P2",
  "lamportClock": 14,
  "forkIds": [2, 3],
  "requestedAt": "2026-10-20T10:15:30.123Z",
  "attempt": 1
}
```

| Champ | Rôle |
|---|---|
| `requestId` | identifiant unique, conservé lors des retransmissions (idempotence) |
| `requesterId` | demandeur, aussi utilisé pour départager deux horodatages égaux |
| `lamportClock` | horodatage logique **conservé** lors des retransmissions (équité) |
| `forkIds` | fourchettes demandées (deux en pratique) |
| `requestedAt` | horodatage physique, uniquement pour le diagnostic |
| `attempt` | numéro de tentative, incrémenté à chaque retransmission |

### `TokenTransfer`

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

`transferId` rend le transfert idempotent : un doublon est acquitté sans être réappliqué.

### Ordre total

```java
Comparator.comparingLong(TokenRequest::lamportClock)
          .thenComparing(TokenRequest::requesterId)
```

Cet ordre est **total** et **déterministe** : deux demandes distinctes ne peuvent pas
être considérées comme simultanées. C'est la base de l'équité et de l'absence de cycle
d'attente.

---

## 3. État local d'un philosophe

| Structure | Contenu |
|---|---|
| `ownedToken` | état du jeton possédé (`ForkToken` : présent, détenteur, destinataire en attente) |
| `borrowedTokens` | ensemble des jetons empruntés actuellement détenus |
| `queues` | pour chaque fourchette pertinente, une `ForkRequestQueue` ordonnée |
| `forkLocks` | un verrou par fourchette, pour l'atomicité des transitions |
| `mealMonitor` | moniteur de la décision « manger / céder » |
| `myRequest` | demande courante (ou `null`) |
| `wantedForks` | fourchettes visées par le repas en cours d'acquisition |
| `eating` | vrai du début à la fin du repas |
| `seenRequestIds` / `seenTransferIds` | caches bornés d'idempotence |

### `ForkToken`

```text
send(receiver)   : tokenPresent = false, pendingReceiver = receiver
receive(from)    : tokenPresent = true,  pendingReceiver = null
```

Un jeton possédé mais envoyé n'est **pas** disponible localement. Un jeton reçu
redevient disponible pour son détenteur.

### `ForkRequestQueue`

File de priorité ordonnée par l'ordre total. Elle déduplique par `requestId`, ce qui
permet de réinsérer une demande retransmise sans créer de doublon.

---

## 4. Déroulement d'un repas

### 4.1 Acquisition

```text
acquire(forks):
    wantedForks ← forks
    request ← nouveau TokenRequest(id unique, Lamport.tick(), forks, attempt=1)

    pour attempt = 1 .. maxAttempts:
        myRequest ← request
        diffuser request.withAttempt(attempt) à tous les pairs

        si attendreJetons(forks, timeout):
            retourner vrai          # eating est déjà passé à vrai sous mealMonitor

        myRequest ← null
        rendre les jetons empruntés déjà obtenus
        émettre ERROR

    wantedForks ← ∅
    retourner faux
```

`attendreJetons` attend sur `mealMonitor` jusqu'à ce que :

- le jeton possédé soit présent (`ownedToken.isTokenPresent()`) ;
- tous les jetons empruntés soient dans `borrowedTokens`.

Le passage à `eating = true` est effectué **dans la même section critique** que la
vérification finale. C'est un point essentiel (voir §7).

### 4.2 Réception d'une demande

```text
receiveRequest(request):
    si request.requesterId == moi : ignorer
    Lamport.update(request.lamportClock)

    si requestId déjà vu :
        ne pas réémettre d'événement, mais réinsérer dans les files
    sinon :
        émettre REQUEST_RECEIVED

    pour chaque fork de request.forkIds:
        si je possède ou j'emprunte ce fork:
            enfiler la demande (déduplication)
            dispatch(fork)
```

Un philosophe ne stocke que les demandes qui concernent un jeton qu'il possède ou
emprunte. Les autres sont ignorées : elles ne peuvent pas être satisfaites par lui.

### 4.3 Cession d'un jeton (`dispatch`)

```text
dispatch(fork):
    verrou(fork):
        si jeton absent : retour
        next ← plus ancienne demande de la file
        si next == ma propre demande : retirer et retour
        verrou(mealMonitor):
            si fork fait partie de wantedForks:
                si eating : retour
                si myRequest != null:
                    si ma demande est plus ancienne ou égale : retour
                    # sinon : préemption par une demande plus ancienne
            retirer next de la file
            créer TokenTransfer
            marquer le jeton envoyé (ou retirer des jetons empruntés)
    hors verrou:
        envoyer le transfert par HTTP
```

La décision et le marquage sont atomiques. L'envoi réseau est effectué **après** la
libération des verrous : un pair lent ne bloque pas les autres opérations locales.

### 4.4 Réception d'un jeton

```text
receiveTransfer(transfer):
    si transfer.toId != moi : refuser
    Lamport.update(transfer.lamportClock)
    si transferId déjà vu : acquitter (idempotence)

    si fork == ma fourchette possédée:
        ownedToken.receive(from)
        dispatch(fork)          # le jeton peut repartir vers une demande en attente
        réveiller les dormeurs
    sinon si fork ∈ wantedForks:
        ajouter aux jetons empruntés
        réveiller les dormeurs
    sinon:
        renvoyer immédiatement au propriétaire
```

### 4.5 Libération

```text
release():
    eating ← faux
    myRequest ← null
    rendre les jetons empruntés à leurs propriétaires
    wantedForks ← ∅
    dispatch(ma fourchette possédée)
```

Les jetons empruntés sont rendus avant de céder le jeton possédé, afin de ne pas
conserver un droit inutile pendant que d'autres attendent.

---

## 5. Évitement de l'interblocage

### Le problème

Sans règle supplémentaire, un cycle peut se former :

```text
P1 détient F1 et attend F2
P2 détient F2 et attend F3
P3 détient F3 et attend F1
```

### La règle de préemption

Un philosophe qui détient un jeton mais **n'a pas commencé à manger** le cède si une
demande **plus ancienne** concerne ce jeton. Il poursuit ensuite son attente.

```text
si myRequest != null et next < myRequest:
    céder le jeton à next
```

### Argument d'absence de cycle

Considérons le graphe d'attente orienté « Pi attend un jeton détenu par Pj ». À chaque
arête, la demande de `Pi` est plus ancienne que celle de `Pj` (sinon `Pj` aurait cédé le
jeton). L'ordre total étant strictement croissant le long des arêtes, un cycle
impliquerait une suite strictement croissante qui revient à son point de départ :
impossible.

Deux nuances :

1. un philosophe qui **mange** ne cède pas son jeton ; mais il finit par le libérer, et
   aucun cycle ne peut inclure un nœud qui progresse ;
2. si un message est perdu, la retransmission conserve le même horodatage, donc l'ordre
   reste cohérent.

### Pourquoi conserver l'horodatage lors des retransmissions ?

Si chaque tentative créait un nouvel horodatage, la priorité d'un philosophe se
dégraderait à chaque échec. Un philosophe malchanceux pourrait être repoussé
indéfiniment. En conservant `requestId` et `lamportClock`, la demande garde son rang.

---

## 6. Équité et famine

### Règle FIFO logique

Pour chaque fourchette, la file est ordonnée par `(lamportClock, requesterId)`. Le
détenteur sert toujours la plus ancienne demande en attente. Une demande ne peut pas être
contournée par une demande plus récente.

### Borne d'attente

Sous l'hypothèse que :

- les messages finissent par être délivrés ;
- chaque repas est de durée finie ;
- un philosophe ne redemande pas avant d'avoir libéré ses jetons ;

alors chaque demande finit par être la plus ancienne et obtient les jetons. En pratique,
le nombre de demandes simultanées est borné par le nombre de philosophes, et les repas
sont courts.

### Limites

- Un philosophe peut abandonner après `token-max-attempts` et réessayer plus tard : il
  perd temporairement sa priorité, mais cela évite un blocage infini.
- La famine n'est pas **formellement** bornée en cas de pannes répétées ou de réseau
  extrêmement dégradé. Le protocole privilégie la sûreté et la progressivité.

---

## 7. Sûreté en concurrence

### Invariant principal

> À tout instant, pour chaque fourchette, au plus un philosophe détient le jeton et
> l'utilise pour manger.

### Preuve informelle

1. **Unicité du jeton** : un jeton est créé une seule fois, chez son propriétaire.
   `dispatch` vérifie sa présence et le marque envoyé dans la même section critique
   protégée par `forkLock`. Deux threads ne peuvent donc pas envoyer le même jeton.
2. **Réception unique** : `seenTransferIds` rejette les doublons. Un transfert reçu ne
   peut pas ajouter deux fois le même jeton.
3. **Engagement du repas** : `attendreJetons` vérifie les jetons et passe `eating = true`
   sous `mealMonitor`. `dispatch` prend la décision de céder un jeton sous le **même**
   moniteur. Si le repas est engagé, aucun jeton nécessaire ne peut être retiré.
4. **Libération** : `release` n'est appelé qu'après la fin du repas, par le même thread.
   Les jetons empruntés sont retirés avant d'être rendus.

### Le bug corrigé : fenêtre entre vérification et engagement

Une première version faisait :

```java
if (awaitTokens(...)) {   // vérifie les deux jetons
    eating = true;        // ... puis marque le repas
    return true;
}
```

Entre le retour de `awaitTokens` et l'écriture de `eating`, un thread HTTP pouvait
exécuter `dispatch` sur le jeton possédé, voir `eating == false`, et céder le jeton à une
demande plus ancienne. Le philosophe croyait alors avoir ses deux jetons et commençait à
manger, tandis que le nouveau détenteur faisait de même : **double utilisation**.

La correction déplace l'engagement dans `awaitTokens`, sous `mealMonitor`, et fait
prendre à `dispatch` sa décision sous le même moniteur. Le test
`TokenNetworkConcurrencyTest` a détecté le problème (fourchette 2 détenue par P2 et P1)
et sert de non-régression.

### Discipline de verrous

| Section | Verrou pris | Verrou interdit |
|---|---|---|
| `dispatch` | `forkLock` puis `mealMonitor` | aucun appel réseau sous verrou |
| `attendreJetons` | `mealMonitor` | pas de `forkLock` |
| `receiveTransfer` | `forkLock` puis notification | pas de verrou réseau |
| `release` | `mealMonitor` seul, puis `forkLock` par fourchette | jamais les deux imbriqués dans cet ordre |

L'ordre global est `forkLock → mealMonitor`. Les appels HTTP sont toujours effectués
après la libération des verrous.

---

## 8. Tolérance aux pannes

### Retransmission

- Chaque demande est diffusée jusqu'à `token-max-attempts` fois.
- Le même `requestId` et le même horodatage sont réutilisés.
- Les files dédupliquent par `requestId`, donc une retransmission ne crée pas de doublon.

### Timeout

Si les jetons ne sont pas obtenus dans `token-timeout-ms`, le philosophe :

1. annule sa demande courante ;
2. rend les jetons déjà obtenus ;
3. attend un peu, puis retente.

Cela évite qu'un philosophe bloque un jeton utile pendant qu'il attend un pair mort.

### Transfert incertain

Si l'envoi HTTP échoue, le cédant ne sait pas si le destinataire a reçu le jeton. Deux
options :

- **restaurer localement** : risque de duplication (le destinataire a peut-être le
  jeton) ;
- **geler le jeton** : perte temporaire de disponibilité, mais aucune duplication.

Le projet choisit la seconde option, conformément à l'adage « sûreté avant
disponibilité ». L'événement `ERROR` est émis et la fourchette peut rester indisponible
jusqu'à une intervention ou un redémarrage. Cette limite est assumée et documentée.

### Pannes partielles

- Un pair indisponible ne bloque pas la boucle : les timeouts HTTP sont courts
  (`http-connect-timeout-ms`, `http-read-timeout-ms`).
- Un philosophe qui redémarre repart avec ses jetons initiaux ; les jetons prêtés avant
  le redémarrage sont considérés comme perdus. C'est une limite du modèle sans
  persistance.

---

## 9. Exemple de scénario

Configuration : `P1` possède `F1`, `P2` possède `F2`, `P3` possède `F3`.
`P1` veut `[F1, F2]`, `P2` veut `[F2, F3]`.

```text
t1  P1 détient F1, demande F2 (L=10)
t2  P2 détient F2, est en train de manger avec F2 et F3
t3  P3 demande F3 (L=12) ; P2 mange, il diffère
t4  P2 termine, rend F3 à P3 et cède F2 à P1 (demande plus ancienne)
t5  P1 obtient F1 et F2, mange
t6  P3 obtient F3, mais attend F1 (ou une autre fourchette selon sa configuration)
```

La préemption n'intervient qu'**avant** le début du repas. Une fois `eating = true`,
`P2` ne cède plus ses jetons : il termine son repas, puis les libère.

---

## 10. Complexité et coût

Pour `N` philosophes :

| Opération | Messages |
|---|---|
| Demande | `N-1` diffusions HTTP |
| Transfert | 1 message par jeton cédé |
| Repas complet | au moins 2 transferts + éventuelles retransmissions |

Le protocole est **O(N)** par demande, sans coordination centrale. Pour `N = 5`, le coût
est négligeable ; pour un grand `N`, un anneau ou un groupe multicast réduirait le nombre
de messages.

Le nombre de jetons par philosophe reste faible (deux), donc l'état local est constant.

---

## 11. Différences avec ZooKeeper

| Aspect | Jetons | ZooKeeper |
|---|---|---|
| Autorité | aucun coordinateur | service central |
| Ordre | Lamport + identifiant | ordre des nœuds séquentiels |
| Panne d'un participant | les autres continuent | session expirée, verrous libérés |
| Panne du coordinateur | aucun impact direct | plus de verrou |
| Message perdu | transfert incertain, jeton gelé | retry de la requête |
| Complexité | dans le code applicatif | déléguée à Curator |

Le mode `ZOOKEEPER` est une alternative **pratique** : moins de code applicatif, mais une
dépendance d'infrastructure. Le mode `TOKEN` est une alternative **distribuée** : plus de
code, mais aucun point de défaillance unique.

---

## 12. Améliorations possibles

1. **Récupération des jetons gelés** : journalisation des transferts et reprise sur
   accusé de réception, ou protocole de récupération à trois phases.
2. **Persistance de l'état** : un philosophe redémarré pourrait restaurer ses jetons
   prêtés.
3. **Transport asynchrone** : Kafka pour les demandes et transferts, avec partitions par
   fourchette.
4. **Bail sur les jetons** : un philosophe qui mange trop longtemps pourrait perdre son
   droit, ce qui accélérerait la progression mais affaiblit la sûreté.
5. **Vérification formelle** : model checking (TLA+, PlusCal) de l'invariant et de
   l'absence de famine.

---

## 13. Correspondance avec le sujet

| Exigence | Implémentation |
|---|---|
| Deux fourchettes quelconques | `app.philosopher.forks`, `TokenRequest.forkIds` |
| Exclusion mutuelle | jeton unique + engagement atomique |
| Absence d'interblocage | préemption par ordre total |
| Absence de famine | file FIFO logique, horodatage conservé |
| Tolérance aux pannes | retries, timeouts, transfert idempotent, gel sûr |
| Observation | événements `REQUEST_*`, `TOKEN_*`, `ERROR` |
| Tests de concurrence | `TokenNetworkConcurrencyTest` (5 philosophes, 5 repas) |
