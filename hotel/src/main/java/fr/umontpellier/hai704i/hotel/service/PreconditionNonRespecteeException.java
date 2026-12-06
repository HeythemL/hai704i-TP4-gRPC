package fr.umontpellier.hai704i.hotel.service;

/**
 * Signale qu'une chambre existante ne peut pas satisfaire la demande dans son etat courant
 * (mappes vers FAILED_PRECONDITION).
 */
public class PreconditionNonRespecteeException extends RuntimeException {
    public PreconditionNonRespecteeException(String message) {
        super(message);
    }
}
