package fr.umontpellier.hai704i.hotel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import fr.umontpellier.hai704i.hotel.contrat.ConsulterOffreReponse;
import fr.umontpellier.hai704i.hotel.contrat.ConsulterOffreRequete;
import fr.umontpellier.hai704i.hotel.contrat.Date;
import fr.umontpellier.hai704i.hotel.contrat.HotelServiceGrpc;
import fr.umontpellier.hai704i.hotel.contrat.HotelServiceGrpc.HotelServiceBlockingStub;
import fr.umontpellier.hai704i.hotel.contrat.ObtenirPhotoReponse;
import fr.umontpellier.hai704i.hotel.contrat.ObtenirPhotoRequete;
import fr.umontpellier.hai704i.hotel.contrat.Personne;
import fr.umontpellier.hai704i.hotel.contrat.RechercherReponse;
import fr.umontpellier.hai704i.hotel.contrat.RechercherRequete;
import fr.umontpellier.hai704i.hotel.contrat.ReserverReponse;
import fr.umontpellier.hai704i.hotel.contrat.ReserverRequete;
import fr.umontpellier.hai704i.hotel.contrat.Sejour;
import fr.umontpellier.hai704i.hotel.grpc.AgenceMetadataInterceptor;
import fr.umontpellier.hai704i.hotel.persistence.ReservationRepository;
import io.grpc.ManagedChannel;
import io.grpc.Metadata;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.MetadataUtils;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.grpc.test.autoconfigure.AutoConfigureTestGrpcTransport;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.grpc.client.GrpcChannelFactory;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@AutoConfigureTestGrpcTransport
@ActiveProfiles("test")
class HotelGrpcServiceTest {

    @Autowired
    private GrpcChannelFactory channelFactory;

    @Autowired
    private ReservationRepository reservationRepository;

    private ManagedChannel channel;
    private HotelServiceBlockingStub stubSansAuth;
    private HotelServiceBlockingStub stubAgenceA;
    private HotelServiceBlockingStub stubAgenceB;
    private HotelServiceBlockingStub stubAgenceLecture;

    @BeforeEach
    void setUp() {
        reservationRepository.deleteAll();
        channel = channelFactory.createChannel("hotel-test");
        stubSansAuth = HotelServiceGrpc.newBlockingStub(channel);
        stubAgenceA = stubAvecIdentifiants("agence-a", "secret-agence-a");
        stubAgenceB = stubAvecIdentifiants("agence-b", "secret-agence-b");
        stubAgenceLecture = stubAvecIdentifiants("agence-lecture", "secret-agence-lecture");
    }

    @AfterEach
    void tearDown() throws InterruptedException {
        if (channel != null) {
            channel.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    private HotelServiceBlockingStub stubAvecIdentifiants(String agenceId, String secret) {
        Metadata headers = new Metadata();
        headers.put(AgenceMetadataInterceptor.HEADER_AGENCE_ID, agenceId);
        headers.put(AgenceMetadataInterceptor.HEADER_AGENCE_SECRET, secret);
        return HotelServiceGrpc.newBlockingStub(channel)
                .withInterceptors(MetadataUtils.newAttachHeadersInterceptor(headers));
    }

    private Sejour sejour(int annee, int mois, int jourArrivee, int jourDepart, int nbPersonnes) {
        return Sejour.newBuilder()
                .setArrivee(Date.newBuilder().setAnnee(annee).setMois(mois).setJour(jourArrivee).build())
                .setDepart(Date.newBuilder().setAnnee(annee).setMois(mois).setJour(jourDepart).build())
                .setNbPersonnes(nbPersonnes)
                .build();
    }

    private Sejour sejourValide(int nbPersonnes) {
        return sejour(2027, 6, 10, 13, nbPersonnes);
    }

    @Test
    void appelSansMetadonneesOuMauvaisSecretRetourneUnauthenticated() {
        RechercherRequete req = RechercherRequete.newBuilder()
                .setSejour(sejourValide(1))
                .build();

        StatusRuntimeException sansAuth = assertThrows(StatusRuntimeException.class, () ->
                stubSansAuth.withDeadlineAfter(5, TimeUnit.SECONDS).rechercher(req));
        assertEquals(Status.Code.UNAUTHENTICATED, sansAuth.getStatus().getCode());

        HotelServiceBlockingStub mauvaisSecret = stubAvecIdentifiants("agence-a", "faux-secret");
        StatusRuntimeException faux = assertThrows(StatusRuntimeException.class, () ->
                mauvaisSecret.withDeadlineAfter(5, TimeUnit.SECONDS).rechercher(req));
        assertEquals(Status.Code.UNAUTHENTICATED, faux.getStatus().getCode());
    }

    @Test
    void agenceNonAutoriseeAReserverRetournePermissionDenied() {
        // Lecture autorisee
        RechercherReponse recherche = stubAgenceLecture.withDeadlineAfter(5, TimeUnit.SECONDS)
                .rechercher(RechercherRequete.newBuilder().setSejour(sejourValide(1)).build());
        assertEquals(2, recherche.getOffresCount());

        // Reservation interdite -> PERMISSION_DENIED (distinct de UNAUTHENTICATED)
        StatusRuntimeException ex = assertThrows(StatusRuntimeException.class, () ->
                stubAgenceLecture.withDeadlineAfter(5, TimeUnit.SECONDS)
                        .reserver(ReserverRequete.newBuilder()
                                .setOffreId("ch-101")
                                .setSejour(sejourValide(1))
                                .setPersonnePrincipale(Personne.newBuilder().setNom("Martin").setPrenom("Luc").build())
                                .setCleIdempotence(UUID.randomUUID().toString())
                                .build()));
        assertEquals(Status.Code.PERMISSION_DENIED, ex.getStatus().getCode());
    }

    @Test
    void deuxAgencesVoientDeuxPrixPourLaMemeChambre() {
        RechercherRequete req = RechercherRequete.newBuilder().setSejour(sejourValide(1)).build();

        RechercherReponse repA = stubAgenceA.withDeadlineAfter(5, TimeUnit.SECONDS).rechercher(req);
        RechercherReponse repB = stubAgenceB.withDeadlineAfter(5, TimeUnit.SECONDS).rechercher(req);

        // ch-101 : base 3 * 7500 = 22500 ; agence-a = 90% (20250) ; agence-b = 110% (24750)
        assertEquals(20250L, repA.getOffres(0).getPrixSejour().getCentimes());
        assertEquals(24750L, repB.getOffres(0).getPrixSejour().getCentimes());
        assertEquals("EUR", repA.getOffres(0).getPrixSejour().getDevise());
    }

    @Test
    void rechercherAvecPrixMaxFiltreSurTarifPartenaire() {
        // ch-102 : 3 * 11000 = 33000 base -> 29700 pour agence-a (90%), 36300 pour agence-b (110%)
        RechercherRequete req = RechercherRequete.newBuilder()
                .setSejour(sejourValide(1))
                .setPrixMaxCentimes(30000L)
                .build();

        RechercherReponse repA = stubAgenceA.withDeadlineAfter(5, TimeUnit.SECONDS).rechercher(req);
        RechercherReponse repB = stubAgenceB.withDeadlineAfter(5, TimeUnit.SECONDS).rechercher(req);

        assertEquals(2, repA.getOffresCount());
        assertEquals(1, repB.getOffresCount());
        assertEquals("ch-101", repB.getOffres(0).getOffreId());
    }

    @Test
    void rechercherSansResultatRetourneListeVideSansErreur() {
        RechercherReponse reponse = stubAgenceA.withDeadlineAfter(5, TimeUnit.SECONDS)
                .rechercher(RechercherRequete.newBuilder().setSejour(sejourValide(6)).build());

        assertEquals("hotel-defaut", reponse.getHotel().getHotelId());
        assertEquals(0, reponse.getOffresCount());
    }

    @Test
    void rechercherAvecDatesInvalidesRetourneInvalidArgument() {
        Sejour sejourInverse = sejour(2027, 6, 15, 12, 1);

        StatusRuntimeException ex = assertThrows(StatusRuntimeException.class, () ->
                stubAgenceA.withDeadlineAfter(5, TimeUnit.SECONDS)
                        .rechercher(RechercherRequete.newBuilder().setSejour(sejourInverse).build()));

        assertEquals(Status.Code.INVALID_ARGUMENT, ex.getStatus().getCode());
    }

    @Test
    void consulterOffreRetourneDetailOuStatutsAttendus() {
        ConsulterOffreReponse ok = stubAgenceA.withDeadlineAfter(5, TimeUnit.SECONDS)
                .consulterOffre(ConsulterOffreRequete.newBuilder()
                        .setOffreId("ch-102")
                        .setSejour(sejourValide(2))
                        .build());
        assertEquals("Double", ok.getOffre().getTypeChambre());
        // 3 * 11000 * 90% = 29700
        assertEquals(29700L, ok.getOffre().getPrixSejour().getCentimes());

        StatusRuntimeException inconnue = assertThrows(StatusRuntimeException.class, () ->
                stubAgenceA.withDeadlineAfter(5, TimeUnit.SECONDS)
                        .consulterOffre(ConsulterOffreRequete.newBuilder()
                                .setOffreId("ch-999")
                                .setSejour(sejourValide(1))
                                .build()));
        assertEquals(Status.Code.NOT_FOUND, inconnue.getStatus().getCode());

        StatusRuntimeException tropDePersonnes = assertThrows(StatusRuntimeException.class, () ->
                stubAgenceA.withDeadlineAfter(5, TimeUnit.SECONDS)
                        .consulterOffre(ConsulterOffreRequete.newBuilder()
                                .setOffreId("ch-101")
                                .setSejour(sejourValide(3))
                                .build()));
        assertEquals(Status.Code.FAILED_PRECONDITION, tropDePersonnes.getStatus().getCode());
    }

    @Test
    void obtenirPhotoRetourneImageBinaireValideEnregistrable(@TempDir Path tempDir) throws Exception {
        ObtenirPhotoReponse reponse = stubAgenceA.withDeadlineAfter(5, TimeUnit.SECONDS)
                .obtenirPhoto(ObtenirPhotoRequete.newBuilder().setOffreId("ch-101").build());

        assertEquals("image/png", reponse.getTypeMedia());
        byte[] octets = reponse.getContenu().toByteArray();
        assertTrue(octets.length > 0);

        Path fichier = tempDir.resolve("chambre-recue.png");
        Files.write(fichier, octets);
        BufferedImage image = ImageIO.read(fichier.toFile());
        assertNotNull(image);
        assertEquals(320, image.getWidth());
        assertEquals(200, image.getHeight());
    }

    @Test
    void reserverEtRejouerSansDoublonEtRefuserChevauchement() {
        String cleIdempotence = UUID.randomUUID().toString();
        ReserverRequete req = ReserverRequete.newBuilder()
                .setOffreId("ch-101")
                .setSejour(sejourValide(1))
                .setPersonnePrincipale(Personne.newBuilder().setNom("Dupont").setPrenom("Alice").build())
                .setCleIdempotence(cleIdempotence)
                .build();

        // Premier appel : cree la reservation
        ReserverReponse rep1 = stubAgenceA.withDeadlineAfter(5, TimeUnit.SECONDS).reserver(req);
        assertTrue(rep1.getReference().startsWith("RES-"));
        assertEquals(20250L, rep1.getPrixTotal().getCentimes());

        // Rejeu strictement identique : meme reference, aucune seconde ligne en base
        ReserverReponse rep2 = stubAgenceA.withDeadlineAfter(5, TimeUnit.SECONDS).reserver(req);
        assertEquals(rep1.getReference(), rep2.getReference());
        assertEquals(rep1.getPrixTotal().getCentimes(), rep2.getPrixTotal().getCentimes());
        assertEquals(1L, reservationRepository.count());

        // Meme cle avec contenu different -> INVALID_ARGUMENT
        ReserverRequete reqModifiee = req.toBuilder()
                .setPersonnePrincipale(Personne.newBuilder().setNom("Durand").setPrenom("Bob").build())
                .build();
        StatusRuntimeException cleReutilisee = assertThrows(StatusRuntimeException.class, () ->
                stubAgenceA.withDeadlineAfter(5, TimeUnit.SECONDS).reserver(reqModifiee));
        assertEquals(Status.Code.INVALID_ARGUMENT, cleReutilisee.getStatus().getCode());

        // Autre demande sur nuits chevauchantes (11->14 juin) -> FAILED_PRECONDITION
        ReserverRequete chevauchement = ReserverRequete.newBuilder()
                .setOffreId("ch-101")
                .setSejour(sejour(2027, 6, 11, 14, 1))
                .setPersonnePrincipale(Personne.newBuilder().setNom("Curie").setPrenom("Marie").build())
                .setCleIdempotence(UUID.randomUUID().toString())
                .build();
        StatusRuntimeException dejaPrise = assertThrows(StatusRuntimeException.class, () ->
                stubAgenceB.withDeadlineAfter(5, TimeUnit.SECONDS).reserver(chevauchement));
        assertEquals(Status.Code.FAILED_PRECONDITION, dejaPrise.getStatus().getCode());

        // Rechercher sur les memes nuits exclut desormais ch-101
        RechercherReponse dispoChevauche = stubAgenceA.withDeadlineAfter(5, TimeUnit.SECONDS)
                .rechercher(RechercherRequete.newBuilder().setSejour(sejour(2027, 6, 11, 14, 1)).build());
        assertEquals(1, dispoChevauche.getOffresCount());
        assertEquals("ch-102", dispoChevauche.getOffres(0).getOffreId());

        // Nuits accolées (depart 13 == nouvelle arrivee 13) : ch-101 reste libre !
        RechercherReponse dispoAccole = stubAgenceA.withDeadlineAfter(5, TimeUnit.SECONDS)
                .rechercher(RechercherRequete.newBuilder().setSejour(sejour(2027, 6, 13, 15, 1)).build());
        assertEquals(2, dispoAccole.getOffresCount());
    }
}
