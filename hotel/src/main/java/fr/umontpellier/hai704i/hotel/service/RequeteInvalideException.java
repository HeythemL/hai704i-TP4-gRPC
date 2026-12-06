package fr.umontpellier.hai704i.hotel.service;

/**
 * Signale des parametres d'appel invalides (mappes vers INVALID_ARGUMENT).
 */
public class RequeteInvalideException extends RuntimeException {
    public RequeteInvalideException(String message) {
        super(message);
    }
}
