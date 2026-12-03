# Spring Boot avancé — Fiche d'examen TP1 à TP5

# Travail de groupe à trois

**Objectif :** que chacun puisse expliquer les cinq TP, pas seulement sa partie. Le partage sert à préparer, pas à se spécialiser.

| Personne | Partie à préparer | Fil conducteur | Livrable pour le groupe |
|---|---|---|---|
| **A** | **TP1 + TP4** | Où est le service et comment le joindre ? | Deux schémas + 5 questions |
| **B** | **TP2 + TP3** | Comment les services communiquent-ils ? | Schéma Kafka + tableau REST vs Kafka + 5 questions |
| **C** | **TP5 + 12 confusions + fil rouge** | Comment survivre aux pannes et aux lenteurs ? | Schéma des états du breaker + 12 paires + 5 questions |

**Ce que personne ne délègue :** le vocabulaire transversal et les 25 questions de l'auto-test. Chacun doit savoir répondre à toutes.

## Session de groupe : 2 heures

1. **3 × 12 min — teach-back.** Chacun explique sa partie au tableau, sans la fiche, en dessinant.
2. **3 × 5 min — questions pièges.** Les deux autres demandent « et si… ? ».
3. **20 min — quiz croisé.** Chacun pose ses 5 questions ; les autres répondent sans regarder.
4. **20 min — comblement des trous.** Chacun reprend les points où il a bloqué.
5. **10 min — bilan.** Lister les 5 erreurs à revoir avant l'examen.

**La règle qui change tout :** le J-2, chacun présente un TP qu'il n'a **pas** préparé. Si tu ne sais pas expliquer le TP3 alors que ce n'est pas le tien, tu n'es pas prêt.

## Planning sur trois jours

| Jour | Travail |
|---|---|
| **J-3** | Préparation individuelle (45 min) + session de groupe de 2 h. |
| **J-2** | Inversion des rôles : chacun explique une partie des autres, puis refait les schémas de mémoire. |
| **J-1** | Les 25 questions en solo, puis un oral blanc de 10 min par personne. On ne relit que les erreurs. |

## Deux erreurs à éviter

- **« Toi tu fais Kafka, moi je fais Eureka »** : cela donne trois spécialistes et zéro candidat complet.
- **Partager par nombre de pages** : TP3 est court mais lourd ; TP1 est long mais simple. Partagez par temps d'explication, pas par volume.

<!-- PAGEBREAK -->

**Comprendre, expliquer, répondre — sans réciter de code**

Périmètre : TP1 (instances et Docker), TP2 (REST), TP3 (Kafka), TP4 (Eureka), TP5 (Resilience4j). Le projet final est volontairement exclu.

> **Comment utiliser cette fiche.** Pour chaque TP, apprends d'abord le trio **problème → solution → limite**. C'est la logique que l'examinateur veut entendre. Les réponses modèles sont là pour t'aider à formuler, pas à mémoriser mot à mot. À la fin, entraîne-toi avec les questions de la partie « Auto-test ».

---



## Vue d'ensemble : le fil rouge en une page

Chaque TP répond au problème laissé par le précédent.

| TP | Question de départ | Réponse apportée | Idée-force | Ce qui reste comme problème |
|---|---|---|---|---|
| TP1 | Comment exécuter et dupliquer un service ? | Un processus Spring Boot, puis plusieurs instances, puis Docker | Un service = du code ; une instance = un processus qui écoute sur un port | Les instances ont des adresses que le client doit connaître |
| TP2 | Comment faire parler deux services ? | Appel HTTP/REST synchrone | Un service peut être serveur **et** client ; l'appelant dépend de la disponibilité de l'appelé | Couplage fort : si l'appelé tombe, l'appelant tombe |
| TP3 | Comment ne plus dépendre de la disponibilité de l'autre ? | Événements asynchrones via Kafka | Le producteur publie sans savoir qui lit ; le consommateur lit quand il peut | Les services doivent encore se trouver : les adresses sont codées en dur |
| TP4 | Comment trouver une instance sans coder son adresse ? | Annuaire de services Eureka | On appelle un service par son **nom**, l'annuaire donne les instances | Les pannes et la lenteur restent à gérer |
| TP5 | Comment survivre à un service lent ou en panne ? | Fallback, Retry, Circuit Breaker, Timeout | Une panne locale ne doit pas devenir une panne en cascade | La coordination distribuée reste difficile |

**La phrase de synthèse à savoir placer :** « On part d'un service isolé, on le fait communiquer de façon synchrone (REST), puis asynchrone (Kafka), on le rend découvrable (Eureka), et enfin tolérant aux pannes (Resilience4j). Chaque étape retire une dépendance : au temps, à l'adresse, puis à la disponibilité. »

### Les cinq messages à retenir

1. **TP1** : un port ne peut être écouté que par un seul processus sur une machine ; Docker isole les réseaux, donc deux conteneurs peuvent écouter sur le même port interne.
2. **TP2** : un appel REST est synchrone et temporellement couplé ; une panne de l'appelé remonte à l'appelant.
3. **TP3** : Kafka est un **journal** persistant, pas une file qui efface ; le groupe de consommateurs décide s'il y a partage ou diffusion.
4. **TP4** : l'annuaire résout le problème de l'adresse, pas celui de la panne ; la découverte est côté client et finit par être cohérente, pas instantanément.
5. **TP5** : le temps est une ressource ; un service lent épuise les threads et est souvent plus dangereux qu'un service mort.

---

## Le vocabulaire transversal (à savoir définir en une phrase)

| Terme | Définition opérationnelle |
|---|---|
| **Service / micro-service** | Unité logique autonome : un code, un contrat d'API, un domaine métier. Il peut avoir zéro, une ou plusieurs instances. |
| **Instance** | Exécution concrète du service : un processus (ou un conteneur) avec sa mémoire, son adresse IP et son port. |
| **Port** | Numéro qui identifie une application sur une machine. Une adresse complète = IP + port. |
| **Socket** | Point de communication identifié par (IP, port, protocole). Le serveur écoute ; le client utilise un port éphémère. |
| **Image Docker** | Modèle immuable : système de fichiers + métadonnées + commande de démarrage. |
| **Conteneur** | Instance en cours d'exécution d'une image, isolée (réseau, processus, système de fichiers) mais partageant le noyau de l'hôte. |
| **Synchrone** | L'appelant attend la réponse avant de continuer ; il est bloqué pendant l'attente. |
| **Asynchrone** | L'émetteur publie et continue ; la réponse, si elle existe, arrive plus tard ou ailleurs. |
| **Couplage** | Degré de dépendance entre composants. Couplage fort = il faut connaître l'autre et qu'il soit disponible. |
| **Idempotence** | Rejouer la même opération produit le même effet qu'une seule exécution. Indispensable pour les retries et les messages rejoués. |
| **SPOF** | *Single Point Of Failure* : composant dont la panne arrête tout le système. |
| **Panne partielle** | Dans un système distribué, une partie marche encore alors qu'une autre est en panne ; on ne peut pas savoir globalement qui est mort. |
| **Scalabilité horizontale** | Ajouter des instances (et un répartiteur) plutôt que grossir une machine. |
| **Résilience** | Capacité à continuer à rendre un service acceptable malgré des pannes, des lenteurs ou des surcharges. |
| **Dégradation** | Réponse moins riche mais utile, au lieu d'une erreur. |

---

# TP1 — Instances d'un micro-service et Docker

## 1. Le problème

On sait écrire un service Spring Boot. Mais que se passe-t-il quand on veut le lancer deux fois ? Où est stockée son adresse ? Pourquoi le deuxième démarrage échoue-t-il ? Et comment exécuter plusieurs copies sans les conflits de la machine hôte ?

## 2. Ce qu'on construit

```
Navigateur / curl
      |
      | GET /hello?name=Alice
      v
+---------------------------+
| hello-service             |
| Tomcat embarqué, port 8080|
| HelloController           |
+---------------------------+
      |
      v
"Hello Alice!"
```

Puis on duplique le service :

```
Instance 1 : processus Java, port 8080  --->  même code
Instance 2 : processus Java, port 8081  --->  même code
```

Et avec Docker :

```
Hôte                                   Conteneurs
curl localhost:8080  --------------->  conteneur 1 : 8080 interne
curl localhost:8081  --------------->  conteneur 2 : 8080 interne
```

## 3. Les notions expliquées

### 3.1 Service, instance, processus

Le **service** est l'unité logique : le code, l'API `/hello`, le comportement. L'**instance** est une exécution de ce code. Deux instances du même service exécutent exactement le même programme ; seule leur configuration (le port, éventuellement l'identifiant) change.

Analogie : le service est la classe Java, l'instance est l'objet créé à partir de la classe. Autre analogie : le Dockerfile est la recette, l'image est le gâteau, le conteneur est la part servie.

Une instance est un **processus** : elle a sa mémoire, ses threads, ses fichiers ouverts. Sur une machine, une instance écoute sur un couple (IP, port) ; deux processus ne peuvent pas écouter le même couple sans mécanisme de partage explicite.

### 3.2 Le rôle du port

Une machine peut héberger plusieurs services. Quand une requête arrive à `192.168.1.10:8080`, le système d'exploitation doit savoir à quel processus la remettre : c'est le rôle du port. Le couple **(IP, port)** identifie le point d'écoute ; on parle de *socket*.

Un port TCP ne peut être écouté que par un seul processus à la fois, sauf configuration spéciale (`SO_REUSEPORT`). C'est pourquoi la deuxième instance sur 8080 échoue : le premier processus occupe déjà le port.

### 3.3 Ce que fait Spring Boot au démarrage

Spring Boot embarque un serveur web (Tomcat par défaut). `mvn spring-boot:run` compile puis lance une JVM qui démarre ce Tomcat et l'application Spring. Le port par défaut est **8080**, réglable par `server.port` ou par l'argument `--server.port=8081`.

Le contrôleur REST est un simple objet Spring annoté `@RestController` ; `@GetMapping("/hello")` associe l'URL à la méthode, et `@RequestParam` lit le paramètre `name`. Spring sérialise le retour (ici une chaîne) dans la réponse HTTP.

### 3.4 Docker : image, conteneur, réseau

Une **image** est un artefact immuable, construit en couches (une couche par instruction du Dockerfile). Un **conteneur** est une instance de cette image, avec une couche inscriptible par-dessus. Un conteneur n'est pas une machine virtuelle : il partage le noyau du système qui l'héberge (sous Windows ou macOS, le noyau Linux de la VM Docker Desktop) et utilise les mécanismes d'isolation (namespaces pour le réseau, les processus, le système de fichiers ; cgroups pour les ressources).

Chaque conteneur possède **son propre espace réseau**. À l'intérieur, l'application peut donc écouter sur 8080 sans conflit avec un autre conteneur. Le conflit n'existe que côté hôte, sur les ports publiés.

`docker run -p 8080:8080 hello-service` signifie : « publie le port 8080 de l'hôte et redirige-le vers le port 8080 du conteneur ». Le format est **hôte:conteneur**, dans cet ordre. `-p 8081:8080` publie 8081 sur l'hôte et le redirige vers le 8080 interne du conteneur.

`EXPOSE 8080` dans le Dockerfile ne publie rien : c'est de la documentation et un indice pour l'utilisateur. Seul `-p` (ou `ports:` dans Compose) publie réellement.

## 4. Manipulations et observations

| Action | Observation | Explication |
|---|---|---|
| `mvn spring-boot:run` | Démarre sur 8080 | Tomcat embarqué, port par défaut |
| `curl "localhost:8080/hello?name=Alice"` | `Hello Alice!` | `@RequestParam` lit `name` |
| `curl "localhost:8080/hello"` | `Hello World!` | Nom absent ou vide → valeur par défaut |
| Deuxième `mvn spring-boot:run` | Échec au démarrage | Port 8080 déjà occupé |
| `--server.port=8081` | Deuxième instance sur 8081 | Même code, configuration différente |
| `docker build -t hello-service .` | Image créée | Construction en couches |
| `docker run -p 8080:8080 hello-service` | Conteneur accessible sur 8080 | Publication du port |
| `docker run -p 8081:8080 hello-service` | Deuxième conteneur accessible sur 8081 | Les réseaux internes sont isolés |

L'erreur exacte du deuxième démarrage est de la famille : `Web server failed to start. Port 8080 was already in use.` avec `java.net.BindException: Address already in use`. L'erreur est rapportée par Spring Boot, mais la cause est le système d'exploitation, qui refuse la liaison.

## 5. Réponses modèles aux questions du TP

**Que se passe-t-il quand on lance une deuxième instance sur le même port ?**
Le processus démarre, tente de réserver le port 8080, mais celui-ci est déjà détenu par la première instance. Le système renvoie une erreur de liaison (`BindException`), Tomcat ne peut pas démarrer, et Spring Boot arrête l'application.

**Pourquoi la deuxième instance ne peut-elle pas démarrer ?**
Parce qu'un port TCP ne peut être écouté que par un seul processus à la fois sur une même interface réseau. Les deux instances veulent la même ressource exclusive.

**Les deux instances exécutent-elles le même code ?**
Oui. C'est le même artefact, le même contrôleur, la même logique. Seule la configuration diffère, ici le port. C'est une propriété fondamentale : on peut dupliquer une instance sans changer le code.

**Quelle différence entre un micro-service et une instance ?**
Le micro-service est l'unité logique (code + contrat + domaine) ; l'instance est une exécution de cette unité. Un service peut avoir plusieurs instances pour encaisser la charge ou rester disponible.

**Quel est le rôle du port ?**
Il identifie le point d'écoute (socket) sur la machine, que le système rattache au processus qui écoute. Sans port, le système ne saurait pas à quelle application livrer la requête. L'adresse d'une instance est le couple IP + port.

**Que signifie `8080:8080` ?**
Le premier nombre est le port de la machine hôte, celui que le client appelle ; le second est le port interne du conteneur, celui où l'application écoute. Ici les deux coïncident.

**Que signifie `8081:8080` ?**
L'hôte écoute sur 8081 et transmet au 8080 interne du conteneur. Le client appelle 8081 ; l'application croit toujours écouter sur 8080.

**Pourquoi deux conteneurs peuvent-ils utiliser le même port interne 8080 ?**
Parce que chaque conteneur a son propre espace de noms réseau : son 8080 est isolé du 8080 de l'hôte et du 8080 de l'autre conteneur. La seule contrainte est que les ports publiés sur l'hôte soient différents.

**Quelle différence entre port hôte et port conteneur ?**
Le port hôte est l'adresse publique vue de l'extérieur ; le port conteneur est l'adresse interne de l'application. La publication fait le pont entre les deux.

## 6. Pièges d'examen

- **« Le service est sur le port 8080 »** : formulation impropre. Un service n'est pas « sur » un port ; une **instance** écoute sur un port. Le service, lui, est le code.
- **« Docker, c'est une machine virtuelle »** : non. Un conteneur n'a pas son propre noyau ni d'hyperviseur par conteneur ; il partage le noyau du système hôte (ou de la VM Linux sous Windows/macOS) et s'isole par namespaces et cgroups. Démarrage plus rapide, empreinte plus faible.
- **« EXPOSE publie le port »** : non. `EXPOSE` documente ; `-p` publie.
- **« L'ordre de `8081:8080` est conteneur:hôte »** : non, c'est **hôte:conteneur**.
- **« Deux conteneurs ne peuvent pas utiliser 8080 »** : ils le peuvent en interne ; seuls les ports hôte doivent être distincts.
- **« Le port fait partie du service »** : le port est un détail de déploiement. Le service doit pouvoir tourner sur n'importe quel port ; c'est ce qui permet le scaling et la découverte (TP4).
- **Scalabilité** : ajouter des instances ne suffit pas si elles sont stateful. Il faut un état partagé ou des sessions externes, et un répartiteur devant.

## 7. Questions types

**Pourquoi lancer plusieurs instances d'un même service ?**
Pour la **scalabilité horizontale** (répartir la charge), la **disponibilité** (si une instance tombe, les autres répondent) et les déploiements sans coupure. C'est le modèle des architectures micro-services et du cloud.

**Qu'est-ce qui rend une instance remplaçable ?**
Le fait que le code soit identique et que l'état soit externalisé (base de données, cache, stockage). Une instance sans état peut être tuée et recréée à volonté.

**Pourquoi Docker facilite-t-il cela ?**
L'image est un artefact reproductible et portable : le même conteneur se comporte pareil sur la machine du développeur, en intégration et en production. Les dépendances sont figées dans l'image.

> **Réponse en trois temps pour le TP1 :** problème = dupliquer un service et gérer les conflits d'adresse ; solution = processus séparés sur des ports différents, puis conteneurs isolés avec publication de ports ; limite = les adresses restent codées en dur, ce qui motive le TP4.

---

# TP2 — Communication REST entre micro-services

## 1. Le problème

Un service seul ne peut pas couvrir un besoin qui dépend des données d'un autre service. On veut que `client-service` récupère les informations d'un produit auprès de `produit-service`. Comment deux programmes communiquent-ils ? Qui appelle qui ? Que se passe-t-il si l'un est arrêté ?

## 2. Le schéma de communication

```
curl / navigateur
      |
      | GET localhost:8081/client/produit/1
      v
+---------------------+        GET localhost:8080/produits/1        +----------------------+
|  client-service     |  ----------------------------------------->  |  produit-service     |
|  port 8081          |                                              |  port 8080           |
|  (serveur pour curl)|  <-----------------------------------------  |  (serveur pour client)|
+---------------------+        { "id":1, "nom":"Ordinateur", ... }    +----------------------+
      |
      v
   réponse JSON
```

Deux requêtes HTTP ont lieu :

1. `curl` → `client-service` (port 8081) ;
2. `client-service` → `produit-service` (port 8080).

`client-service` est donc **serveur** dans le premier échange et **client** dans le second. Un micro-service peut jouer les deux rôles : le rôle dépend du sens de l'appel, pas du service.

## 3. Les notions REST

### 3.1 REST, HTTP et ressources

**REST** (*Representational State Transfer*) est un **style d'architecture**, pas un protocole. HTTP est le protocole de transport le plus utilisé pour l'implémenter. Les principes importants :

- **Ressource** identifiée par une URI : `/produits/1`, `/clients/2` ;
- **Représentation** de la ressource : JSON, XML, texte ;
- **Interface uniforme** : les verbes HTTP expriment l'action ;
- **Sans état** (*stateless*) : chaque requête contient tout ce qu'il faut pour être comprise ; le serveur ne mémorise pas la conversation ;
- **Client-serveur** et **cache** possible.

### 3.2 Verbes HTTP et statuts

| Verbe | Usage | Corps ? | Idempotent ? | Exemple |
|---|---|---|---|---|
| GET | Lire une ressource | Non | Oui | `GET /produits/1` |
| POST | Créer / déclencher | Oui | Non | `POST /produits` |
| PUT | Remplacer une ressource | Oui | Oui | `PUT /produits/1` |
| PATCH | Modifier partiellement | Oui | Non (pas garanti) | `PATCH /produits/1` |
| DELETE | Supprimer | Non | Oui | `DELETE /produits/1` |

**Idempotent** signifie que rejouer la requête donne le même état final. Deux `POST /produits` créent deux produits ; deux `PUT` identiques laissent le même produit. C'est crucial pour les retries du TP5.

| Statut | Sens |
|---|---|
| 200 | OK |
| 201 | Créé (souvent après POST) |
| 400 | Requête invalide |
| 404 | Ressource introuvable |
| 500 | Erreur interne du serveur |
| 503 | Service indisponible |
| 504 | Délai dépassé côté passerelle |

### 3.3 Les annotations Spring

- `@RestController` : déclare un contrôleur dont les retours sont écrits dans le corps de la réponse (équivalent `@Controller` + `@ResponseBody`).
- `@RequestMapping("/produits")` : préfixe commun des URL.
- `@GetMapping("/{id}")` : associe `GET /produits/{id}` à la méthode.
- `@PathVariable` : lit un segment de l'URL (`{id}`).
- `@RequestParam` : lit un paramètre de requête (`?name=...`).
- `@PostMapping` : traite un POST.
- `@RequestBody` : désérialise le corps JSON en objet Java.
- `ResponseEntity` : permet de contrôler le statut et les en-têtes de la réponse.

Spring utilise **Jackson** pour convertir automatiquement les objets Java en JSON et inversement. C'est pour cela qu'un `record Produit` peut être renvoyé directement.

### 3.4 L'appel sortant

`RestTemplate` est le client HTTP historique de Spring : il est **bloquant** (le thread attend la réponse). `getForObject(url, Client.class)` envoie un GET et désérialise la réponse dans la classe demandée. Il existe aussi `RestClient` (moderne, synchrone) et `WebClient` (réactif, non bloquant).

Un appel sortant peut échouer de plusieurs façons :

- `ResourceAccessException` : problème d'entrée/sortie, connexion refusée, hôte injoignable ;
- `HttpClientErrorException` : réponse 4xx ;
- `HttpServerErrorException` : réponse 5xx.

## 4. Ce qui se passe exactement lors d'un appel

1. Le client envoie `GET /client/produit/1` à `client-service`.
2. Le contrôleur de `client-service` est exécuté.
3. Il construit l'URL `http://localhost:8080/produits/1` et appelle `produit-service`.
4. `produit-service` cherche le produit en mémoire et renvoie du JSON.
5. `client-service` désérialise ce JSON en objet Java, puis le renvoie (ou le transforme) au client initial.

Conséquences :

- La **latence** de la réponse finale est au moins la somme des deux appels.
- Les deux services doivent être **disponibles en même temps** : c'est le couplage temporel.
- Si `produit-service` est arrêté, `client-service` reçoit une erreur de connexion et renvoie généralement une **500** (ou une 503 si on la traduit correctement). Le problème n'est pas l'erreur en soi, c'est qu'un service qui fonctionne devient incapable de répondre à cause d'un autre.

## 5. Réponses modèles aux questions du TP

**Quel micro-service reçoit directement la requête du client ?**
`client-service`, sur le port 8081. C'est lui le point d'entrée.

**Quel micro-service fournit réellement les informations ?**
`produit-service`, sur le port 8080. `client-service` ne fait que relayer.

**Combien de requêtes HTTP sont effectuées ?**
Deux : une de l'utilisateur vers `client-service`, une de `client-service` vers `produit-service`. Il y a trois processus dans la chaîne (le client, les deux services), mais deux sauts HTTP.

**Qui est le client HTTP et qui est le serveur HTTP ?**
`client-service` est **serveur** pour l'utilisateur et **client** pour `produit-service`. `produit-service` est serveur. Les rôles sont relatifs à chaque échange.

**Que se passe-t-il si `produit-service` est arrêté ?**
L'appel échoue avec une `ResourceAccessException` (connection refused). `client-service` renvoie une erreur 500 s'il ne gère pas le cas. C'est exactement le problème que le TP5 va traiter avec le fallback et le circuit breaker.

**Quelle annotation traite un POST ?**
`@PostMapping` (ou `@RequestMapping(method = POST)`).

**Quelle annotation récupère le JSON envoyé ?**
`@RequestBody`, qui désérialise le corps de la requête vers un objet Java.

**Différence entre GET et POST ?**
GET lit une ressource, sans corps, avec des paramètres dans l'URL, idempotent et sans effet de bord. POST crée ou déclenche une action, avec un corps, non idempotent : deux POST peuvent créer deux ressources.

## 6. Les philosophes : centralisé vs distribué

Le TP2 applique les mêmes idées au problème des cinq philosophes.

### Version centralisée

Cinq micro-services philosophes et un sixième, le **superviseur**, qui possède l'état des fourchettes. Un philosophe demande une fourchette au superviseur par REST, attend la réponse, mange, puis rend les fourchettes. Le superviseur peut afficher l'ordre de service.

- **Avantage** : un seul point de décision, donc il est facile d'implémenter une règle atomique « les deux fourchettes ou aucune » et d'éviter l'interblocage.
- **Inconvénients** : le superviseur est un **SPOF** (s'il tombe, plus personne ne mange) et un **goulot d'étranglement** (toutes les demandes passent par lui). Chaque demande coûte un aller-retour réseau.

### Version distribuée

Plus de superviseur. Chaque philosophe communique directement avec ses voisins, qui détiennent les fourchettes partagées.

- **Avantage** : pas de point unique de défaillance ; le système peut continuer malgré la panne d'un participant.
- **Inconvénients** : plus de vue globale, coordination plus complexe, risque d'interblocage et de famine plus élevé, gestion des messages perdus ou retardés.

### Interblocage et famine

**Interblocage** (*deadlock*) : chaque philosophe détient sa fourchette gauche et attend sa droite, qui est détenue par son voisin. Personne ne peut avancer : le système est bloqué. Les quatre conditions de **Coffman** sont réunies :

1. **Exclusion mutuelle** : une fourchette ne peut être utilisée que par un philosophe.
2. **Détention et attente** : on garde une fourchette en attendant l'autre.
3. **Pas de réquisition** : on ne peut pas retirer une fourchette à quelqu'un.
4. **Attente circulaire** : les philosophes forment un cycle d'attente.

Il suffit de casser **une seule** condition pour empêcher l'interblocage.

**Famine** (*starvation*) : le système continue d'avancer, mais un philosophe précis ne mange jamais parce que ses voisins gagnent toujours la course. Ce n'est pas un blocage global : c'est une injustice. Elle se traite par l'**équité** : file FIFO, priorité à l'ancienneté, horodatage.

**Livelock** (à distinguer) : les processus ne sont pas bloqués, ils agissent, mais ils se neutralisent en boucle (deux personnes qui s'effacent mutuellement dans un couloir). Un backoff aléatoire aide à en sortir.

### Solutions classiques à citer

- **Ordre global des ressources** : toujours prendre la fourchette de plus petit numéro d'abord. Cela casse l'attente circulaire.
- **Tout ou rien** : prendre les deux fourchettes atomiquement, ou aucune. Cela casse la détention et attente.
- **Philosophe asymétrique** : un philosophe prend droite puis gauche, les autres gauche puis droite. Cela casse le cycle.
- **Limiter à N−1 philosophes** à table : au moins un peut toujours manger.
- **Timeout** : si la deuxième fourchette n'arrive pas, relâcher la première et réessayer plus tard.
- **Arbitre central** ou **jetons** distribués : centraliser la décision ou donner un droit explicite par fourchette.
- **Contre la famine** : ordre FIFO, horodatage, âge de la demande, backoff équitable.

## 7. Pièges d'examen

- **« REST est un protocole »** : c'est un style architectural ; HTTP est le protocole.
- **« client-service est le client »** : il est les deux. Toujours préciser « client de qui, serveur pour qui ».
- **« Une seule requête HTTP »** : non, deux dans la chaîne, sans compter les éventuels retries.
- **« Une erreur 500 est la bonne réponse à une dépendance morte »** : techniquement c'est ce qui arrive souvent, mais sémantiquement une **503** est plus juste. Le TP5 montre mieux : un fallback.
- **« GET peut avoir un corps »** : en théorie HTTP le permet, mais l'usage et les implémentations le déconseillent fortement. Les paramètres vont dans l'URL.
- **« POST est idempotent si on renvoie le même objet »** : non, l'idempotence concerne l'effet, pas la réponse.
- **« Un verrou Java suffit en distribué »** : non, `synchronized` ne protège qu'une seule JVM. Entre services, il faut un protocole par messages ou un service de coordination (ZooKeeper, etcd).
- **« L'interblocage et la famine sont la même chose »** : non. Deadlock = personne n'avance ; famine = le système avance mais pas tout le monde.

## 8. Questions types

**Pourquoi dit-on que REST est fortement couplé ?**
Parce que l'appelant doit connaître l'adresse de l'appelé, parler son contrat, et surtout être disponible **en même temps** que lui. La panne ou la lenteur de l'appelé se propage à l'appelant.

**Comment réduire ce couplage sans changer de style ?**
Avec des timeouts, des retries, un circuit breaker et un fallback (TP5). On peut aussi mettre un cache ou une copie locale. Mais on reste synchrone : le découplage temporel réel vient de l'asynchrone (TP3).

**Pourquoi un service peut-il être client et serveur ?**
Parce que « client » et « serveur » décrivent un rôle dans un échange, pas une identité. Un service qui reçoit une requête et en émet une autre est les deux à la fois.

**Que signifie « stateless » et pourquoi est-ce utile ?**
Le serveur ne conserve pas d'état de session entre deux requêtes : chaque requête porte son contexte (jeton, identifiants). Cela facilite le passage à l'échelle et la reprise après panne, car n'importe quelle instance peut traiter n'importe quelle requête.

> **Réponse en trois temps pour le TP2 :** problème = deux services doivent échanger des données ; solution = appel REST synchrone, avec un service serveur et client ; limite = couplage temporel et panne en cascade, ce qui motive le TP3 (asynchrone) et le TP5 (résilience).

---

# TP3 — Kafka et Spring Boot

## 1. Le problème

En REST, `produit-service` doit être disponible au moment où `client-service` l'appelle. Si le service est arrêté, l'appel est perdu. On veut inverser la dépendance : le producteur publie un **événement** sans savoir qui le lit, et les consommateurs le lisent quand ils peuvent. C'est la communication **asynchrone par événements**.

## 2. L'architecture

```
+-------------------+        publie         +-------------------------+        lit        +-------------------+
| commandes-service |  ------------------>  |  Kafka (broker)         |  --------------->  | clients-service   |
| port 8080         |  publie un événement  |  topic:                 |                   | port 8081         |
| (producteur)      |                       |  commandes-creees       |                   | groupe:           |
+-------------------+                       |  partitions: 3          |                   | clients-group     |
                                            |  messages persistés     |                   +-------------------+
                                            |                         |
                                            |                         |  --------------->  +-------------------+
                                            |                         |                   | statistiques-     |
                                            |                         |                   | service :8082     |
                                            |                         |                   | groupe:           |
                                            |                         |                   | statistiques-group|
                                            +-------------------------+                   +-------------------+
```

Les services ne se connaissent pas entre eux. Ils ne connaissent que l'adresse du broker et le nom du topic. C'est le **découplage** : découplage dans le temps (le consommateur peut être arrêté), dans l'espace (le producteur ne connaît pas l'adresse du consommateur) et dans le contrat (le producteur publie un fait, pas une requête).

## 3. Les notions Kafka

### 3.1 Journal, topic, partition, offset

Kafka n'est pas une file classique qui supprime un message quand il est lu. C'est un **journal append-only** : les messages sont écrits à la fin, conservés selon une politique de rétention (durée ou taille), et les consommateurs lisent à leur propre rythme.

- **Broker** : serveur Kafka qui stocke les messages.
- **Topic** : canal nommé (ici `commandes-creees`), divisé en **partitions**.
- **Partition** : unité de stockage et de parallélisme. Les messages d'une partition sont ordonnés ; il n'y a **aucun ordre global** entre partitions.
- **Offset** : position d'un message dans une partition. Le consommateur commit une position de reprise (l'offset du prochain message à lire) dans le topic interne `__consumer_offsets`.
- **Clé de message** : détermine la partition par hachage. Même clé → même partition → ordre garanti pour cette clé.

C'est pour cela que le producteur du TP utilise `client_id` comme clé : les commandes d'un même client arrivent dans l'ordre.

### 3.2 Producteur et consommateur

- **Producteur** : écrit dans un topic avec `KafkaTemplate.send(topic, clé, valeur)`. Il peut attendre l'accusé de réception (`acks`).
- **Consommateur** : s'abonne avec `@KafkaListener(topics = "...", groupId = "...")`. Il **tire** les messages (pull), il ne se les fait pas pousser.
- **Désérialisation** : le message est du JSON ; on le convertit en objet avec `ObjectMapper`.

### 3.3 Groupes de consommateurs : le point le plus important

Un **groupe de consommateurs** est un ensemble de consommateurs qui se partagent la lecture d'un topic.

- **Même groupe** : chaque partition est attribuée à **un seul** consommateur du groupe. Les messages sont donc **répartis** (partage de charge, modèle file). Si le groupe a plus de consommateurs que de partitions, certains restent inactifs.
- **Groupes différents** : chaque groupe reçoit **tous** les messages du topic (diffusion, modèle publish/subscribe). Chaque groupe a ses propres offsets.

C'est exactement la différence entre `groupe-A` (deux consommateurs qui se partagent) et `clients-group` + `statistiques-group` (deux groupes qui reçoivent chacun tout).

Avec 3 partitions et 2 consommateurs dans le même groupe : un consommateur reçoit 2 partitions, l'autre 1. Avec 3 consommateurs : 1 partition chacun. Avec 4 consommateurs : un est oisif.

### 3.4 Persistance, arrêt et rejeu

Les messages restent dans le topic pendant la durée de rétention. Si `clients-service` est arrêté :

- les producteurs continuent d'écrire ;
- les messages sont conservés ;
- au redémarrage, le consommateur reprend à son dernier offset commité et lit les messages manqués.

Ils ne sont **pas perdus**, tant que la rétention n'est pas dépassée. C'est la grande différence avec REST, où l'appel aurait échoué immédiatement.

Nuance : le consommateur peut recevoir un message **deux fois** (au moins une fois). Si le traitement n'est pas idempotent, un doublon crée un doublon métier. D'où l'intérêt d'un identifiant d'événement et d'un traitement idempotent.

### 3.5 Les garanties de livraison

| Garantie | Signification | Risque |
|---|---|---|
| Au plus une fois (*at-most-once*) | On commit avant de traiter | Perte possible |
| Au moins une fois (*at-least-once*) | On commit après traitement | Doublon possible |
| Exactement une fois (*exactly-once*) | Transactions Kafka + idempotence | Complexe, surtout avec des effets externes |

Le producteur du TP utilise `acks=all` et `enable.idempotence=true` : cela évite les doublons **côté producteur** dus aux retries réseau, mais ne rend pas le consommateur idempotent.

### 3.6 KRaft et ZooKeeper

Historiquement, Kafka utilisait **ZooKeeper** pour stocker les métadonnées du cluster (brokers, topics, contrôleur). Le mode **KRaft** (Kafka Raft) intègre ce rôle dans Kafka lui-même : plus besoin de ZooKeeper. Le `docker-compose.yml` du TP utilise un broker unique avec les rôles `broker,controller`.

## 4. Ce qu'on a fait

- Un topic `commandes-creees` avec **3 partitions**, créé au démarrage.
- `commandes-service` (8080) expose `POST /commandes` : il reçoit une commande, construit un événement JSON et le publie dans Kafka. Il expose aussi `GET /commandes` pour voir ce qui a été publié.
- L'événement contient `commande_id`, `client_id`, `produit`, `montant` et `date` (ajoutée pour le chiffre d'affaires mensuel).
- `clients-service` (8081) consomme avec le groupe `clients-group`, affiche les informations et maintient un compteur de commandes par client.
- `statistiques-service` (8082) consomme avec le groupe `statistiques-group`, calcule le nombre de commandes par produit et le chiffre d'affaires par mois.
- Kafka tourne dans un conteneur Docker, sur `localhost:9092`.

## 5. Réponses modèles aux questions du TP

**Quel est le principe d'un événement ?**
Un événement est un **fait passé** et immuable : « la commande 10 a été créée ». Il décrit ce qui s'est produit, pas une instruction. Le producteur le publie ; les consommateurs décident quoi en faire.

**Quelle est la différence entre un événement et une commande ?**
Un événement est constaté (« CommandeCréée ») et peut avoir plusieurs lecteurs. Une commande est une instruction destinée à un destinataire précis (« Crée une commande ») et attend généralement une exécution. Kafka transporte très bien les événements ; il est moins adapté au request/response.

**Si on arrête `clients-service`, les événements sont-ils perdus ?**
Non. Kafka les conserve sur disque selon la rétention. Au redémarrage, le consommateur reprend à son offset commité et traite les messages manqués. C'est le découplage temporel.

**Deux consommateurs du même groupe : que se passe-t-il ?**
Les partitions sont réparties entre eux. Chaque message n'est lu que par un consommateur du groupe. C'est du partage de charge. Il faut au moins deux partitions pour que les deux consommateurs soient utiles.

**Deux consommateurs de groupes différents : que se passe-t-il ?**
Chaque groupe reçoit l'intégralité des messages. C'est de la diffusion. `clients-group` et `statistiques-group` traitent chacun toutes les commandes, indépendamment.

**Pourquoi le topic a-t-il trois partitions ?**
Pour permettre le parallélisme et illustrer la répartition. Trois partitions permettent jusqu'à trois consommateurs actifs dans un même groupe. C'est aussi l'unité d'ordre : l'ordre n'est garanti qu'à l'intérieur d'une partition.

**Comment garantir l'ordre des commandes d'un même client ?**
En utilisant `client_id` comme clé de message : Kafka hache la clé et envoie toujours ce client dans la même partition, où l'ordre est préservé.

**Comment ajouter le chiffre d'affaires par mois ?**
Il faut que l'événement contienne une date (ou un mois). On ajoute le champ `date` au JSON. C'est une **évolution de schéma** : si des événements ont été produits avant l'ajout, ils n'ont pas le champ ; il faut donc le rendre optionnel ou prévoir une valeur par défaut. En production, on utiliserait un schéma versionné (Avro/Protobuf + Schema Registry) pour gérer ces évolutions.

**Comment Kafka s'intègre-t-il aux philosophes ?**
Version centralisée : les philosophes publient leurs demandes dans un topic, le superviseur les consomme et répond dans un autre topic ; chaque réponse porte un identifiant de corrélation, et chaque philosophe filtre celle qui le concerne (ou utilise un topic de réponse par philosophe). Version distribuée : chaque philosophe publie ses demandes et consomme celles des autres ; un topic par type de message, avec des clés par fourchette pour l'ordre. Il faut gérer les doublons (au moins une fois), les délais et l'absence de réponse synchrone.

## 6. REST vs Kafka : le tableau à savoir refaire

| Critère | REST (TP2) | Kafka (TP3) |
|---|---|---|
| Mode | Synchrone, on attend la réponse | Asynchrone, on publie et on continue |
| Couplage | Fort : adresse + disponibilité de l'appelé | Faible : on ne connaît que le topic |
| Si l'appelé est arrêté | Erreur immédiate (ou timeout) | Messages conservés, lus plus tard |
| Destinataires | Un seul par appel | Plusieurs groupes, chacun sa copie |
| Ordre | Naturellement séquentiel par appel | Garanti seulement par partition |
| Débit / charge | Un appel = un thread bloqué | Découplage, traitement par lots possible |
| Complexité | Faible | Broker, partitions, offsets, groupes, schémas |
| Usage typique | Lire une donnée maintenant | Notifier, journaliser, alimenter des statistiques, intégrer des systèmes |
| Panne partielle | Se propage | Absorbée si le consommateur redémarre |
| Cohérence | Immédiate | À terme (*eventual consistency*) |

**À retenir :** Kafka ne remplace pas REST partout. Pour une réponse immédiate à un utilisateur, REST est plus simple. Pour un flux d'événements, des notifications ou des traitements indépendants, Kafka est meilleur.

## 7. Pièges d'examen

- **« Kafka supprime les messages après lecture »** : non, c'est un journal avec rétention ; les offsets sont propres à chaque groupe.
- **« Un topic = une file »** : un topic est divisé en partitions ; le parallélisme et l'ordre se raisonnent par partition.
- **« Un message lu par tous les consommateurs »** : seulement par tous les **groupes**. Dans un même groupe, il est réparti.
- **« Plus de consommateurs = plus de débit »** : seulement jusqu'au nombre de partitions ; au-delà, les consommateurs supplémentaires sont oisifs.
- **« Kafka garantit l'ordre global »** : non, seulement dans une partition.
- **« Le message est perdu si le consommateur est arrêté »** : non, sauf rétention dépassée ou message non commité et suppression.
- **« Kafka est exactement-une-fois par défaut »** : non. Le défaut est au moins une fois ; l'exactement-une-fois demande des transactions et des traitements idempotents.
- **« Un événement est une commande »** : un événement est un fait, une commande est une intention.
- **« Kafka sert à faire du RPC »** : c'est possible mais mal adapté (pas de réponse directe, latence, corrélation à gérer). Pour du request/response, REST est plus naturel.

## 8. Questions types

**Pourquoi Kafka améliore-t-il la disponibilité ?**
Parce que le producteur n'a pas besoin que le consommateur soit là. Le message est persisté et traité plus tard. Une panne du consommateur ne perd pas la commande ; elle retarde seulement son traitement.

**Qu'est-ce que la cohérence à terme ?**
L'état du système converge vers le bon état, mais pas instantanément. Juste après un POST, le compteur de statistiques peut ne pas encore être à jour : le message est dans le topic mais pas encore consommé. C'est acceptable pour des statistiques, pas pour un solde bancaire affiché immédiatement.

**Comment rendre un consommateur idempotent ?**
En mémorisant les identifiants d'événements déjà traités (table de déduplication) ou en concevant l'opération pour qu'un rejeu soit sans effet (par exemple `UPSERT` avec un identifiant stable, ou un compteur basé sur un identifiant unique).

**Que se passe-t-il au redémarrage d'un consommateur ?**
Le groupe se rééquilibre (*rebalance*) : les partitions sont redistribuées entre les membres vivants. Le consommateur reprend à son offset commité. Pendant le rééquilibrage, la consommation peut être brièvement suspendue.

> **Réponse en trois temps pour le TP3 :** problème = REST impose que l'appelé soit disponible ; solution = événements asynchrones dans Kafka, producteur et consommateurs découplés ; limite = il faut encore localiser les services et gérer les pannes, ce qui motive les TP4 et TP5.

---

# TP4 — Découverte de services avec Eureka

## 1. Le problème

Au TP1, on a lancé plusieurs instances sur des ports différents. Au TP2, on a écrit `http://localhost:8080` en dur. Que se passe-t-il en production quand les instances changent d'IP, sont recréées par Kubernetes, ou passent de 2 à 10 ? L'adresse en dur casse à chaque changement.

Il faut un **annuaire** : chaque service s'y enregistre, et les autres le retrouvent par son **nom logique**.

## 2. L'architecture

```
+-------------------------+           s'enregistre            +---------------------------+
| eureka-client           |  -------------------------------->  | eureka-service            |
| port 8080               |     nom: a-bootiful-client          | port 8761                 |
| @EnableDiscoveryClient  |     adresse: localhost:8080         | @EnableEurekaServer       |
|                         |                                     | tableau de bord + registre|
| GET /service-instances/ |  <-------------------------------   |                           |
|     {applicationName}   |     liste des instances             |                           |
+-------------------------+                                     +---------------------------+
```

Ici, un seul client s'enregistre et expose la liste des instances connues. Dans un système réel, plusieurs services s'enregistrent et s'appellent par leur nom.

## 3. Les notions

### 3.1 Annuaire et enregistrement

Un **registre de services** (service registry) est une base de données de services : pour chaque nom logique, il stocke la liste des instances vivantes avec leur hôte, leur port et parfois des métadonnées.

Cycle de vie :

1. Au démarrage, le service envoie son nom, son adresse et son port au registre.
2. Il renouvelle périodiquement son bail (*lease*) par un **heartbeat** (toutes les 30 s par défaut).
3. S'il ne le fait plus, le registre finit par le retirer (après environ 90 s, soit 3 heartbeats manqués).
4. À l'arrêt propre, il se désenregistre.

Le nom logique vient de `spring.application.name`. C'est la clé de l'annuaire : les clients cherchent ce nom, pas une IP.

### 3.2 Découverte côté client

Avec Eureka, c'est le **client** qui interroge le registre et choisit une instance. On parle de *client-side discovery*. Le client télécharge la liste, la met en cache (30 s par défaut), puis appelle directement l'instance choisie.

C'est différent d'une découverte **côté serveur** : le client appelle un nom stable, et un répartiteur (load balancer, proxy, Service Kubernetes) choisit l'instance à sa place.

### 3.3 Eureka : un système AP

Eureka privilégie la **disponibilité** et la **tolérance au partitionnement** plutôt que la cohérence forte (théorème CAP). En cas de partition réseau, un client peut voir une liste légèrement obsolète et appeler une instance morte. Ce n'est pas grave si l'appel est protégé par un retry ou un circuit breaker (TP5). La cohérence est **à terme** : l'information se propage en quelques dizaines de secondes.

Le **mode auto-préservation** (*self-preservation*) empêche Eureka de supprimer trop vite des instances quand il reçoit anormalement peu de heartbeats (souvent à cause d'un problème réseau, pas d'une vraie panne). Il préfère garder des entrées peut-être mortes plutôt que supprimer des instances vivantes.

### 3.4 Load balancing

Le registre **ne répartit pas** la charge : il donne une liste. La répartition est une décision séparée. Spring Cloud LoadBalancer s'intègre à la découverte : avec `@LoadBalanced` sur un `RestTemplate` ou un `RestClient`, on peut appeler `http://a-bootiful-client/...` et le client choisit une instance (souvent en round-robin).

Sans load balancer, on prend la première instance de la liste (`get(0)`), ce qui ne répartit rien et ne tolère pas sa panne.

## 4. Ce qu'on a fait

- `eureka-service` sur le port **8761**, annoté `@EnableEurekaServer` : c'est le registre et le tableau de bord.
- `eureka-client` sur le port **8080**, annoté `@EnableDiscoveryClient`, enregistré sous le nom `a-bootiful-client`.
- Le client expose `GET /service-instances/{applicationName}`, qui renvoie les instances connues pour un nom donné via `DiscoveryClient.getInstances(name)`.
- Configuration du serveur : `eureka.client.register-with-eureka: false` et `fetch-registry: false`, car un serveur autonome ne doit pas s'enregistrer auprès de lui-même ni télécharger son propre registre.
- Configuration du client : `eureka.client.service-url.defaultZone: http://localhost:8761/eureka/`.

Tests :

- Tableau de bord : `http://localhost:8761`.
- Registre brut : `http://localhost:8761/eureka/apps`.
- Liste vue par le client : `http://localhost:8080/service-instances/a-bootiful-client`.

L'enregistrement n'est pas instantané : il faut attendre environ 30 s après le démarrage. Un premier appel qui renvoie une liste vide n'est pas une erreur de code, c'est le délai de propagation.

> **Note sur le guide spring.io.** Le TP renvoie au guide « Service Registration and Discovery ». Le dépôt correspond à sa version actuelle : un serveur Eureka (`eureka-service`) et un client (`a-bootiful-client`) qui expose la liste des instances. Si la page du guide a changé depuis, c'est le code du dépôt qui fait foi pour ce TP ; les concepts restent les mêmes.

## 5. Le déroulé d'un appel

1. `eureka-client` démarre et s'enregistre sous `a-bootiful-client`.
2. Un autre service veut appeler `a-bootiful-client` : il demande au registre la liste des instances.
3. Le registre renvoie les instances connues (hôte, port).
4. Le client choisit une instance (première, ou round-robin avec un load balancer).
5. Il construit l'URL réelle à partir de l'instance et effectue l'appel HTTP.
6. Si l'instance est morte, l'appel échoue ; un retry ou un circuit breaker peut alors intervenir.

## 6. Eureka comparé aux autres solutions

| Solution | Ce qu'elle fournit | Limite |
|---|---|---|
| **Eureka** | Registre applicatif, enregistrement automatique, heartbeats, cache client | Écosystème Spring Cloud ; cohérence à terme ; serveur à maintenir |
| **DNS** | Résolution nom → IP | Pas de port ni de santé avec un simple enregistrement A (SRV peut porter un port) ; pas de liste d'instances ; cache TTL difficile à contrôler |
| **Kubernetes Service** | Nom DNS stable, IP virtuelle, répartition via kube-proxy, readiness | Lié à Kubernetes ; découverte côté plateforme, pas côté application |
| **Consul / etcd** | Annuaire + health checks + KV | Infrastructure supplémentaire ; configuration |
| **Load balancer matériel/cloud** | Répartition vers un pool | Ne résout pas la découverte applicative ; pool à maintenir |

**Eureka n'est pas un DNS** : il stocke des instances avec port et santé, et s'intègre au client. **Eureka n'est pas un load balancer** : il fournit la liste ; le load balancer choisit.

## 7. Réponses modèles aux questions du TP

**Pourquoi un annuaire de services ?**
Parce que dans un système dynamique, les instances apparaissent, disparaissent et changent d'adresse. Coder `localhost:8081` en dur ne passe pas à l'échelle et casse au premier redéploiement. L'annuaire donne une indirection : on appelle un nom, pas une adresse.

**Que contient une entrée du registre ?**
Le nom de l'application, l'hôte, le port, éventuellement l'URL de santé, des métadonnées (zone, version), et l'état de l'instance. Le client peut ainsi construire l'URL réelle.

**Comment Eureka sait-il qu'une instance est morte ?**
Il attend les heartbeats. Sans renouvellement du bail pendant environ 90 s, il retire l'instance. C'est une détection approximative : un service peut être mort entre deux heartbeats, ou vivant mais incapable de répondre.

**Pourquoi `register-with-eureka: false` sur le serveur ?**
Parce qu'un serveur autonome n'a pas besoin de s'enregistrer dans son propre registre ni de récupérer une liste qu'il possède déjà. Ces options sont surtout utiles en cluster, quand les serveurs Eureka se connaissent entre eux.

**À quoi sert `spring.application.name` ?**
C'est le nom logique sous lequel le service s'enregistre et que les autres utilisent pour le retrouver. Sans lui, le service s'enregistre sous un nom par défaut peu fiable.

**Pourquoi le premier appel peut-il échouer ?**
Parce que l'enregistrement et la propagation du registre ne sont pas instantanés (heartbeat et cache de 30 s). Il faut attendre quelques secondes, ou prévoir un retry au démarrage.

**Quelle différence entre découverte et load balancing ?**
La découverte répond à « quelles instances existent ? ». Le load balancing répond à « laquelle j'appelle maintenant ? ». Eureka fournit la liste ; Spring Cloud LoadBalancer choisit.

**Eureka est-il un point de défaillance unique ?**
Oui, si on déploie un seul serveur. En production, on réplique les serveurs Eureka et on configure les clients avec plusieurs URLs (`defaultZone`). Les clients gardent aussi un cache, donc une courte panne du registre ne les empêche pas de continuer avec la dernière liste connue.

## 8. Pièges d'examen

- **« Eureka répartit la charge »** : non, il fournit la liste. La répartition est faite par le load balancer.
- **« Eureka est un DNS »** : non, il gère des instances, des ports, des heartbeats et des métadonnées.
- **« L'enregistrement est immédiat »** : non, compter ~30 s.
- **« Le registre est toujours à jour »** : non, cohérence à terme ; un client peut appeler une instance morte.
- **« Eureka garantit la cohérence »** : non, il privilégie la disponibilité (AP).
- **« Il suffit d'ajouter Eureka pour rendre le système résilient »** : non, il résout l'adresse, pas la panne. Il faut des timeouts, retries et un circuit breaker (TP5).
- **« `getInstances(...).get(0)` est du load balancing »** : non, c'est un choix arbitraire de la première instance. C'est fragile si elle est morte.
- **« Le serveur Eureka doit s'enregistrer lui-même »** : inutile en autonome ; en cluster, les pairs se connaissent via la configuration.

## 9. Questions types

**Pourquoi Eureka est-il adapté aux micro-services Spring Cloud ?**
Parce qu'il s'intègre naturellement : `spring.application.name`, `@EnableDiscoveryClient`, `DiscoveryClient`, Spring Cloud LoadBalancer. Les services se déclarent et se trouvent sans configuration d'adresse centralisée.

**Que se passe-t-il si le registre tombe ?**
Les clients continuent avec leur cache et la dernière liste connue. Les nouveaux services ne peuvent plus s'enregistrer, et les listes ne se mettent plus à jour. D'où la réplication du registre.

**Pourquoi la découverte côté client est-elle plus flexible ?**
Le client connaît toutes les instances et peut appliquer sa propre politique (zone, version, poids, retry). Il n'y a pas de proxy central à dimensionner. En contrepartie, chaque client embarque la logique de découverte.

> **Réponse en trois temps pour le TP4 :** problème = les adresses des instances changent et sont codées en dur ; solution = registre Eureka, enregistrement par nom, découverte côté client ; limite = le registre ne protège pas des pannes ni des lenteurs, ce qui motive le TP5.

---

# TP5 — Résilience des micro-services avec Resilience4j

## 1. Le problème

`service-commande` (8080) appelle `service-client` (8081). Que se passe-t-il si `service-client` est arrêté ? Et s'il est lent ? Et s'il répond une fois sur deux ?

Un service qui fonctionne peut devenir incapable de répondre parce qu'un service dont il dépend est mort ou lent. C'est la **panne en cascade**. Le but du TP est de construire une architecture **résiliente** : continuer à rendre un service acceptable, même dégradé.

## 2. L'architecture et le problème de base

```
Requête
   |
   v
+-------------------+        HTTP GET /clients/1        +-------------------+
| service-commande  |  ------------------------------>   | service-client    |
| port 8080         |                                   | port 8081         |
| @RestController   |  <------------------------------   | renvoie Alice     |
+-------------------+        Client(id, "Alice")         +-------------------+
```

Sans protection, `RestTemplate.getForObject` lève une `ResourceAccessException` (cause : `ConnectException: Connection refused`) si le client est arrêté. `service-commande` renvoie alors une erreur 500. Le service est techniquement vivant, mais il ne rend plus le service attendu.

**Est-ce souhaitable ?** Non. Une panne locale ne devrait pas devenir une panne globale. Un service dépendant doit pouvoir :

- détecter l'échec rapidement ;
- ne pas attendre indéfiniment ;
- ne pas réessayer bêtement des centaines de fois ;
- renvoyer une réponse de repli utile ;
- revenir à la normale quand la dépendance revient.

## 3. Fallback : la réponse de repli

**Principe.** Si l'appel distant échoue, on n'expose pas l'erreur à l'appelant : on renvoie une réponse de substitution (valeur par défaut, donnée en cache, message dégradé).

**Règles de signature.** La méthode de fallback doit :

- avoir le même type de retour que la méthode protégée ;
- avoir les mêmes paramètres, plus un dernier paramètre de type `Throwable` (ou l'exception) ;
- être une méthode de la même classe (c'est la forme utilisée dans le TP).

Exemple conceptuel : `getCommande(Long id)` a pour fallback `clientFallback(Long id, Throwable e)`.

**Ce qui fait un bon fallback :**

- il est **rapide** et ne dépend d'aucun service distant ;
- il est **sûr** : on ne prétend pas qu'un paiement a réussi ; on renvoie une information honnête (« indisponible », « en cours ») ;
- il est **observable** : on logue et on compte les déclenchements ;
- il est **cohérent** avec le métier : une liste vide peut être acceptable, un faux solde non.

**Limites :** le fallback masque la panne. Il faut surveiller son taux de déclenchement, sinon on peut croire que tout va bien alors que le service est dégradé depuis des jours. Il ne répare rien : il maintient l'expérience utilisateur.

## 4. Retry : réessayer les pannes passagères

**Principe.** Certaines pannes sont temporaires : coupure réseau brève, redémarrage, surcharge momentanée. On réessaie automatiquement l'appel.

Configuration du TP : `max-attempts: 3`, `wait-duration: 1s`.

**Combien de tentatives ?** `max-attempts` compte **le total**, pas les retries supplémentaires. Avec 3, il y a 1 appel initial + 2 retries. Avec `wait-duration: 1s`, on attend environ 1 s entre les essais, donc environ 2 s avant l'échec final (hors durée des appels).

**Quand réessayer ?**

- Erreurs réseau, timeouts, 5xx temporaires : oui.
- 4xx définitifs (400, 401, 403, 404) : non, réessayer ne changera rien. En revanche, 408 (timeout) et 429 (trop de requêtes) peuvent être réessayés avec un backoff.
- Opérations non idempotentes (POST qui crée) : dangereux sans clé d'idempotence ; on peut créer deux fois.

**Bonnes pratiques :**

- **Backoff exponentiel** : attendre de plus en plus (1 s, 2 s, 4 s…).
- **Jitter** : ajouter un délai aléatoire pour éviter que tous les clients réessaient en même temps (effet de troupeau).
- **Limiter le nombre d'essais** et la durée totale.
- **Réessayer seulement ce qui est réessayable.**

**Le danger : l'amplification de la panne.** Si chaque service réessaie 3 fois, une chaîne de 5 services peut multiplier la charge par 3⁵ = 243. Le service distant, déjà en difficulté, est submergé. C'est le **retry storm**. D'où le circuit breaker et le backoff.

## 5. Circuit Breaker : le disjoncteur

**Principe.** Comme un disjoncteur électrique : si un service échoue trop souvent, on arrête temporairement de l'appeler. On répond immédiatement avec le fallback, sans consommer de thread ni de réseau. Après un délai, on teste prudemment si le service est revenu.

### Les trois états

```
                 échecs >= seuil
      CLOSED  --------------------->  OPEN
        ^                              |
        |                              |  attente terminée
        |  tests réussis               v
        +--------------------------  HALF_OPEN
                                       |
                                       |  test échoué
                                       +----------> OPEN
```

- **CLOSED** (fermé) : fonctionnement normal. On compte les succès et les échecs sur une fenêtre glissante. Si le taux d'échec atteint le seuil, on passe à OPEN.
- **OPEN** (ouvert) : les appels sont **rejetés immédiatement** avec `CallNotPermittedException` (ou directement le fallback). Aucun appel réseau n'est effectué. C'est le **fail fast**.
- **HALF_OPEN** (semi-ouvert) : après `wait-duration-in-open-state`, on autorise quelques appels de test. S'ils réussissent, on repasse à CLOSED ; s'ils échouent, on repasse à OPEN.

### Les paramètres du TP

| Paramètre | Valeur | Rôle |
|---|---|---|
| `sliding-window-size` | 5 | On juge sur les 5 derniers appels |
| `failure-rate-threshold` | 50 | Ouverture si au moins 50 % d'échecs |
| `wait-duration-in-open-state` | 10 s | Temps d'attente avant de tester le retour |
| `permitted-number-of-calls-in-half-open-state` | 2 | Nombre d'appels de test autorisés |

**Calcul concret.** Fenêtre de 5, seuil 50 %, minimum d'appels 5 (par défaut, le minimum est plafonné à la taille de la fenêtre en mode compteur). Il faut donc 5 appels enregistrés. Avec 2 échecs sur 5, le taux est 40 % : le circuit reste fermé. Avec 3 échecs sur 5, le taux est 60 % : il s'ouvre.

**Nuance importante :** `minimum-number-of-calls` est le nombre d'appels nécessaires avant de calculer le taux. Par défaut 100, mais en mode fenêtre comptée, il est plafonné à `sliding-window-size`. C'est pour cela qu'avec une fenêtre de 5, le breaker peut s'ouvrir après 5 appels.

**Pourquoi HALF_OPEN ?** Pour ne pas rouvrir les vannes d'un coup. On teste avec peu de trafic ; si le service est encore malade, on se referme immédiatement. C'est un compromis entre ne rien tester et tout retester.

**Rôle de `wait-duration-in-open-state` ?** Laisser au service distant le temps de redémarrer ou de se rétablir, sans le bombarder. Pendant ce temps, on répond en mode dégradé.

**Slow calls.** Un circuit breaker peut aussi s'ouvrir sur des appels **lents**, via `slow-call-duration-threshold` et `slow-call-rate-threshold`. C'est utile quand la lenteur est le symptôme principal. Ce n'est pas configuré dans le TP, mais c'est un point à savoir citer.

## 6. Timeout : borner l'attente

**Le problème du service lent.** Si `service-client` fait `Thread.sleep(10000)`, `service-commande` attend 10 s par requête. `RestTemplate` n'a pas de timeout de lecture par défaut. Chaque requête bloquée occupe un **thread** de Tomcat (200 par défaut). Avec assez d'appels simultanés, tous les threads sont bloqués : `service-commande` ne répond plus à personne, même pour des requêtes qui ne dépendent pas du client.

**Un service lent est souvent plus dangereux qu'un service mort** : un service mort échoue vite et libère le thread ; un service lent accumule les threads et les connexions, et contamine tout l'appelant.

**TimeLimiter.** `timeout-duration: 2s` et `cancel-running-future: true` : au-delà de 2 s, l'appel est abandonné, compté comme un échec, et le fallback est invoqué.

**Contrainte technique.** `@TimeLimiter` ne s'applique qu'à une méthode **asynchrone** : elle doit renvoyer `CompletableFuture`, `CompletionStage` ou un type réactif. Sur une méthode synchrone, l'aspect ne peut pas borner l'exécution. Dans ce cas, on règle les timeouts du client HTTP (`connectTimeout`, `readTimeout` sur `RestTemplate`, ou configuration `WebClient`).

**Nuance :** `cancel-running-future` annule le `CompletableFuture`, mais l'appel HTTP bloquant sous-jacent peut continuer à tourner si le client ne réagit pas à l'interruption. Le timeout libère l'appelant, pas nécessairement la ressource réseau. Pour une vraie annulation, il faut un client HTTP annulable.

## 7. Combiner les mécanismes

### L'ordre des aspects

Avec les annotations Spring de Resilience4j, l'ordre par défaut est, de l'extérieur vers l'intérieur :

```
Retry ( CircuitBreaker ( RateLimiter ( TimeLimiter ( Bulkhead ( méthode ) ) ) ) )
```

Donc : **Retry** est le plus externe, puis **Circuit Breaker**, puis **RateLimiter**, puis **TimeLimiter**, puis **Bulkhead**.

Conséquences :

- Un retry traverse le circuit breaker à chaque tentative : chaque tentative compte comme un appel pour le breaker.
- Le TimeLimiter est à l'intérieur du breaker : un timeout peut être vu comme un échec par le breaker (si l'exception remonte).
- Le fallback s'applique à la frontière de l'aspect qui le déclare. **Un fallback interne transforme l'échec en succès pour les aspects externes.**

### Le piège du fallback

Si le fallback est déclaré sur `@CircuitBreaker` (ou `@TimeLimiter`), il intercepte l'erreur **avant** que le `@Retry` (plus externe) ne la voie. Le Retry croit alors que l'appel a réussi et ne réessaie pas. On observe une seule tentative, avec le fallback immédiat.

C'est un piège classique d'examen : **le nombre de tentatives dépend de l'emplacement du fallback et de l'ordre des aspects**. Pour que le Retry serve réellement, on place généralement le fallback sur l'aspect le plus externe (`@Retry`), ou on laisse l'exception remonter jusqu'à lui. On peut aussi composer les décorateurs programmatiquement pour contrôler l'ordre exact.

Dans le code du TP, le fallback est sur `@CircuitBreaker` et `@TimeLimiter`. Il faut donc savoir expliquer que le comportement observé peut être « fallback dès le premier échec » plutôt que « 3 tentatives », et savoir dire comment corriger.

### Les scénarios à savoir raconter

Ces scénarios supposent un fallback placé sur l'aspect le plus externe (le Retry), pour que les tentatives aient réellement lieu. Avec le fallback du TP sur `@CircuitBreaker`, le Retry peut être court-circuité (voir le piège ci-dessus).

| Scénario | Ce qui se passe | Mécanismes sollicités |
|---|---|---|
| Client disponible et rapide | Réponse nominale | Aucun |
| Client arrêté (connexion refusée) | Échec rapide, retries, puis fallback ; après plusieurs échecs, le circuit s'ouvre | Retry + Circuit Breaker + Fallback |
| Client lent (10 s) | Chaque appel est coupé à 2 s ; timeouts répétés ; le circuit peut s'ouvrir ; réponse dégradée rapide | Timeout + Retry + Circuit Breaker + Fallback |
| Panne intermittente | Le 2e ou 3e essai réussit ; pas de fallback | Retry |
| Client redémarré | Après 10 s, HALF_OPEN ; 2 tests réussis ; retour à CLOSED | Circuit Breaker |
| Surcharge | Si elle provoque des échecs ou des timeouts, le circuit s'ouvre ; les appels sont rejetés vite et le service protégé respire | Circuit Breaker (+ Bulkhead hors TP) |
| Fallback lui-même en panne | L'erreur remonte ; il faut un fallback sûr et local | Conception du fallback |

**Le rôle de chacun en une phrase :**

- **Timeout** : borne l'attente d'un appel.
- **Retry** : absorbe une panne passagère.
- **Circuit Breaker** : arrête d'insister sur une panne durable.
- **Fallback** : garantit une réponse utile.
- **Bulkhead** (hors TP, à citer) : limite le nombre d'appels simultanés pour ne pas épuiser les threads.

## 8. Réponses modèles aux questions du TP

**Que se passe-t-il quand le service client est arrêté, sans protection ?**
`RestTemplate` lève une `ResourceAccessException` (connexion refusée). `service-commande` renvoie une erreur 500. Le service est vivant mais incapable de répondre correctement.

**Le service `service-commande` peut-il encore répondre correctement ?**
Non, pas sans protection. Il dépend du client pour construire sa réponse. C'est une panne en cascade.

**Est-il souhaitable qu'une panne du client entraîne une panne de `service-commande` ?**
Non. Un service devrait isoler ses dépendances et continuer à rendre un service dégradé. C'est le principe de la résilience.

**Quel est l'intérêt du fallback ?**
Éviter l'erreur brute, fournir une réponse de repli rapide et utile, préserver l'expérience utilisateur et empêcher la panne de se propager. Il ne répare pas la dépendance ; il maintient le service.

**Combien de tentatives sont effectuées ?**
Avec `max-attempts: 3`, trois essais au total (1 + 2 retries), soit environ 2 s d'attente avec `wait-duration: 1s`. **Mais** si le fallback est placé sur un aspect interne (Circuit Breaker ou TimeLimiter), le Retry peut ne voir aucune erreur et n'effectuer qu'une tentative. C'est le piège d'ordre des aspects.

**Pourquoi le Retry peut-il être utile ?**
Parce que beaucoup de pannes sont brèves : un paquet perdu, un redémarrage de pod, une surcharge momentanée. Réessayer évite une erreur alors que le service revient.

**Pourquoi le Retry peut-il être dangereux ?**
Contre un service complètement indisponible, il multiplie les requêtes et aggrave la panne (amplification). Il peut aussi dupliquer une opération non idempotente. D'où le backoff, le jitter, le circuit breaker et les clés d'idempotence.

**Quels sont les états du Circuit Breaker ?**
CLOSED (normal), OPEN (appels coupés, fallback immédiat), HALF_OPEN (quelques appels de test pour décider).

**Pourquoi le Circuit Breaker passe-t-il à OPEN ?**
Parce que le taux d'échec (ou de lenteur) dépasse le seuil sur la fenêtre glissante, après un minimum d'appels enregistrés.

**Que se passe-t-il lorsqu'il est OPEN ?**
Les appels sont rejetés sans être envoyés au service distant (`CallNotPermittedException`) et le fallback est renvoyé immédiatement. C'est le fail fast : on protège l'appelant et le service distant.

**Pourquoi utiliser HALF_OPEN ?**
Pour tester prudemment le retour du service avec un nombre limité d'appels, sans rouvrir tout le trafic d'un coup.

**Quel est le rôle de `wait-duration-in-open-state` ?**
Laisser un délai de répit au service distant avant de retenter. Pendant ce délai, on répond en mode dégradé.

**Que constate-t-on avec un service lent ?**
Sans timeout, chaque requête attend 10 s ; les threads de Tomcat se remplissent ; le service appelant devient lui-même lent puis indisponible. Avec le TimeLimiter à 2 s, l'attente est coupée et le fallback répond ; le thread bloqué sous-jacent peut toutefois continuer si le client HTTP n'est pas annulable.

**Quelle différence entre timeout et circuit breaker ?**
Le timeout borne **un** appel dans le temps. Le circuit breaker décide, sur **plusieurs** appels, d'arrêter d'appeler un service qui échoue. Le timeout est un signal d'échec pour le breaker.

**Quelle différence entre retry et circuit breaker ?**
Le retry insiste pour réussir malgré une panne passagère. Le circuit breaker arrête d'insister quand la panne est durable. Ils sont complémentaires, mais l'ordre et le fallback doivent être maîtrisés.

## 9. Application aux philosophes

Si un philosophe ou une fourchette devient indisponible ou lent :

- **Timeout** sur chaque demande de fourchette : on ne reste pas bloqué indéfiniment.
- **Tout ou rien** : si la deuxième fourchette n'arrive pas dans le délai, on **relâche la première** avant de réessayer. Sinon on recrée la détention et attente, donc l'interblocage.
- **Backoff avec jitter** : réessayer plus tard, sans synchroniser tous les philosophes sur le même instant.
- **Circuit breaker par voisin** : si un voisin est manifestement en panne, arrêter de le harceler et répondre en mode dégradé (attendre, sauter un repas, le signaler).
- **Bail (lease) sur les fourchettes** : une fourchette réservée expire après un délai, pour qu'un philosophe mort ne la garde pas éternellement.
- **Idempotence des demandes** : un identifiant unique par demande, pour qu'une retransmission ne crée pas un double verrou.
- **Observabilité** : logs, métriques, état des circuits, pour distinguer une panne d'un ralentissement.
- **Sûreté vs vivacité** : mieux vaut un philosophe qui attend qu'un système qui se bloque ; mais un système qui n'avance jamais n'est pas acceptable non plus. La résilience cherche l'équilibre.

## 10. Pièges d'examen

- **« Le fallback répare le service »** : non, il masque la panne et fournit une réponse de repli.
- **« Retry = toujours bon »** : non, il peut amplifier une panne et dupliquer des effets.
- **« Le circuit breaker ouvre dès le premier échec »** : non, il faut un minimum d'appels et un taux dépassé.
- **« OPEN envoie encore des requêtes »** : non, il les rejette immédiatement (sauf en HALF_OPEN, avec un quota).
- **« HALF_OPEN est un état stable »** : non, c'est un état de test transitoire.
- **« Le timeout suffit »** : non, il protège un appel mais ne protège pas de la répétition ni de la surcharge.
- **« Un service lent est moins grave qu'un service mort »** : souvent l'inverse, car il consomme des threads et des connexions.
- **« `@TimeLimiter` marche sur une méthode synchrone »** : non, il faut un retour asynchrone (`CompletableFuture`, etc.).
- **« L'ordre des annotations sur la méthode définit l'ordre d'exécution »** : non, c'est l'ordre des aspects (configurable) qui compte.
- **« Le fallback peut appeler le même service »** : mauvaise idée ; il doit être local, rapide et sûr.
- **« Le circuit breaker remplace le retry »** : non, ils traitent des temporalités différentes.
- **« La résilience rend le système correct »** : non, elle rend le système tolérant aux pannes ; la correction de la coordination reste un problème distinct.

## 11. Questions types

**Pourquoi un service lent peut-il faire tomber tout le système ?**
Parce que chaque appel bloquant immobilise un thread. Le pool de threads se remplit, les nouvelles requêtes attendent, et le service devient incapable de répondre même à ce qui ne dépend pas de la dépendance lente. La lenteur se propage plus vite qu'une panne franche.

**Comment dimensionner un circuit breaker ?**
En fonction du trafic et de la tolérance aux erreurs : fenêtre assez grande pour être significative, seuil aligné sur le SLO, minimum d'appels pour éviter d'ouvrir sur du bruit, délai OPEN adapté au temps de récupération du service. Il faut aussi surveiller les transitions et le taux de fallback.

**Pourquoi combiner les mécanismes ?**
Parce qu'ils couvrent des cas différents : le timeout borne un appel, le retry absorbe une panne brève, le circuit breaker arrête une panne durable, le fallback maintient la réponse. Ensemble, ils évitent l'attente infinie, la tempête de retries et la panne en cascade.

**Quelle différence entre résilience et haute disponibilité ?**
La haute disponibilité vise à ne pas s'arrêter (redondance, réplication). La résilience vise à continuer à fonctionner **malgré** les pannes, y compris en mode dégradé. Les deux se complètent.

> **Réponse en trois temps pour le TP5 :** problème = une dépendance lente ou morte fait tomber l'appelant ; solution = timeout, retry, circuit breaker et fallback pour isoler et dégrader proprement ; limite = la coordination et la cohérence distribuées restent difficiles.

---

# Auto-test final : 25 questions pour vérifier ta compréhension

Réponds à voix haute, en une ou deux phrases, avant de lire la réponse.

**TP1**

1. **Pourquoi la deuxième instance sur 8080 échoue-t-elle ?**    Le port est déjà écouté par la première instance ; le système refuse la seconde liaison (`BindException`). Un port ne peut être détenu que par un processus à la fois, hors partage explicite.

2. **Deux conteneurs peuvent-ils écouter sur 8080 ? Pourquoi ?**
   Oui, en interne : chaque conteneur a son propre espace réseau. Ce sont les ports publiés sur l'hôte qui doivent être différents.

3. **Que signifie `-p 8081:8080` ?**
   L'hôte publie 8081 et redirige vers le 8080 interne du conteneur. Format hôte:conteneur.

4. **Service ou instance : laquelle a un port ?**
   L'instance. Le service est le code et le contrat ; l'instance est l'exécution qui écoute.

5. **Pourquoi Docker aide-t-il à scaler ?**
   L'image est reproductible et portable ; on peut lancer plusieurs conteneurs identiques, isolés, derrière un répartiteur.

**TP2**

6. **Combien de requêtes HTTP dans la chaîne `curl → client-service → produit-service` ?**
   Deux. Trois processus, mais deux sauts HTTP.

7. **Qui est le client HTTP ?**
   Cela dépend de l'échange : `client-service` est serveur pour l'utilisateur et client pour `produit-service`.

8. **Que se passe-t-il si `produit-service` est arrêté ?**
   `client-service` reçoit une erreur de connexion (`ResourceAccessException`) et renvoie une 500 s'il ne gère pas le cas. C'est le couplage temporel.

9. **GET vs POST ?**
   GET lit, sans corps, idempotent. POST crée ou déclenche, avec corps, non idempotent.

10. **Pourquoi REST est-il dit « synchrone » ?**
    L'appelant attend la réponse avant de continuer ; il est bloqué pendant l'appel.

**TP3**

11. **Kafka supprime-t-il un message après lecture ?**
    Non. C'est un journal avec rétention ; chaque groupe gère son offset. Le message reste jusqu'à expiration de la rétention.

12. **Même groupe vs groupes différents ?**
    Même groupe : les partitions sont partagées, chaque message est lu par un seul consommateur du groupe. Groupes différents : chaque groupe reçoit tout.

13. **Un consommateur arrêté perd-il les messages ?**
    Non, ils sont conservés et relus au redémarrage depuis le dernier offset commité, dans la limite de la rétention.

14. **Pourquoi utiliser une clé de message ?**
    Pour choisir la partition et garantir l'ordre des messages d'une même clé (par exemple les commandes d'un client).

15. **Pourquoi Kafka est-il moins adapté que REST pour une réponse immédiate ?**
    Parce qu'il est asynchrone : il n'y a pas de réponse directe au producteur ; il faut corréler, attendre, gérer les délais. REST est plus simple pour du request/response.

**TP4**

16. **À quoi sert Eureka ?**
    À enregistrer les instances d'un service sous un nom logique et à permettre aux autres de les retrouver sans adresse codée en dur.

17. **Eureka répartit-il la charge ?**
    Non. Il fournit la liste des instances ; le load balancer choisit laquelle appeler.

18. **Pourquoi le premier appel peut-il renvoyer une liste vide ?**
    Parce que l'enregistrement et la propagation ne sont pas instantanés (~30 s). Il faut attendre ou prévoir un retry.

19. **Que se passe-t-il si une instance ne renvoie plus de heartbeat ?**
    Eureka finit par la retirer du registre (environ 90 s). C'est une détection approximative.

20. **Pourquoi Eureka est-il un système AP ?**
    Il privilégie la disponibilité et la tolérance au partitionnement ; les clients peuvent voir une liste légèrement obsolète (cohérence à terme).

**TP5**

21. **Que fait le fallback ?**
    Il renvoie une réponse de repli quand l'appel échoue, au lieu de propager l'erreur. Il doit être local, rapide et sûr.

22. **Pourquoi le retry peut-il aggraver une panne ?**
    Parce qu'il multiplie les requêtes vers un service déjà en difficulté (amplification, retry storm). Il faut du backoff, du jitter et un circuit breaker.

23. **Décris les trois états du circuit breaker.**
    CLOSED : normal, on compte les échecs. OPEN : appels rejetés, fallback immédiat. HALF_OPEN : quelques appels de test pour décider du retour à CLOSED ou OPEN.

24. **Pourquoi un service lent est-il dangereux ?**
    Il bloque les threads de l'appelant ; le pool s'épuise et le service devient indisponible, même pour les requêtes indépendantes.

25. **Pourquoi combiner timeout, retry, circuit breaker et fallback ?**
    Chacun couvre un aspect : borner l'attente, absorber une panne brève, arrêter une panne durable, fournir une réponse de repli. Ensemble, ils évitent la cascade et l'attente infinie.

---

# Les 12 confusions à ne jamais faire

1. **Service ≠ instance** : le code vs l'exécution.
2. **Image ≠ conteneur** : le modèle vs l'instance en cours.
3. **`EXPOSE` ≠ publication** : documenter vs publier réellement.
4. **Port hôte ≠ port conteneur** : l'extérieur vs l'intérieur.
5. **REST ≠ HTTP** : un style architectural vs un protocole.
6. **Synchrone ≠ asynchrone** : attendre la réponse vs publier et continuer.
7. **Topic ≠ partition** : le canal vs l'unité de parallélisme et d'ordre.
8. **Groupe de consommateurs ≠ topic** : qui lit ensemble vs quoi est lu.
9. **Registre ≠ load balancer** : trouver les instances vs choisir laquelle.
10. **Retry ≠ circuit breaker** : insister vs arrêter d'insister.
11. **Timeout ≠ circuit breaker** : borner un appel vs protéger sur plusieurs appels.
12. **Interblocage ≠ famine** : personne n'avance vs le système avance mais pas tout le monde.

---

# Checklist « suis-je prêt ? »

- [ ] Je peux expliquer chaque TP en 30 secondes avec le trio problème → solution → limite.
- [ ] Je sais dessiner de mémoire les schémas du TP1 (hôte/conteneurs), TP2 (deux sauts HTTP), TP3 (producteur/topic/groupes), TP4 (registre/client), TP5 (états du circuit breaker).
- [ ] Je sais définir : service, instance, port, image, conteneur, couplage, idempotence, SPOF, topic, partition, offset, groupe de consommateurs, registre, heartbeat, fallback, retry, circuit breaker, timeout.
- [ ] Je sais répondre aux questions « que se passe-t-il si… » pour chaque TP (deuxième instance, service arrêté, consommateur arrêté, registre indisponible, service lent).
- [ ] Je sais expliquer les trois états du circuit breaker et les paramètres du TP5.
- [ ] Je sais expliquer le piège de l'ordre des aspects et de l'emplacement du fallback.
- [ ] Je sais comparer REST et Kafka sans dire que l'un est « mieux » dans l'absolu.
- [ ] Je sais distinguer découverte, load balancing et résilience.
- [ ] Je connais les quatre conditions de Coffman et au moins trois façons de casser l'une de ces conditions.
- [ ] Je sais dire pourquoi un service lent peut être plus dangereux qu'un service mort.

