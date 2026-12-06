# HAI704I · TP4 — Services gRPC (Hôtels, Agences, Comparateur)

Guide technique de l'avancement actuel du projet (**étapes A1 à A3 complètes**) : architecture des modules, construction Maven, lancement de plusieurs hôtels et scénarios de test complets dans **Postman**.

---

## 1. État d'avancement

| Étape | Statut | Contenu réalisé |
|---|---|---|
| **A1** | Fait | Contrat [`contrat-hotel/src/main/proto/hotel.proto`](contrat-hotel/src/main/proto/hotel.proto) + document de conception figé [`docs/contrat-A1.md`](docs/contrat-A1.md) (types, métadonnées, statuts gRPC, idempotence). |
| **A2** | Fait | Squelette multi-modules (`pom.xml` racine + `contrat-hotel` + `hotel`), serveur Spring Boot gRPC configurable par YAML, réflexion activée, `Rechercher`, `ConsulterOffre`, `ObtenirPhoto`, latence configurable, tests in-process. |
| **A3** | Fait | Intercepteur de métadonnées (`x-agence-id`, `x-agence-secret`), authentification et autorisation (`UNAUTHENTICATED` / `PERMISSION_DENIED`), tarifs partenaires configurables, `Reserver` idempotent (`cle_idempotence`), persistance JPA/H2 en fichier (`./donnees/<hotel.id>.mv.db`). |
| **A4–A7** | À venir | Client agence avec défaillance partielle, serveur agence en flux (`contrat-agence`, `agence`), CLI `comparateur`, évolution compatible de contrat. |

---

## 2. Environnement et versions

- **JDK** : Java 17 minimum (compilé avec `<release>17</release>`, testé sur JDK `27.0.1`).
- **Maven** : testé avec Apache Maven `3.10.0`.
- **gRPC / Protobuf** : `grpc-java` `1.84.1`, `protobuf-java` `4.36.2`, `io.github.ascopes:protobuf-maven-plugin` `5.1.12` (option `@generated=omit`).
- **Serveur Hôtel** : Spring Boot `4.1.3` (`spring-boot-starter-grpc-server`, `spring-boot-starter-data-jpa`, `h2` en mode fichier `jdbc:h2:file:./donnees/${hotel.id};DB_CLOSE_DELAY=-1`).

---

## 3. Architecture actuelle des projets

```text
TP4-GRPC/
├── pom.xml                           # Agrégateur Maven racine (contrat-hotel, hotel)
├── contrat-hotel/                    # Module contrat seul (aucune logique métier)
│   ├── pom.xml                       # Exécute protoc + protoc-gen-grpc-java
│   └── src/main/proto/hotel.proto    # Paquet wire hai704i.hotel.v1
├── hotel/                            # Serveur gRPC Spring Boot (dépend de contrat-hotel)
│   └── src/
│       ├── main/java/fr/umontpellier/hai704i/hotel/
│       │   ├── HotelApplication.java
│       │   ├── config/
│       │   │   └── HotelProperties.java              # Chambres, tarifs de base, agences partenaires
│       │   ├── persistence/
│       │   │   ├── ReservationEntity.java            # Contrainte unique (agence_id, cle_idempotence)
│       │   │   └── ReservationRepository.java        # Rejeu + détection de chevauchements
│       │   ├── service/
│       │   │   ├── HotelMetierService.java           # Auth, calcul tarifs, métier réservation
│       │   │   ├── ReservationTransactionService.java # Transaction + gestion concurrence rejeu
│       │   │   └── *Exception.java                   # Exceptions métier typées
│       │   └── grpc/
│       │       ├── AgenceMetadataInterceptor.java    # Copie x-agence-id / x-agence-secret -> Context
│       │       └── HotelGrpcService.java             # Façade @GrpcService + mapping statuts gRPC
│       ├── main/resources/
│       │   ├── application.yml       # Port 50051, réflexion activée, H2 fichier ./donnees/${hotel.id}
│       │   └── photos/               # chambre-simple.png, chambre-double.png, suite.png
│       └── test/
│           ├── resources/application-test.yml        # H2 mémoire pour les tests in-process
│           └── java/fr/umontpellier/hai704i/hotel/
│               ├── HotelApplicationTests.java
│               ├── HotelGrpcServiceTest.java         # 9 tests (A2 + A3)
│               └── HotelPersistanceRedemarrageTest.java # Survie H2 fichier après redémarrage
├── config/
│   ├── hotel-1.yml                   # Hotel Le Palace (port 50051, Montpellier)
│   └── hotel-2.yml                   # Hotel Soleil Mediterranee (port 50052, Marseille)
└── docs/
    └── contrat-A1.md                 # Conception A1 originale
```

### Ce qui est engendré et où
- Les classes Protobuf et stubs gRPC (`HotelServiceGrpc`, messages et builders) sont engendrées **uniquement** dans `contrat-hotel/target/generated-sources/protobuf/` lors de la compilation Maven.
- Elles ne sont jamais modifiées à la main ni versionnées (`.gitignore` exclut `target/`).
- Le module `hotel` consomme `contrat-hotel` comme dépendance Maven et ne contient aucun plugin `protobuf-maven-plugin`.

---

## 4. Construction et tests automatisés

Depuis la racine `TP4-GRPC/` :

```powershell
mvn clean verify
```

Cette commande :
1. Génère et compile les classes du contrat dans `contrat-hotel/target/`.
2. Compile `hotel` et exécute les **11 tests JUnit** (`HotelApplicationTests` : 1, `HotelGrpcServiceTest` : 9 tests *in-process* A2/A3, `HotelPersistanceRedemarrageTest` : 1 test de redémarrage complet sur base H2 fichier).
3. Empaquette le JAR exécutable `hotel\target\hotel-0.0.1-SNAPSHOT.jar`.

*(Si un processus hôtel tourne encore sur Windows, arrêtez-le avec `Ctrl+C` avant `mvn clean verify` afin de libérer le fichier `.jar`.)*

---

## 5. Lancer deux hôtels sans recompiler

Ouvrir **deux terminaux** à la racine `TP4-GRPC/` après `mvn clean verify` :

**Terminal 1 — Hôtel 1 (`Hotel Le Palace`, port `50051`) :**
```powershell
java -jar hotel\target\hotel-0.0.1-SNAPSHOT.jar --spring.config.additional-location=file:config/hotel-1.yml
```

**Terminal 2 — Hôtel 2 (`Hotel Soleil Mediterranee`, port `50052`) :**
```powershell
java -jar hotel\target\hotel-0.0.1-SNAPSHOT.jar --spring.config.additional-location=file:config/hotel-2.yml
```

### Données et agences configurées

| Fichier | Port | `hotel.id` | Chambres (`offre_id` / type / lits / prix base par nuit) | Tarifs agences |
|---|---|---|---|---|
| `config/hotel-1.yml` | `50051` | `hotel-palace` | `ch-101` (Simple, 1 lit, `8000` cts) · `ch-102` (Double, 2 lits, `12000` cts) · `ch-201` (Suite, 4 lits, `24000` cts) | `agence-a` `90%` · `agence-b` `110%` · `agence-lecture` `100%` |
| `config/hotel-2.yml` | `50052` | `hotel-soleil` | `ch-101` (Double Confort, 2 lits, `9500` cts) · `ch-102` (Familiale, 3 lits, `14500` cts) | `agence-a` `95%` · `agence-b` `105%` · `agence-lecture` `100%` |

### Base de données H2 (persistance A3)
- URL JDBC : `jdbc:h2:file:./donnees/${hotel.id};DB_CLOSE_DELAY=-1` (`donnees/hotel-palace.mv.db` et `donnees/hotel-soleil.mv.db` créés automatiquement au lancement).
- Remise à zéro : arrêter les hôtels puis supprimer le dossier `donnees/` (`Remove-Item -Recurse -Force donnees`).

> **Remarque :** aucune interface web Tomcat n'est embarquée dans `hotel`, donc les deux processus n'entrent pas en conflit sur un port HTTP `8080`.

---

## 6. Tester avec Postman

### 6.1. Connexion par réflexion serveur

1. Dans Postman : **New → gRPC**.
2. Adresse du serveur : `localhost:50051` (ou `localhost:50052` pour le second hôtel).
3. **TLS** : désactivé (cadenas fermé / `Use TLS` décoché).
4. Cliquer sur la liste des méthodes et choisir **Use Server Reflection** (`grpc.reflection.v1.ServerReflection` est activée via `spring.grpc.server.reflection.enabled: true`).
5. Sélectionner le service `hai704i.hotel.v1.HotelService` et la méthode voulue.

*(Alternative sans réflexion : importer directement `contrat-hotel/src/main/proto/hotel.proto` dans Postman.)*

### 6.2. En-têtes / Métadonnées et Authentification (`Auth`)

À partir de l'étape **A3**, **chaque appel** vers `HotelService` exige deux métadonnées dans l'onglet **Metadata** de Postman (clés ASCII en minuscules) :

| Clé | Exemple valide (`hotel-1` et `hotel-2`) | Tarif sur `hotel-1` / `hotel-2` | Droit `Reserver` |
|---|---|---|---|
| `x-agence-id` / `x-agence-secret` | `agence-a` / `secret-agence-a` | `90 %` / `95 %` | Oui |
| `x-agence-id` / `x-agence-secret` | `agence-b` / `secret-agence-b` | `110 %` / `105 %` | Oui |
| `x-agence-id` / `x-agence-secret` | `agence-lecture` / `secret-agence-lecture` | `100 %` / `100 %` | **Non** (`PERMISSION_DENIED`) |

- Métadonnées absentes ou secret erroné → `16 UNAUTHENTICATED`.
- `agence-lecture` appelant `Reserver` → `7 PERMISSION_DENIED`.

*(Pour repartir d'une base vide côté hôtel, arrêter l'hôtel et supprimer `./donnees/<hotel-id>.mv.db`.)*

---

### 6.3. Scénarios et messages JSON à envoyer dans Postman

> **Important :** les dates d'arrivée doivent être supérieures ou égales à la date du jour, avec `depart > arrivee` (les exemples ci-dessous utilisent `2027-06-10` → `2027-06-13`, soit 3 nuits).

#### 1) `Rechercher` — Cas nominal et tarifs différents (`localhost:50051`)
```json
{
  "sejour": {
    "arrivee": { "annee": 2027, "mois": 6, "jour": 10 },
    "depart":  { "annee": 2027, "mois": 6, "jour": 13 },
    "nb_personnes": 2
  }
}
```
- **Statut attendu** : `0 OK`
- **Réponse attendue (sur `50051`)** : `hotel-palace` et 2 offres (`ch-102` et `ch-201`) :
  - avec `agence-a` (90 %) : `ch-102` à `32400` centimes, `ch-201` à `64800` centimes ;
  - avec `agence-b` (110 %) : `ch-102` à `39600` centimes, `ch-201` à `79200` centimes.
  *(Le prix de base `12000` / `24000` par nuit ne sort jamais de l'hôtel.)*

#### 2) `Rechercher` — Avec plafond `prix_max_centimes` (`localhost:50051`)
```json
{
  "sejour": {
    "arrivee": { "annee": 2027, "mois": 6, "jour": 10 },
    "depart":  { "annee": 2027, "mois": 6, "jour": 13 },
    "nb_personnes": 2
  },
  "prix_max_centimes": 35000
}
```
- **Statut attendu** : `0 OK`
- **Réponse attendue** : `ch-102` (`32400`) avec `agence-a`, mais liste vide avec `agence-b` (`39600 > 35000`).

#### 3) `Rechercher` — Aucun résultat (`localhost:50051`)
```json
{
  "sejour": {
    "arrivee": { "annee": 2027, "mois": 6, "jour": 10 },
    "depart":  { "annee": 2027, "mois": 6, "jour": 13 },
    "nb_personnes": 6
  }
}
```
- **Statut attendu** : `0 OK` (pas une erreur)
- **Réponse attendue** : `hotel` renseigné et `offres: []` (liste vide).

#### 4) `Rechercher` — Dates incohérentes
```json
{
  "sejour": {
    "arrivee": { "annee": 2027, "mois": 6, "jour": 15 },
    "depart":  { "annee": 2027, "mois": 6, "jour": 12 },
    "nb_personnes": 1
  }
}
```
- **Statut attendu** : `3 INVALID_ARGUMENT`

---

#### 5) `ConsulterOffre` — Offre valide (`localhost:50051`)
```json
{
  "offre_id": "ch-102",
  "sejour": {
    "arrivee": { "annee": 2027, "mois": 6, "jour": 10 },
    "depart":  { "annee": 2027, "mois": 6, "jour": 13 },
    "nb_personnes": 2
  }
}
```
- **Statut attendu** : `0 OK` (`Double`, `32400` centimes avec `agence-a`, `39600` avec `agence-b`).

#### 6) `ConsulterOffre` — Offre inexistante
```json
{
  "offre_id": "ch-999",
  "sejour": {
    "arrivee": { "annee": 2027, "mois": 6, "jour": 10 },
    "depart":  { "annee": 2027, "mois": 6, "jour": 13 },
    "nb_personnes": 1
  }
}
```
- **Statut attendu** : `5 NOT_FOUND`

#### 7) `ConsulterOffre` — Capacité insuffisante (`ch-101` a 1 lit sur `50051`)
```json
{
  "offre_id": "ch-101",
  "sejour": {
    "arrivee": { "annee": 2027, "mois": 6, "jour": 10 },
    "depart":  { "annee": 2027, "mois": 6, "jour": 13 },
    "nb_personnes": 3
  }
}
```
- **Statut attendu** : `9 FAILED_PRECONDITION`

---

#### 8) `ObtenirPhoto` — Image binaire (`localhost:50051`)
```json
{
  "offre_id": "ch-101"
}
```
- **Statut attendu** : `0 OK`
- **Réponse attendue** : `type_media: "image/png"` et `contenu` affiché en base64 par Postman (car l'interface JSON ne dispose pas de type binaire natif ; sur le fil HTTP/2, Protobuf transporte bien des octets bruts).
- **Ouvrir l'image reçue depuis PowerShell** (en copiant la chaîne base64 de `contenu`) :
  ```powershell
  [IO.File]::WriteAllBytes("photo-ch-101.png", [Convert]::FromBase64String("<COLLER_BASE64_ICI>"))
  Invoke-Item "photo-ch-101.png"
  ```
- Avec `"offre_id": "ch-999"` : **Statut attendu** : `5 NOT_FOUND`.

---

#### 9) `Reserver` — Nominal, rejeu idempotent, conflits et persistance (A3)

**Étape A — Réservation initiale (`agence-a`)**
- **Méthode** : `hai704i.hotel.v1.HotelService / Reserver` sur `localhost:50051`
- **Metadata** : `x-agence-id = agence-a`, `x-agence-secret = secret-agence-a`
- **Message** :
```json
{
  "offre_id": "ch-102",
  "sejour": {
    "arrivee": { "annee": 2027, "mois": 6, "jour": 10 },
    "depart":  { "annee": 2027, "mois": 6, "jour": 13 },
    "nb_personnes": 2
  },
  "personne_principale": {
    "nom": "Dupont",
    "prenom": "Alice"
  },
  "cle_idempotence": "11111111-1111-1111-1111-111111111111"
}
```
- **Résultat attendu** : `0 OK`, `reference` (ex. `RES-A1B2C3D4`) et `prix_total` = `32400` centimes (`EUR`).

**Étape B — Rejeu idempotent (sans doublon)**
- Renvoyer exactement la **même** requête avec les **mêmes** métadonnées (`agence-a`) et la **même** `cle_idempotence`.
- **Résultat attendu** : `0 OK` avec exactement la **même** `reference` et `32400` centimes (aucune seconde réservation en base).

**Étape C — Même clé réutilisée avec un autre contenu**
- Garder `cle_idempotence = "11111111-1111-1111-1111-111111111111"`, mais changer `"nom": "Durand"`.
- **Résultat attendu** : `3 INVALID_ARGUMENT`.

**Étape D — Chambre déjà prise sur nuits chevauchantes**
- Passer à `agence-b` (`x-agence-id = agence-b`, `x-agence-secret = secret-agence-b`), mettre un nouvel UUID dans `cle_idempotence` (`"22222222-2222-2222-2222-222222222222"`), et demander `"arrivee": 2027-06-11`, `"depart": 2027-06-14` sur `ch-102`.
- **Résultat attendu** : `9 FAILED_PRECONDITION`. *(Et un `Rechercher` sur `2027-06-11 → 2027-06-14` ne propose plus `ch-102`.)*

**Étape E — Authentification et autorisation (à capturer pour `releves/A3/`)**
- Sans métadonnées (ou avec `x-agence-secret = mauvais-secret`) sur `Rechercher` / `Reserver` → `16 UNAUTHENTICATED`.
- Avec `x-agence-id = agence-lecture`, `x-agence-secret = secret-agence-lecture` :
  - `Rechercher` → `0 OK` (lecture autorisée) ;
  - `Reserver` → `7 PERMISSION_DENIED` (agence connue, mais non autorisée à réserver).

**Étape F — Survie au redémarrage (persistance H2 fichier)**
1. Arrêter `hotel-1` (`Ctrl+C`) dans le Terminal 1.
2. Relancer `hotel-1` avec la même commande (`--spring.config.additional-location=file:config/hotel-1.yml`).
3. Rejouer l'**Étape B** (`agence-a`, `cle_idempotence = "11111111-..."`) → renvoie toujours la **même** `reference` ; rejouer l'**Étape D** → renvoie toujours `9 FAILED_PRECONDITION`.
