package fr.umontpellier.hai704i.hotel.service;

/**
 * Signale qu'une agence authentifiee n'est pas autorisee pour l'operation demandee
 * (mappe vers PERMISSION_DENIED).
 */
public class AccesRefuseException extends RuntimeException {
    public AccesRefuseException(String message) {
        super(message);
    }
}
