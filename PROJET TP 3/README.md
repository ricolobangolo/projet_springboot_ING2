# TP3 - Kafka et Spring Boot

## Prerequis
Java 21+, Maven 3.9+ et Docker Desktop demarre (Kafka tourne dans un conteneur).
Si un broker ecoute deja sur `localhost:9092`, Docker n'est pas necessaire.

## Compiler
```bat
mvn clean package
```

## Lancer
```bat
DEMARRER.bat
```
Le script demarre Kafka (`docker compose up -d`), compile puis lance les trois services.

## Commandes par sous-dossier
```bat
docker compose up -d
cd commandes-service
mvn spring-boot:run

cd clients-service
mvn spring-boot:run

cd statistiques-service
mvn spring-boot:run
```

Le test d'integration `KafkaSmokeTest` ne s'execute que si `KAFKA_BOOTSTRAP_SERVERS` est defini.

## Ports et URL de test
- Kafka : `localhost:9092`, topic `commandes-creees` (3 partitions)
- Commandes (producteur) : http://localhost:8080/commandes
- Clients (consommateur) : http://localhost:8081/clients
- Statistiques (2e consommateur) : http://localhost:8082/statistiques

Publier une commande :
```bat
curl -X POST http://localhost:8080/commandes -H "Content-Type: application/json" -d "{\"commande_id\":10,\"client_id\":2,\"produit\":\"PC\",\"montant\":1200}"
```

## Arreter
```bat
DEMARRER.bat --stop
```
ou, manuellement : `docker compose down` puis fermer les trois fenetres.
