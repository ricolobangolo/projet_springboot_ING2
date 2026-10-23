# TP1 - Instances d'un micro-service Spring Boot et Docker

## Prerequis
Java 21+ et Maven 3.9+ (Docker Desktop optionnel).

## Compiler
```bat
cd hello-service
mvn clean package
```

## Lancer (2 instances : 8080 et 8081)
```bat
DEMARRER.bat
```

## Commandes par sous-dossier
```bat
cd hello-service
mvn spring-boot:run
mvn spring-boot:run -Dspring-boot.run.arguments=--server.port=8081
```

## Ports et URL de test
- http://localhost:8080/hello?name=Alice
- http://localhost:8081/hello?name=Bob
- http://localhost:8080/hello (sans nom) -> Hello World!

## Arreter
Fermer les deux fenetres, ou :
```bat
DEMARRER.bat --stop
```

## Docker (optionnel)
```bat
cd hello-service
docker build -t hello-service .
docker run --rm -p 8080:8080 hello-service
docker run --rm -p 8081:8080 hello-service
```
Arret Docker : `docker compose down` (depuis ce dossier) ou fermer les conteneurs.
