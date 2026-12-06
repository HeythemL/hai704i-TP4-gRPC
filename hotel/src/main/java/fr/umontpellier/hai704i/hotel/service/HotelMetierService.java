package fr.umontpellier.hai704i.hotel.service;

import fr.umontpellier.hai704i.hotel.config.HotelProperties;
import fr.umontpellier.hai704i.hotel.config.HotelProperties.ChambreProperties;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.OptionalLong;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Service;

/**
 * Logique metier de l'hotel, independante du transport gRPC et des messages Protobuf.
 */
@Service
public class HotelMetierService {

    private final HotelProperties proprietes;
    private final ResourceLoader resourceLoader;

    public HotelMetierService(HotelProperties proprietes, ResourceLoader resourceLoader) {
        this.proprietes = proprietes;
        this.resourceLoader = resourceLoader;
    }

    public record OffreCalculee(String offreId, String typeChambre, int nbLits, long prixCentimes, String devise) {}

    public record PhotoChambre(byte[] contenu, String typeMedia) {}

    public HotelProperties getInformationsHotel() {
        return proprietes;
    }

    public List<OffreCalculee> rechercher(
            LocalDate arrivee,
            LocalDate depart,
            int nbPersonnes,
            OptionalLong prixMaxCentimes) {
        appliquerLatenceArtificielle();
        long nbNuits = validerSejour(arrivee, depart, nbPersonnes);
        if (prixMaxCentimes.isPresent() && prixMaxCentimes.getAsLong() < 0) {
            throw new RequeteInvalideException("Le prix maximal ne peut pas etre negatif.");
        }

        // En A2 (avant les tarifs partenaires d'A3), le tarif vaut 100% du prix de base.
        return proprietes.getChambres().stream()
                .filter(chambre -> chambre.getNbLits() >= nbPersonnes)
                .map(chambre -> calculerOffre(chambre, nbNuits))
                .filter(offre -> prixMaxCentimes.isEmpty() || offre.prixCentimes() <= prixMaxCentimes.getAsLong())
                .toList();
    }

    public OffreCalculee consulterOffre(String offreId, LocalDate arrivee, LocalDate depart, int nbPersonnes) {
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
        return calculerOffre(chambre, nbNuits);
    }

    public PhotoChambre obtenirPhoto(String offreId) {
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

    private ChambreProperties trouverChambre(String offreId) {
        return proprietes.getChambres().stream()
                .filter(c -> offreId.equals(c.getId()))
                .findFirst()
                .orElseThrow(() -> new OffreIntrouvableException("Offre inconnue : " + offreId));
    }

    private OffreCalculee calculerOffre(ChambreProperties chambre, long nbNuits) {
        long prixTotal = Math.multiplyExact(chambre.getPrixBaseCentimes(), nbNuits);
        return new OffreCalculee(
                chambre.getId(),
                chambre.getType(),
                chambre.getNbLits(),
                prixTotal,
                proprietes.getDevise());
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
