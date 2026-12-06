# HAI704I · TP4 — Services gRPC (Hôtels, Agences, Comparateur)

Guide technique de l'avancement actuel du projet (**étapes A1 et A2 complètes**) : architecture des modules, construction Maven, lancement de plusieurs hôtels et scénarios de test complets dans **Postman**.

---

## 1. État d'avancement

| Étape | Statut | Contenu réalisé |
|---|---|---|
| **A1** | Fait | Contrat [`contrat-hotel/src/main/proto/hotel.proto`](contrat-hotel/src/main/proto/hotel.proto) + document de conception figé [`docs/contrat-A1.md`](docs/contrat-A1.md) (types, métadonnées, statuts gRPC, idempotence). |
| **A2** | Fait | Squelette multi-modules (`pom.xml` racine + `contrat-hotel` + `hotel`), serveur Spring Boot gRPC configurable par YAML, réflexion activée, `Rechercher`, `ConsulterOffre`, `ObtenirPhoto`, latence configurable, tests in-process. |
| **A3** | À venir | Authentification par métadonnées (`x-agence-id`, `x-agence-secret`), tarifs partenaires, `Reserver` idempotent, persistance JPA/H2 en fichier. |
| **A4–A7** | À venir | Client agence avec défaillance partielle, serveur agence en flux (`contrat-agence`, `agence`), CLI `comparateur`, évolution compatible de contrat. |

---

## 2. Environnement et versions

- **JDK** : Java 17 minimum (compilé avec `<release>17</release>`, testé sur JDK `27.0.1`).
- **Maven** : testé avec Apache Maven `3.10.0`.
- **gRPC / Protobuf** : `grpc-java` `1.84.1`, `protobuf-java` `4.36.2`, `io.github.ascopes:protobuf-maven-plugin` `5.1.12` (option `@generated=omit`).
- **Serveur Hôtel** : Spring Boot `4.1.3` (`spring-boot-starter-grpc-server`, `spring-boot-starter-data-jpa`, `h2` en mémoire par défaut à l'étape A2).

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
│       │   ├── config/HotelProperties.java
│       │   ├── service/HotelMetierService.java (+ exceptions métier)
│       │   └── grpc/HotelGrpcService.java
│       ├── main/resources/
│       │   ├── application.yml       # Port 50051 par défaut, réflexion activée
│       │   └── photos/               # chambre-simple.png, chambre-double.png, suite.png
│       └── test/java/fr/umontpellier/hai704i/hotel/
│           ├── HotelApplicationTests.java
│           └── HotelGrpcServiceTest.java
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
2. Compile `hotel` et exécute les 7 tests JUnit (`HotelApplicationTests` + 6 tests gRPC *in-process* dans `HotelGrpcServiceTest`, sans ouvrir de port réseau).
3. Empaquette le JAR exécutable `hotel\target\hotel-0.0.1-SNAPSHOT.jar`.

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

### Données configurées

| Fichier | Port | `hotel.id` | Chambres (`offre_id` / type / lits / prix base par nuit) |
|---|---|---|---|
| `config/hotel-1.yml` | `50051` | `hotel-palace` | `ch-101` (Simple, 1 lit, `8000` cts) · `ch-102` (Double, 2 lits, `12000` cts) · `ch-201` (Suite, 4 lits, `24000` cts) |
| `config/hotel-2.yml` | `50052` | `hotel-soleil` | `ch-101` (Double Confort, 2 lits, `9500` cts) · `ch-102` (Familiale, 3 lits, `14500` cts) |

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

- **État actuel (étape A2)** : l'authentification des agences n'est pas encore activée (elle fait l'objet de l'étape **A3**). Aucune métadonnée n'est requise dans l'onglet **Metadata** de Postman pour `Rechercher`, `ConsulterOffre` et `ObtenirPhoto`, et les prix retournés correspondent à 100 % du prix de base configuré.
- **Préparation pour l'étape A3** : dès que l'intercepteur d'authentification sera en place, chaque appel devra renseigner dans l'onglet **Metadata** de la requête gRPC (clés ASCII en minuscules) :
  - `x-agence-id` : identifiant de l'agence partenaire (ex. `agence-a`)
  - `x-agence-secret` : secret partagé configuré côté hôtel
  L'absence de ces métadonnées ou un secret erroné produira `UNAUTHENTICATED`.

---

### 6.3. Scénarios et messages JSON à envoyer dans Postman

> **Important :** les dates d'arrivée doivent être supérieures ou égales à la date du jour, avec `depart > arrivee` (les exemples ci-dessous utilisent `2027-06-10` → `2027-06-13`, soit 3 nuits).

#### 1) `Rechercher` — Cas nominal (`localhost:50051`)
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
- **Réponse attendue (sur `50051`)** : `hotel-palace` et 2 offres : `ch-102` (`36000` centimes = 3 × 12000) et `ch-201` (`72000` centimes = 3 × 24000). `ch-101` (1 lit) est exclue.

#### 2) `Rechercher` — Avec plafond `prix_max_centimes` (`localhost:50051`)
```json
{
  "sejour": {
    "arrivee": { "annee": 2027, "mois": 6, "jour": 10 },
    "depart":  { "annee": 2027, "mois": 6, "jour": 13 },
    "nb_personnes": 2
  },
  "prix_max_centimes": 40000
}
```
- **Statut attendu** : `0 OK`
- **Réponse attendue** : uniquement `ch-102` (`36000` centimes).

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
- **Statut attendu** : `0 OK` (`Double`, `36000` centimes).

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

#### 9) `Reserver` — État à l'étape A2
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
- **Statut attendu actuellement (fin A2)** : `12 UNIMPLEMENTED` (*« La reservation sera implementee a l'etape A3. »*).
- **À partir de l'étape A3** : cet appel (accompagné des métadonnées `x-agence-id` et `x-agence-secret`) retournera `0 OK` avec `reference` et `prix_total` calculé au tarif partenaire, et un second appel identique retournera la **même** référence sans doublon.
