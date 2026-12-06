package fr.umontpellier.hai704i.hotel.service;

import fr.umontpellier.hai704i.hotel.persistence.ReservationEntity;
import fr.umontpellier.hai704i.hotel.persistence.ReservationRepository;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Execute l'enregistrement transactionnel d'une reservation et le controle
 * d'idempotence / de chevauchement en base H2.
 */
@Service
public class ReservationTransactionService {

    private final ReservationRepository reservationRepository;

    public ReservationTransactionService(ReservationRepository reservationRepository) {
        this.reservationRepository = reservationRepository;
    }

    @Transactional
    public ReservationEntity reserverOuRejouer(
            String agenceId,
            String cleIdempotence,
            String empreinte,
            String offreId,
            LocalDate arrivee,
            LocalDate depart,
            int nbPersonnes,
            String nom,
            String prenom,
            long prixTotalCentimes,
            String devise) {

        Optional<ReservationEntity> existante =
                reservationRepository.findByAgenceIdAndCleIdempotence(agenceId, cleIdempotence);
        if (existante.isPresent()) {
            ReservationEntity r = existante.get();
            if (!r.getEmpreinteRequete().equals(empreinte)) {
                throw new RequeteInvalideException(
                        "La cle d'idempotence '" + cleIdempotence
                                + "' a deja ete utilisee pour une demande differente.");
            }
            return r;
        }

        if (reservationRepository.existsChevauchement(offreId, arrivee, depart)) {
            throw new PreconditionNonRespecteeException(
                    "La chambre " + offreId + " est deja reservee sur les nuits demandees.");
        }

        String reference = "RES-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
        ReservationEntity nouvelle = new ReservationEntity(
                reference,
                agenceId,
                cleIdempotence,
                empreinte,
                offreId,
                arrivee,
                depart,
                nbPersonnes,
                nom,
                prenom,
                prixTotalCentimes,
                devise);
        return reservationRepository.saveAndFlush(nouvelle);
    }

    @Transactional(readOnly = true)
    public ReservationEntity relireApresConflit(String agenceId, String cleIdempotence, String empreinte) {
        ReservationEntity r = reservationRepository
                .findByAgenceIdAndCleIdempotence(agenceId, cleIdempotence)
                .orElseThrow(() -> new IllegalStateException(
                        "Conflit d'unicite sur la cle d'idempotence sans ligne retrouvee."));
        if (!r.getEmpreinteRequete().equals(empreinte)) {
            throw new RequeteInvalideException(
                    "La cle d'idempotence '" + cleIdempotence
                            + "' a deja ete utilisee pour une demande differente.");
        }
        return r;
    }
}
