package fr.umontpellier.hai704i.hotel.service;

import fr.umontpellier.hai704i.hotel.config.HotelProperties;
import fr.umontpellier.hai704i.hotel.config.HotelProperties.AgencePartenaireProperties;
import fr.umontpellier.hai704i.hotel.config.HotelProperties.ChambreProperties;
import fr.umontpellier.hai704i.hotel.persistence.ReservationEntity;
import fr.umontpellier.hai704i.hotel.persistence.ReservationRepository;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.OptionalLong;
import java.util.Set;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * Logique metier de l'hotel, independante du transport gRPC et des messages Protobuf.
 */
@Service
public class HotelMetierService {

    private final HotelProperties proprietes;
    private final ResourceLoader resourceLoader;
    private final ReservationRepository reservationRepository;
    private final ReservationTransactionService reservationTransactionService;

    public HotelMetierService(
            HotelProperties proprietes,
            ResourceLoader resourceLoader,
            ReservationRepository reservationRepository,
            ReservationTransactionService reservationTransactionService) {
        this.proprietes = proprietes;
        this.resourceLoader = resourceLoader;
        this.reservationRepository = reservationRepository;
        this.reservationTransactionService = reservationTransactionService;
    }

    public record OffreCalculee(String offreId, String typeChambre, int nbLits, long prixCentimes, String devise) {}

    public record PhotoChambre(byte[] contenu, String typeMedia) {}

    public record ConfirmationReservation(String reference, long prixTotalCentimes, String devise) {}

    public HotelProperties getInformationsHotel() {
        return proprietes;
    }

    public List<OffreCalculee> rechercher(
            String agenceId,
            String agenceSecret,
            LocalDate arrivee,
            LocalDate depart,
            int nbPersonnes,
            OptionalLong prixMaxCentimes) {
        AgencePartenaireProperties agence = authentifierAgence(agenceId, agenceSecret, false);
        appliquerLatenceArtificielle();
        long nbNuits = validerSejour(arrivee, depart, nbPersonnes);
        if (prixMaxCentimes.isPresent() && prixMaxCentimes.getAsLong() < 0) {
            throw new RequeteInvalideException("Le prix maximal ne peut pas etre negatif.");
        }

        Set<String> chambresOccupees = reservationRepository.findOffreIdsOccupes(arrivee, depart);

        return proprietes.getChambres().stream()
                .filter(chambre -> !chambresOccupees.contains(chambre.getId()))
                .filter(chambre -> chambre.getNbLits() >= nbPersonnes)
                .map(chambre -> calculerOffre(chambre, nbNuits, agence))
                .filter(offre -> prixMaxCentimes.isEmpty() || offre.prixCentimes() <= prixMaxCentimes.getAsLong())
                .toList();
    }

    public OffreCalculee consulterOffre(
            String agenceId,
            String agenceSecret,
            String offreId,
            LocalDate arrivee,
            LocalDate depart,
            int nbPersonnes) {
        AgencePartenaireProperties agence = authentifierAgence(agenceId, agenceSecret, false);
        appliquerLatenceArtificielle();
        if (offreId == null || offreId.isBlank()) {
            throw new RequeteInvalideException("L'identifiant de l'offre est obligatoire.");
        }
        long nbNuits = validerSejour(arrivee, depart, nbPersonnes);
        ChambreProperties chambre = trouverChambre(offreId);
        if (chambre.getNbLits() < nbPersonnes) {
            throw new PreconditionNonRespecteeException(
                    "La chambre " + offreId + " n'a que " + chambre.getNbLits()
                            + " lit(s) pour " + nbPersonnes + " personne(s).");
        }
        return calculerOffre(chambre, nbNuits, agence);
    }

    public PhotoChambre obtenirPhoto(String agenceId, String agenceSecret, String offreId) {
        authentifierAgence(agenceId, agenceSecret, false);
        appliquerLatenceArtificielle();
        if (offreId == null || offreId.isBlank()) {
            throw new RequeteInvalideException("L'identifiant de l'offre est obligatoire.");
        }
        ChambreProperties chambre = trouverChambre(offreId);
        String chemin = chambre.getPhotoChemin();
        if (chemin == null || chemin.isBlank()) {
            throw new OffreIntrouvableException("Aucune photo configuree pour l'offre : " + offreId);
        }

        Resource ressource = resourceLoader.getResource(chemin);
        if (!ressource.exists()) {
            throw new OffreIntrouvableException("Fichier photo introuvable pour l'offre : " + offreId);
        }
        try (InputStream flux = ressource.getInputStream()) {
            return new PhotoChambre(flux.readAllBytes(), chambre.getPhotoTypeMedia());
        } catch (IOException e) {
            throw new IllegalStateException("Impossible de lire la photo de l'offre " + offreId, e);
        }
    }

    public ConfirmationReservation reserver(
            String agenceId,
            String agenceSecret,
            String offreId,
            LocalDate arrivee,
            LocalDate depart,
            int nbPersonnes,
            String nomClient,
            String prenomClient,
            String cleIdempotence) {
        AgencePartenaireProperties agence = authentifierAgence(agenceId, agenceSecret, true);
        appliquerLatenceArtificielle();

        if (offreId == null || offreId.isBlank()) {
            throw new RequeteInvalideException("L'identifiant de l'offre est obligatoire.");
        }
        long nbNuits = validerSejour(arrivee, depart, nbPersonnes);
        if (nomClient == null || nomClient.isBlank() || prenomClient == null || prenomClient.isBlank()) {
            throw new RequeteInvalideException("Le nom et le prenom de la personne principale sont obligatoires.");
        }
        if (cleIdempotence == null || cleIdempotence.isBlank()) {
            throw new RequeteInvalideException("La cle d'idempotence est obligatoire.");
        }

        ChambreProperties chambre = trouverChambre(offreId);
        if (chambre.getNbLits() < nbPersonnes) {
            throw new PreconditionNonRespecteeException(
                    "La chambre " + offreId + " n'a que " + chambre.getNbLits()
                            + " lit(s) pour " + nbPersonnes + " personne(s).");
        }

        String nomNormalise = nomClient.trim();
        String prenomNormalise = prenomClient.trim();
        String empreinte = construireEmpreinte(
                offreId, arrivee, depart, nbPersonnes, nomNormalise, prenomNormalise);
        long prixTotalCentimes = calculerPrixPartenaire(chambre, nbNuits, agence);

        ReservationEntity reservation;
        try {
            reservation = reservationTransactionService.reserverOuRejouer(
                    agence.getId(),
                    cleIdempotence.trim(),
                    empreinte,
                    offreId,
                    arrivee,
                    depart,
                    nbPersonnes,
                    nomNormalise,
                    prenomNormalise,
                    prixTotalCentimes,
                    proprietes.getDevise());
        } catch (DataIntegrityViolationException conflitConcurrent) {
            // Deux appels simultanes avec la meme cle d'idempotence : le premier a commite, on relit sa ligne.
            reservation = reservationTransactionService.relireApresConflit(
                    agence.getId(), cleIdempotence.trim(), empreinte);
        }

        return new ConfirmationReservation(
                reservation.getReference(),
                reservation.getPrixTotalCentimes(),
                reservation.getDevise());
    }

    private AgencePartenaireProperties authentifierAgence(
            String agenceId,
            String agenceSecret,
            boolean necessiteReservation) {
        if (agenceId == null || agenceId.isBlank() || agenceSecret == null || agenceSecret.isBlank()) {
            throw new NonAuthentifieException("Metadonnees x-agence-id et x-agence-secret requises.");
        }
        AgencePartenaireProperties agence = proprietes.getAgences().stream()
                .filter(a -> agenceId.equals(a.getId()))
                .findFirst()
                .orElseThrow(() -> new NonAuthentifieException("Agence inconnue ou secret invalide."));

        if (agence.getSecret() == null
                || !MessageDigest.isEqual(
                        agence.getSecret().getBytes(StandardCharsets.UTF_8),
                        agenceSecret.getBytes(StandardCharsets.UTF_8))) {
            throw new NonAuthentifieException("Agence inconnue ou secret invalide.");
        }

        if (necessiteReservation && !agence.isReservationAutorisee()) {
            throw new AccesRefuseException(
                    "L'agence '" + agenceId + "' n'est pas autorisee a effectuer des reservations.");
        }
        return agence;
    }

    private ChambreProperties trouverChambre(String offreId) {
        return proprietes.getChambres().stream()
                .filter(c -> offreId.equals(c.getId()))
                .findFirst()
                .orElseThrow(() -> new OffreIntrouvableException("Offre inconnue : " + offreId));
    }

    private OffreCalculee calculerOffre(
            ChambreProperties chambre,
            long nbNuits,
            AgencePartenaireProperties agence) {
        long prixTotal = calculerPrixPartenaire(chambre, nbNuits, agence);
        return new OffreCalculee(
                chambre.getId(),
                chambre.getType(),
                chambre.getNbLits(),
                prixTotal,
                proprietes.getDevise());
    }

    private long calculerPrixPartenaire(
            ChambreProperties chambre,
            long nbNuits,
            AgencePartenaireProperties agence) {
        long prixBaseTotal = Math.multiplyExact(chambre.getPrixBaseCentimes(), nbNuits);
        return (Math.multiplyExact(prixBaseTotal, agence.getTarifPourcentage()) + 50L) / 100L;
    }

    private String construireEmpreinte(
            String offreId,
            LocalDate arrivee,
            LocalDate depart,
            int nbPersonnes,
            String nom,
            String prenom) {
        return offreId + "|" + arrivee + "|" + depart + "|" + nbPersonnes + "|" + nom + "|" + prenom;
    }

    private long validerSejour(LocalDate arrivee, LocalDate depart, int nbPersonnes) {
        if (arrivee == null || depart == null) {
            throw new RequeteInvalideException("Les dates d'arrivee et de depart sont obligatoires.");
        }
        if (arrivee.isBefore(LocalDate.now())) {
            throw new RequeteInvalideException("La date d'arrivee ne peut pas etre dans le passe.");
        }
        if (!depart.isAfter(arrivee)) {
            throw new RequeteInvalideException("La date de depart doit etre strictement posterieure a l'arrivee.");
        }
        if (nbPersonnes <= 0) {
            throw new RequeteInvalideException("Le nombre de personnes doit etre au moins egal a 1.");
        }
        return ChronoUnit.DAYS.between(arrivee, depart);
    }

    /**
     * Simule un hotel lent lorsqu'une latence est configuree (utilise a l'etape A4).
     */
    private void appliquerLatenceArtificielle() {
        long delai = proprietes.getLatenceArtificielleMs();
        if (delai <= 0) {
            return;
        }
        try {
            Thread.sleep(delai);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
