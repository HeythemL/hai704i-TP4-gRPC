package fr.umontpellier.hai704i.hotel.grpc;

import com.google.protobuf.ByteString;
import fr.umontpellier.hai704i.hotel.config.HotelProperties;
import fr.umontpellier.hai704i.hotel.contrat.Adresse;
import fr.umontpellier.hai704i.hotel.contrat.ConsulterOffreReponse;
import fr.umontpellier.hai704i.hotel.contrat.ConsulterOffreRequete;
import fr.umontpellier.hai704i.hotel.contrat.Date;
import fr.umontpellier.hai704i.hotel.contrat.HotelServiceGrpc;
import fr.umontpellier.hai704i.hotel.contrat.InfoHotel;
import fr.umontpellier.hai704i.hotel.contrat.ObtenirPhotoReponse;
import fr.umontpellier.hai704i.hotel.contrat.ObtenirPhotoRequete;
import fr.umontpellier.hai704i.hotel.contrat.Offre;
import fr.umontpellier.hai704i.hotel.contrat.Prix;
import fr.umontpellier.hai704i.hotel.contrat.RechercherReponse;
import fr.umontpellier.hai704i.hotel.contrat.RechercherRequete;
import fr.umontpellier.hai704i.hotel.contrat.ReserverReponse;
import fr.umontpellier.hai704i.hotel.contrat.ReserverRequete;
import fr.umontpellier.hai704i.hotel.contrat.Sejour;
import fr.umontpellier.hai704i.hotel.service.HotelMetierService;
import fr.umontpellier.hai704i.hotel.service.HotelMetierService.OffreCalculee;
import fr.umontpellier.hai704i.hotel.service.HotelMetierService.PhotoChambre;
import fr.umontpellier.hai704i.hotel.service.OffreIntrouvableException;
import fr.umontpellier.hai704i.hotel.service.PreconditionNonRespecteeException;
import fr.umontpellier.hai704i.hotel.service.RequeteInvalideException;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.List;
import java.util.OptionalLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.grpc.server.service.GrpcService;

/**
 * Facade gRPC du service HotelService.
 * Traduit entre les messages Protobuf / statuts gRPC et la couche metier.
 */
@GrpcService
public class HotelGrpcService extends HotelServiceGrpc.HotelServiceImplBase {

    private static final Logger log = LoggerFactory.getLogger(HotelGrpcService.class);

    private final HotelMetierService metier;

    public HotelGrpcService(HotelMetierService metier) {
        this.metier = metier;
    }

    @Override
    public void rechercher(RechercherRequete requete, StreamObserver<RechercherReponse> reponse) {
        try {
            Sejour sejour = extraireSejour(requete.hasSejour(), requete.getSejour());
            LocalDate arrivee = convertirDate(sejour.hasArrivee(), sejour.getArrivee(), "arrivee");
            LocalDate depart = convertirDate(sejour.hasDepart(), sejour.getDepart(), "depart");
            OptionalLong prixMax = requete.hasPrixMaxCentimes()
                    ? OptionalLong.of(requete.getPrixMaxCentimes())
                    : OptionalLong.empty();

            List<OffreCalculee> offres = metier.rechercher(arrivee, depart, sejour.getNbPersonnes(), prixMax);

            RechercherReponse.Builder builder = RechercherReponse.newBuilder()
                    .setHotel(construireInfoHotel());
            for (OffreCalculee offre : offres) {
                builder.addOffres(construireOffre(offre));
            }
            reponse.onNext(builder.build());
            reponse.onCompleted();
        } catch (RuntimeException e) {
            terminerEnErreur(reponse, e);
        }
    }

    @Override
    public void consulterOffre(ConsulterOffreRequete requete, StreamObserver<ConsulterOffreReponse> reponse) {
        try {
            Sejour sejour = extraireSejour(requete.hasSejour(), requete.getSejour());
            LocalDate arrivee = convertirDate(sejour.hasArrivee(), sejour.getArrivee(), "arrivee");
            LocalDate depart = convertirDate(sejour.hasDepart(), sejour.getDepart(), "depart");

            OffreCalculee offre = metier.consulterOffre(
                    requete.getOffreId(), arrivee, depart, sejour.getNbPersonnes());

            ConsulterOffreReponse resultat = ConsulterOffreReponse.newBuilder()
                    .setHotel(construireInfoHotel())
                    .setOffre(construireOffre(offre))
                    .build();
            reponse.onNext(resultat);
            reponse.onCompleted();
        } catch (RuntimeException e) {
            terminerEnErreur(reponse, e);
        }
    }

    @Override
    public void obtenirPhoto(ObtenirPhotoRequete requete, StreamObserver<ObtenirPhotoReponse> reponse) {
        try {
            PhotoChambre photo = metier.obtenirPhoto(requete.getOffreId());
            ObtenirPhotoReponse resultat = ObtenirPhotoReponse.newBuilder()
                    .setContenu(ByteString.copyFrom(photo.contenu()))
                    .setTypeMedia(photo.typeMedia())
                    .build();
            reponse.onNext(resultat);
            reponse.onCompleted();
        } catch (RuntimeException e) {
            terminerEnErreur(reponse, e);
        }
    }

    @Override
    public void reserver(ReserverRequete requete, StreamObserver<ReserverReponse> reponse) {
        reponse.onError(Status.UNIMPLEMENTED
                .withDescription("La reservation sera implementee a l'etape A3.")
                .asRuntimeException());
    }

    private Sejour extraireSejour(boolean present, Sejour sejour) {
        if (!present) {
            throw new RequeteInvalideException("Le champ 'sejour' est obligatoire.");
        }
        return sejour;
    }

    private LocalDate convertirDate(boolean present, Date date, String nomChamp) {
        if (!present) {
            throw new RequeteInvalideException("La date '" + nomChamp + "' est obligatoire.");
        }
        try {
            return LocalDate.of(date.getAnnee(), date.getMois(), date.getJour());
        } catch (DateTimeException e) {
            throw new RequeteInvalideException("Date '" + nomChamp + "' invalide : " + e.getMessage());
        }
    }

    private InfoHotel construireInfoHotel() {
        HotelProperties props = metier.getInformationsHotel();
        HotelProperties.AdresseProperties adr = props.getAdresse();
        return InfoHotel.newBuilder()
                .setHotelId(props.getId())
                .setNom(props.getNom())
                .setEtoiles(props.getEtoiles())
                .setAdresse(Adresse.newBuilder()
                        .setPays(adr.getPays())
                        .setVille(adr.getVille())
                        .setRue(adr.getRue())
                        .setNumero(adr.getNumero())
                        .build())
                .build();
    }

    private Offre construireOffre(OffreCalculee offre) {
        return Offre.newBuilder()
                .setOffreId(offre.offreId())
                .setTypeChambre(offre.typeChambre())
                .setNbLits(offre.nbLits())
                .setPrixSejour(Prix.newBuilder()
                        .setCentimes(offre.prixCentimes())
                        .setDevise(offre.devise())
                        .build())
                .build();
    }

    private void terminerEnErreur(StreamObserver<?> reponse, RuntimeException e) {
        Status statut;
        if (e instanceof RequeteInvalideException) {
            statut = Status.INVALID_ARGUMENT.withDescription(e.getMessage());
        } else if (e instanceof OffreIntrouvableException) {
            statut = Status.NOT_FOUND.withDescription(e.getMessage());
        } else if (e instanceof PreconditionNonRespecteeException) {
            statut = Status.FAILED_PRECONDITION.withDescription(e.getMessage());
        } else {
            // Ne jamais laisser fuiter une exception Java brute sous le statut UNKNOWN.
            log.error("Erreur interne inattendue dans HotelGrpcService", e);
            statut = Status.INTERNAL.withDescription("Erreur interne du service hotel.");
        }
        reponse.onError(statut.asRuntimeException());
    }
}
