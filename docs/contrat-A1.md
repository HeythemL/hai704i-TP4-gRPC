# Étape A1 — Contrat du service Hôtel (`hotel.proto`)

> Document figé à l'issue de l'étape A1 (avant toute implémentation Java).  
> Fichier source du contrat : [`contrat-hotel/src/main/proto/hotel.proto`](../contrat-hotel/src/main/proto/hotel.proto)

---

## A1.1 — Le fichier `.proto`

### 1. Paquet Protobuf et paquet Java engendré

| Élément | Valeur | Rôle |
|---|---|---|
| Paquet Protobuf | `package hai704i.hotel.v1;` | Identifie le contrat **sur le fil** (ex. `/hai704i.hotel.v1.HotelService/Rechercher`), évite les collisions entre services et porte la version majeure (`v1`) pour permettre une cohabitation `v1`/`v2` en cas d'évolution cassante. |
| Paquet Java | `option java_package = "fr.umontpellier.hai704i.hotel.contrat";` | Contrôle uniquement l'emplacement des classes Java engendrées par `protoc` (séparées du code métier serveur/client). Ne change rien sur le réseau. |
| Fichiers multiples | `option java_multiple_files = true;` | Génère une classe Java par message et par service au lieu d'une unique classe englobante, pour plus de lisibilité. |

### 2. Service, méthodes et mode de communication

Un seul service `HotelService` expose quatre RPC **unaires** :

| Méthode | Rôle | Mode | Justification du mode |
|---|---|---|---|
| `Rechercher` | Recherche les offres disponibles pour un séjour et un prix maximal optionnel. | Unaire (`1 req → 1 rep`) | Un hôtel interroge sa propre base locale H2 et renvoie un ensemble borné de chambres disponibles en un seul aller-retour. Le flux serveur sera pertinent au niveau *agence* (A5) qui agrège plusieurs hôtels hétérogènes. |
| `ConsulterOffre` | Retourne le détail et le tarif d'une offre précise pour un séjour donné. | Unaire (`1 req → 1 rep`) | Lecture ponctuelle identifiée par `(offre_id, sejour)`. |
| `ObtenirPhoto` | Retourne l'image binaire d'une chambre et son type MIME. | Unaire (`1 req → 1 rep`) | Séparée de `Rechercher` pour ne pas alourdir la recherche avec des images inutilisées ; une photo d'hôtel reste sous la limite par défaut de 4 Mio de gRPC (un flux serveur serait utile seulement pour de très gros fichiers). |
| `Reserver` | Effectue (ou rejoue de manière idempotente) une réservation. | Unaire (`1 req → 1 rep`) | Opération atomique : une demande de réservation produit exactement une confirmation (référence) ou un refus typé. |

### 3. Messages dédiés par méthode

Chaque méthode possède ses propres messages `<Methode>Requete` et `<Methode>Reponse` (`RechercherRequete`/`RechercherReponse`, `ConsulterOffreRequete`/`ConsulterOffreReponse`, `ObtenirPhotoRequete`/`ObtenirPhotoReponse`, `ReserverRequete`/`ReserverReponse`).

**Pourquoi ne pas réutiliser un même message partout ?**
- Faire évoluer les paramètres ou le retour d'une RPC (par exemple ajouter un filtre à `RechercherRequete` ou un champ à `ReserverReponse`) n'impacte ni le contrat ni le code des autres méthodes.
- Même lorsque deux méthodes prennent aujourd'hui des données proches (`ConsulterOffreRequete` et `ObtenirPhotoRequete`), séparer leurs types évite un couplage accidentel lors des évolutions futures.

### 4. Inventaire des messages, types, numéros de champ et présence

#### Types valeur partagés

| Message | Champ | Type | N° | Présence explicite (`optional`) | Justification |
|---|---|---|---|---|---|
| `Date` | `annee` | `int32` | 1 | Non (validé > 0 côté serveur) | Voir justification « Date ». |
| `Date` | `mois` | `int32` | 2 | Non (validé 1..12) | Voir justification « Date ». |
| `Date` | `jour` | `int32` | 3 | Non (validé selon mois/année) | Voir justification « Date ». |
| `Sejour` | `arrivee` | `Date` | 1 | Oui (intrinsèque aux sous-messages proto3) | Obligatoire fonctionnellement (`hasArrivee()`). |
| `Sejour` | `depart` | `Date` | 2 | Oui (intrinsèque aux sous-messages proto3) | Obligatoire fonctionnellement (`hasDepart()`). |
| `Sejour` | `nb_personnes` | `int32` | 3 | Non (validé `>= 1`) | Une valeur `0` (défaut proto3) est invalide de toute façon. |
| `Prix` | `centimes` | `int64` | 1 | Non | Voir justification « Prix ». |
| `Prix` | `devise` | `string` | 2 | Non (validé non vide, ex. `"EUR"`) | Indique explicitement la monnaie du montant en centimes. |
| `Adresse` | `pays` | `string` | 1 | Non | Composant d'adresse postale de l'hôtel. |
| `Adresse` | `ville` | `string` | 2 | Non | Composant d'adresse postale de l'hôtel. |
| `Adresse` | `rue` | `string` | 3 | Non | Composant d'adresse postale de l'hôtel. |
| `Adresse` | `numero` | `string` | 4 | Non | `string` (et non `int32`) pour accepter `"12 bis"`, `"4B"`, etc. |
| `InfoHotel` | `hotel_id` | `string` | 1 | Non | Identifiant stable de l'hôtel. |
| `InfoHotel` | `nom` | `string` | 2 | Non | Nom commercial de l'hôtel. |
| `InfoHotel` | `adresse` | `Adresse` | 3 | Oui (sous-message proto3) | Adresse structurée. |
| `InfoHotel` | `etoiles` | `int32` | 4 | Non | Catégorie (1 à 5 étoiles). |
| `Offre` | `offre_id` | `string` | 1 | Non | Identifiant sans état de l'offre (référençant la chambre). |
| `Offre` | `type_chambre` | `string` | 2 | Non | Ex. `"Simple"`, `"Double"`, `"Suite"`. |
| `Offre` | `nb_lits` | `int32` | 3 | Non | Capacité en nombre de lits / personnes. |
| `Offre` | `prix_sejour` | `Prix` | 4 | Oui (sous-message proto3) | Prix total du séjour déjà calculé au tarif partenaire. |
| `Personne` | `nom` | `string` | 1 | Non (validé non vide) | Nom de la personne principale de la réservation. |
| `Personne` | `prenom` | `string` | 2 | Non (validé non vide) | Prénom de la personne principale de la réservation. |

#### Messages de requête et de réponse

| Message | Champ | Type | N° | Présence explicite (`optional`) | Justification |
|---|---|---|---|---|---|
| `RechercherRequete` | `sejour` | `Sejour` | 1 | Oui (sous-message proto3) | Obligatoire (`hasSejour()`). |
| `RechercherRequete` | `prix_max_centimes` | `optional int64` | 2 | **Oui (`optional`)** | En proto3, un `int64` sans `optional` vaut `0` par défaut : impossible de distinguer « pas de plafond » de « plafond = 0 centime ». |
| `RechercherReponse` | `hotel` | `InfoHotel` | 1 | Oui (sous-message proto3) | Identité et catégorie de l'hôtel, même si `offres` est vide. |
| `RechercherReponse` | `offres` | `repeated Offre` | 2 | Non (`repeated`) | Liste vide = aucune chambre correspondante (cas normal `OK`). |
| `ConsulterOffreRequete` | `offre_id` | `string` | 1 | Non (validé non vide) | Identifiant de la chambre/offre consultée. |
| `ConsulterOffreRequete` | `sejour` | `Sejour` | 2 | Oui (sous-message proto3) | Nécessaire pour recalculer le prix partenaire et vérifier la disponibilité (modèle sans état). |
| `ConsulterOffreReponse` | `hotel` | `InfoHotel` | 1 | Oui (sous-message proto3) | Informations de l'hôtel associées à l'offre. |
| `ConsulterOffreReponse` | `offre` | `Offre` | 2 | Oui (sous-message proto3) | Détail et prix de l'offre consultée. |
| `ObtenirPhotoRequete` | `offre_id` | `string` | 1 | Non (validé non vide) | Identifiant de l'offre/chambre dont on veut la photo. |
| `ObtenirPhotoReponse` | `contenu` | `bytes` | 1 | Non | Charge utile binaire brute de l'image. |
| `ObtenirPhotoReponse` | `type_media` | `string` | 2 | Non | Type MIME (ex. `"image/jpeg"`, `"image/png"`) permettant au client de nommer/ouvrir le fichier correctement. |
| `ReserverRequete` | `offre_id` | `string` | 1 | Non (validé non vide) | Offre/chambre ciblée. |
| `ReserverRequete` | `sejour` | `Sejour` | 2 | Oui (sous-message proto3) | Dates d'arrivée/départ et nombre de personnes. |
| `ReserverRequete` | `personne_principale` | `Personne` | 3 | Oui (sous-message proto3) | Identité du client principal (nom, prénom). |
| `ReserverRequete` | `cle_idempotence` | `string` | 4 | Non (validé non vide) | UUID généré par l'appelant initial pour permettre un rejeu sans doublon. |
| `ReserverReponse` | `reference` | `string` | 1 | Non | Référence unique de la réservation créée (ou retrouvée par rejeu). |
| `ReserverReponse` | `prix_total` | `Prix` | 2 | Oui (sous-message proto3) | Montant total confirmé au tarif partenaire. |

#### Justifications particulières

1. **Représentation d'un prix (`Prix = int64 centimes + string devise`)** :  
   Les types flottants (`float`, `double`) en binaire IEEE 754 ne représentent pas exactement les fractions décimales comme `0.10`, ce qui provoque des erreurs d'arrondi incompatibles avec des montants monétaires. Utiliser un entier `int64` exprimé en centimes garantit une arithmétique exacte, et associer explicitement `devise` évite toute ambiguïté d'unité.
2. **Représentation d'une date (`Date = int32 annee, int32 mois, int32 jour`)** :  
   Une nuitée d'hôtel dépend d'une **date calendaire locale** (sans heure ni fuseau horaire). `google.protobuf.Timestamp` modélise un instant UTC précis : un décalage de fuseau horaire peut faire basculer une date au jour précédent ou suivant. Par rapport à une chaîne ISO-8601 (`"2027-03-14"`), un message structuré `Date` impose un typage fort au niveau du contrat Protobuf tout en restant trivial à valider en `java.time.LocalDate` côté serveur.
3. **Représentation d'un séjour (`Sejour`) et `offre_id` sans état** :  
   `Sejour` regroupe `arrivee`, `depart` et `nb_personnes`, ce qui évite de répéter ces trois champs à l'identique dans `RechercherRequete`, `ConsulterOffreRequete` et `ReserverRequete`.  
   Le choix **sans état** consiste à faire de `offre_id` un identifiant stable de la chambre au sein de l'hôtel et à renvoyer `Sejour` lors de `ConsulterOffre` et `Reserver`. Contrairement à une offre stockée temporairement avec durée de vie (TTL), l'hôtel n'a aucun état transitoire d'offre à gérer ni à nettoyer, et les appels restent valides même après un redémarrage du serveur.
4. **Représentation d'une photo (`ObtenirPhotoReponse = bytes contenu + string type_media`)** :  
   Transporter l'image en `bytes` évite le surcoût d'environ +33 % et la perte de sémantique binaire d'un encodage base64 dans un `string`. Si Postman affiche ce champ en base64 dans son interface, c'est uniquement parce que la représentation JSON utilisée par l'éditeur ne possède pas de type binaire natif ; sur le fil HTTP/2, Protobuf transmet bien les octets bruts. Séparer `ObtenirPhoto` de `Rechercher` maintient des réponses de recherche légères ; le client sait ainsi quel format écrire sur disque grâce à `type_media`. (Contrainte connue : taille inférieure à 4 Mio par défaut en gRPC.)

### 5. Ce qui ne circule pas dans les messages (et pourquoi)

- **Prix de base par nuit de la chambre** : donnée interne confidentielle de l'hôtel ; seul le prix final calculé avec le pourcentage partenaire de l'agence appelante sort du serveur.
- **Identifiant et secret de l'agence** : relèvent de l'authentification transversale, pas du métier d'une méthode ; ils voyagent en métadonnées.
- **Clés primaires internes de la base JPA/H2** : découplage strict entre modèle de persistance et contrat réseau.
- **Données de paiement** : explicitement exclues du domaine.

---

## A1.2 — Ce que le contrat ne dit pas

### 1. Métadonnées gRPC

| Clé (ASCII minuscule) | Contenu | Pourquoi en métadonnées plutôt que dans les messages ? |
|---|---|---|
| `x-agence-id` | Identifiant de l'agence partenaire | L'identité de l'appelant est une information transversale commune à tous les RPC ; la placer en en-tête permet à un `ServerInterceptor` de l'extraire/valider sans polluer chaque message métier. |
| `x-agence-secret` | Secret partagé de l'agence | Un secret d'authentification ne fait pas partie des données du domaine ; le garder hors des messages facilite son contrôle centralisé et évite de le mélanger aux journaux métier. |

> **Remarque sécurité :** sans TLS (étape D), les métadonnées HTTP/2 circulent en clair sur le réseau. Ce point est assumé pour la partie A et documenté comme limite nécessitant TLS en production.

### 2. Tableau des statuts gRPC (`Situation → Statut → Justification → Action client`)

| Situation | Statut gRPC | Pourquoi pas le statut voisin ? | Action attendue du client |
|---|---|---|---|
| Métadonnées absentes, agence inconnue ou secret invalide | `UNAUTHENTICATED` | Pas `PERMISSION_DENIED` : l'appelant n'est pas authentifié (« qui êtes-vous ? »). | Ne pas réessayer ; incident de configuration. |
| Agence connue mais non autorisée pour cette opération (ex. partenaire lecture seule sur `Reserver`, ou agence désactivée) | `PERMISSION_DENIED` | L'identité est vérifiée, mais les droits sont refusés (« je vous connais, mais non »). | Ne pas réessayer ; erreur métier/droits. |
| Requête mal formée : `arrivee` ou `depart` invalide, `depart <= arrivee`, date passée, `nb_personnes <= 0`, champ obligatoire manquant, ou `cle_idempotence` réutilisée avec un contenu différent | `INVALID_ARGUMENT` | Erreur dans les paramètres envoyés par le client (quelle que soit l'état courant du serveur). | Corriger la demande ; ne pas réessayer telle quelle. |
| `offre_id` inexistant dans l'hôtel (ou chambre sans photo sur `ObtenirPhoto`) | `NOT_FOUND` | La ressource demandée n'existe pas. | Informer l'utilisateur que l'offre n'existe plus/pas. |
| Chambre déjà réservée sur des nuits qui se chevauchent, ou `nb_personnes` supérieur à la capacité (`nb_lits`) de la chambre | `FAILED_PRECONDITION` | Pas `ALREADY_EXISTS` (la *réservation* demandée n'existe pas encore, c'est l'état de disponibilité/capacité de la *chambre* qui empêche l'action) ; pas `ABORTED` (conflit durable sur les dates, inutile de réessayer automatiquement) ; pas `INVALID_ARGUMENT` (`nb_personnes = 4` est valide en soi, incompatible seulement avec l'état d'une chambre à 2 lits). | Proposer une autre chambre ou d'autres dates ; ne pas réessayer sur cette offre. |
| Recherche ne trouvant aucune chambre disponible | `OK` (liste `offres` vide) | Une absence de résultat est une réponse nominale, pas une erreur. | Afficher « aucune offre disponible ». |
| Hôtel arrêté ou injoignable sur le réseau | `UNAVAILABLE` *(transport)* | L'infrastructure réseau/processus ne répond pas. | Nommer l'hôtel indisponible ; lectures réessayables ultérieurement. |
| Hôtel trop lent : la deadline du client expire | `DEADLINE_EXCEEDED` | Le temps maximal accordé par le client est dépassé (différent d'un serveur arrêté `UNAVAILABLE`). | Nommer l'hôtel trop lent ; pour `Reserver`, possibilité de rejouer avec la **même** `cle_idempotence`. |
| Le client annule explicitement l'appel en cours | `CANCELLED` | Interruption initiée par l'appelant. | Cesser le traitement côté serveur et ne pas envoyer de résultat. |
| Erreur interne inattendue côté serveur | `INTERNAL` | Ne jamais laisser une exception Java brute fuiter vers le client sous le statut `UNKNOWN`. | Journaliser l'incident et informer l'utilisateur d'une panne interne. |

### 3. Rejeu d'une réservation sans doublon (idempotence)

En cas d'expiration de délai (`DEADLINE_EXCEEDED`) ou de coupure réseau après envoi de `Reserver`, le client ignore si l'hôtel a déjà validé la réservation. Pour rendre le rejeu sûr :

1. **Côté appelant initial (comparateur) :** génération d'un UUID `cle_idempotence` unique par intention de réservation, conservé identique lors de tout réessai de cette même intention. L'agence transmet cette clé **inchangée** à l'hôtel.
2. **Côté hôtel (persistance + transaction) :**
   - Chaque réservation persistée en H2 stocke `(agence_id, cle_idempotence)` sous une **contrainte d'unicité** en base de données, ainsi qu'une **empreinte canonique** de la requête (`offre_id`, `arrivee`, `depart`, `nb_personnes`, `nom`, `prenom`).
   - L'exécution de `Reserver` se déroule dans une méthode `@Transactional` :
     1. Recherche d'une réservation existante pour `(agence_id, cle_idempotence)`.
     2. Si elle existe et que l'empreinte correspond : retourner immédiatement la même `reference` et le même `prix_total` sans créer de seconde réservation.
     3. Si elle existe avec une empreinte différente : rejeter avec `INVALID_ARGUMENT` (réutilisation fautive d'une clé pour une autre demande).
     4. Sinon, vérifier qu'aucune réservation existante de la chambre ne chevauche `[arrivee, depart)` (`existante.arrivee < nouvelle.depart && existante.depart > nouvelle.arrivee`) → sinon `FAILED_PRECONDITION`.
     5. Insérer la réservation et la clé, puis retourner la référence générée.
   - En cas de deux appels simultanés portant la même clé, la contrainte d'unicité garantit qu'une seule insertion peut réussir.
