package fr.umontpellier.hai704i.hotel.service;

/**
 * Signale une offre ou ressource introuvable (mappes vers NOT_FOUND).
 */
public class OffreIntrouvableException extends RuntimeException {
    public OffreIntrouvableException(String message) {
        super(message);
    }
}
