# TP4 - Service Registration and Discovery (Eureka)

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
Le script demarre automatiquement le registre puis le client dans deux fenetres.

## Commandes par sous-dossier
```bat
cd eureka-service
mvn spring-boot:run

cd eureka-client
mvn spring-boot:run
```

## Ports et URL de test
- Registre Eureka : http://localhost:8761
- Applications enregistrees : http://localhost:8761/eureka/apps
- Client : http://localhost:8080/service-instances/a-bootiful-client

Si la liste est vide, attendre ~30 s (enregistrement + rafraichissement du registre).

## Arreter
```bat
DEMARRER.bat --stop
```
ou fermer les deux fenetres.
