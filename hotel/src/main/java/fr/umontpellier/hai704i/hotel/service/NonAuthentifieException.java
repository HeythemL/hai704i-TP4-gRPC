package fr.umontpellier.hai704i.hotel.service;

/**
 * Signale l'absence d'identite ou un secret d'agence invalide (mappe vers UNAUTHENTICATED).
 */
public class NonAuthentifieException extends RuntimeException {
    public NonAuthentifieException(String message) {
        super(message);
    }
}
