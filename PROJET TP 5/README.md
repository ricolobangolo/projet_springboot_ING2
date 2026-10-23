# TP5 - Resilience des microservices (Resilience4j)

## Prerequis
Java 21+ et Maven 3.9+ (aucun Docker necessaire).

## Compiler
```bat
mvn clean package
```

## Lancer
```bat
DEMARRER.bat
```
Mode service lent (simulation du timeout) :
```bat
DEMARRER.bat --slow
```

## Commandes par sous-dossier
```bat
cd service-client
mvn spring-boot:run

cd service-commande
mvn spring-boot:run
```

## Ports et URL de test
- Service Commande : http://localhost:8080/commandes/10
- Service Client : http://localhost:8081/clients/1
- Reponse nominale : `Commande 10 pour le client Alice`
- Client arrete : `Service Client indisponible. Commande 10 traitee en mode degrade.`

## Arreter
```bat
DEMARRER.bat --stop
```
