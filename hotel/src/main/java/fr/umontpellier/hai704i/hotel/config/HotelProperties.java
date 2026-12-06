package fr.umontpellier.hai704i.hotel.config;

import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Proprietes externes d'un hotel (identite, chambres, tarifs de base et latence simulee).
 * Permet de demarrer plusieurs hotels distincts sans recompiler.
 */
@ConfigurationProperties(prefix = "hotel")
public class HotelProperties {

    private String id = "hotel-1";
    private String nom = "Hotel Par Defaut";
    private int etoiles = 3;
    private String devise = "EUR";
    private long latenceArtificielleMs = 0;
    private AdresseProperties adresse = new AdresseProperties();
    private List<ChambreProperties> chambres = new ArrayList<>();
    private List<AgencePartenaireProperties> agences = new ArrayList<>();

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getNom() {
        return nom;
    }

    public void setNom(String nom) {
        this.nom = nom;
    }

    public int getEtoiles() {
        return etoiles;
    }

    public void setEtoiles(int etoiles) {
        this.etoiles = etoiles;
    }

    public String getDevise() {
        return devise;
    }

    public void setDevise(String devise) {
        this.devise = devise;
    }

    public long getLatenceArtificielleMs() {
        return latenceArtificielleMs;
    }

    public void setLatenceArtificielleMs(long latenceArtificielleMs) {
        this.latenceArtificielleMs = latenceArtificielleMs;
    }

    public AdresseProperties getAdresse() {
        return adresse;
    }

    public void setAdresse(AdresseProperties adresse) {
        this.adresse = adresse;
    }

    public List<ChambreProperties> getChambres() {
        return chambres;
    }

    public void setChambres(List<ChambreProperties> chambres) {
        this.chambres = chambres;
    }

    public List<AgencePartenaireProperties> getAgences() {
        return agences;
    }

    public void setAgences(List<AgencePartenaireProperties> agences) {
        this.agences = agences;
    }

    public static class AdresseProperties {
        private String pays = "France";
        private String ville = "Montpellier";
        private String rue = "Rue de la Republique";
        private String numero = "1";

        public String getPays() {
            return pays;
        }

        public void setPays(String pays) {
            this.pays = pays;
        }

        public String getVille() {
            return ville;
        }

        public void setVille(String ville) {
            this.ville = ville;
        }

        public String getRue() {
            return rue;
        }

        public void setRue(String rue) {
            this.rue = rue;
        }

        public String getNumero() {
            return numero;
        }

        public void setNumero(String numero) {
            this.numero = numero;
        }
    }

    public static class ChambreProperties {
        private String id;
        private String type;
        private int nbLits;
        private long prixBaseCentimes;
        private String photoChemin;
        private String photoTypeMedia = "image/png";

        public String getId() {
            return id;
        }

        public void setId(String id) {
            this.id = id;
        }

        public String getType() {
            return type;
        }

        public void setType(String type) {
            this.type = type;
        }

        public int getNbLits() {
            return nbLits;
        }

        public void setNbLits(int nbLits) {
            this.nbLits = nbLits;
        }

        public long getPrixBaseCentimes() {
            return prixBaseCentimes;
        }

        public void setPrixBaseCentimes(long prixBaseCentimes) {
            this.prixBaseCentimes = prixBaseCentimes;
        }

        public String getPhotoChemin() {
            return photoChemin;
        }

        public void setPhotoChemin(String photoChemin) {
            this.photoChemin = photoChemin;
        }

        public String getPhotoTypeMedia() {
            return photoTypeMedia;
        }

        public void setPhotoTypeMedia(String photoTypeMedia) {
            this.photoTypeMedia = photoTypeMedia;
        }
    }

    public static class AgencePartenaireProperties {
        private String id;
        private String secret;
        private int tarifPourcentage = 100;
        private boolean reservationAutorisee = true;

        public String getId() {
            return id;
        }

        public void setId(String id) {
            this.id = id;
        }

        public String getSecret() {
            return secret;
        }

        public void setSecret(String secret) {
            this.secret = secret;
        }

        public int getTarifPourcentage() {
            return tarifPourcentage;
        }

        public void setTarifPourcentage(int tarifPourcentage) {
            this.tarifPourcentage = tarifPourcentage;
        }

        public boolean isReservationAutorisee() {
            return reservationAutorisee;
        }

        public void setReservationAutorisee(boolean reservationAutorisee) {
            this.reservationAutorisee = reservationAutorisee;
        }
    }
}
