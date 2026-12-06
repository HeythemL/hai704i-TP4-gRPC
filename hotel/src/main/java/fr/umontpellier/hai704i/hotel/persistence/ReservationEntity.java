package fr.umontpellier.hai704i.hotel.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDate;

/**
 * Reservation persistee en base H2 avec sa cle d'idempotence et l'empreinte de la requete.
 */
@Entity
@Table(
        name = "reservations",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_agence_cle_idempotence",
                columnNames = {"agence_id", "cle_idempotence"}))
public class ReservationEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "reference", nullable = false, unique = true, length = 64)
    private String reference;

    @Column(name = "agence_id", nullable = false, length = 128)
    private String agenceId;

    @Column(name = "cle_idempotence", nullable = false, length = 128)
    private String cleIdempotence;

    @Column(name = "empreinte_requete", nullable = false, length = 512)
    private String empreinteRequete;

    @Column(name = "offre_id", nullable = false, length = 64)
    private String offreId;

    @Column(name = "date_arrivee", nullable = false)
    private LocalDate dateArrivee;

    @Column(name = "date_depart", nullable = false)
    private LocalDate dateDepart;

    @Column(name = "nb_personnes", nullable = false)
    private int nbPersonnes;

    @Column(name = "client_nom", nullable = false, length = 128)
    private String clientNom;

    @Column(name = "client_prenom", nullable = false, length = 128)
    private String clientPrenom;

    @Column(name = "prix_total_centimes", nullable = false)
    private long prixTotalCentimes;

    @Column(name = "devise", nullable = false, length = 16)
    private String devise;

    protected ReservationEntity() {}

    public ReservationEntity(
            String reference,
            String agenceId,
            String cleIdempotence,
            String empreinteRequete,
            String offreId,
            LocalDate dateArrivee,
            LocalDate dateDepart,
            int nbPersonnes,
            String clientNom,
            String clientPrenom,
            long prixTotalCentimes,
            String devise) {
        this.reference = reference;
        this.agenceId = agenceId;
        this.cleIdempotence = cleIdempotence;
        this.empreinteRequete = empreinteRequete;
        this.offreId = offreId;
        this.dateArrivee = dateArrivee;
        this.dateDepart = dateDepart;
        this.nbPersonnes = nbPersonnes;
        this.clientNom = clientNom;
        this.clientPrenom = clientPrenom;
        this.prixTotalCentimes = prixTotalCentimes;
        this.devise = devise;
    }

    public Long getId() {
        return id;
    }

    public String getReference() {
        return reference;
    }

    public String getAgenceId() {
        return agenceId;
    }

    public String getCleIdempotence() {
        return cleIdempotence;
    }

    public String getEmpreinteRequete() {
        return empreinteRequete;
    }

    public String getOffreId() {
        return offreId;
    }

    public LocalDate getDateArrivee() {
        return dateArrivee;
    }

    public LocalDate getDateDepart() {
        return dateDepart;
    }

    public int getNbPersonnes() {
        return nbPersonnes;
    }

    public String getClientNom() {
        return clientNom;
    }

    public String getClientPrenom() {
        return clientPrenom;
    }

    public long getPrixTotalCentimes() {
        return prixTotalCentimes;
    }

    public String getDevise() {
        return devise;
    }
}
