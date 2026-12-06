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
import fr.umontpellier.hai704i.hotel.contrat.RechercherReponse;
import fr.umontpellier.hai704i.hotel.contrat.RechercherRequete;
import fr.umontpellier.hai704i.hotel.contrat.Sejour;
import io.grpc.ManagedChannel;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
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

@SpringBootTest
@AutoConfigureTestGrpcTransport
class HotelGrpcServiceTest {

    @Autowired
    private GrpcChannelFactory channelFactory;

    private ManagedChannel channel;
    private HotelServiceBlockingStub stub;

    @BeforeEach
    void setUp() {
        channel = channelFactory.createChannel("hotel-test");
        stub = HotelServiceGrpc.newBlockingStub(channel);
    }

    @AfterEach
    void tearDown() throws InterruptedException {
        if (channel != null) {
            channel.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    private Sejour sejourValide(int nbPersonnes) {
        return Sejour.newBuilder()
                .setArrivee(Date.newBuilder().setAnnee(2027).setMois(6).setJour(10).build())
                .setDepart(Date.newBuilder().setAnnee(2027).setMois(6).setJour(13).build())
                .setNbPersonnes(nbPersonnes)
                .build();
    }

    @Test
    void rechercherRetourneOffresEtInfosHotel() {
        RechercherReponse reponse = stub.withDeadlineAfter(5, TimeUnit.SECONDS)
                .rechercher(RechercherRequete.newBuilder()
                        .setSejour(sejourValide(1))
                        .build());

        assertEquals("hotel-defaut", reponse.getHotel().getHotelId());
        assertEquals(2, reponse.getOffresCount());
        // 3 nuits * 7500 centimes = 22500 centimes pour ch-101
        assertEquals(22500L, reponse.getOffres(0).getPrixSejour().getCentimes());
        assertEquals("EUR", reponse.getOffres(0).getPrixSejour().getDevise());
    }

    @Test
    void rechercherAvecPrixMaxFiltreLesOffres() {
        RechercherReponse reponse = stub.withDeadlineAfter(5, TimeUnit.SECONDS)
                .rechercher(RechercherRequete.newBuilder()
                        .setSejour(sejourValide(1))
                        .setPrixMaxCentimes(25000L)
                        .build());

        assertEquals(1, reponse.getOffresCount());
        assertEquals("ch-101", reponse.getOffres(0).getOffreId());
    }

    @Test
    void rechercherSansResultatRetourneListeVideSansErreur() {
        RechercherReponse reponse = stub.withDeadlineAfter(5, TimeUnit.SECONDS)
                .rechercher(RechercherRequete.newBuilder()
                        .setSejour(sejourValide(6))
                        .build());

        assertEquals("hotel-defaut", reponse.getHotel().getHotelId());
        assertEquals(0, reponse.getOffresCount());
    }

    @Test
    void rechercherAvecDatesInvalidesRetourneInvalidArgument() {
        Sejour sejourInverse = Sejour.newBuilder()
                .setArrivee(Date.newBuilder().setAnnee(2027).setMois(6).setJour(15).build())
                .setDepart(Date.newBuilder().setAnnee(2027).setMois(6).setJour(12).build())
                .setNbPersonnes(1)
                .build();

        StatusRuntimeException ex = assertThrows(StatusRuntimeException.class, () ->
                stub.withDeadlineAfter(5, TimeUnit.SECONDS)
                        .rechercher(RechercherRequete.newBuilder().setSejour(sejourInverse).build()));

        assertEquals(Status.Code.INVALID_ARGUMENT, ex.getStatus().getCode());
    }

    @Test
    void consulterOffreRetourneDetailOuStatutsAttendus() {
        ConsulterOffreReponse ok = stub.withDeadlineAfter(5, TimeUnit.SECONDS)
                .consulterOffre(ConsulterOffreRequete.newBuilder()
                        .setOffreId("ch-102")
                        .setSejour(sejourValide(2))
                        .build());
        assertEquals("Double", ok.getOffre().getTypeChambre());
        assertEquals(33000L, ok.getOffre().getPrixSejour().getCentimes());

        StatusRuntimeException inconnue = assertThrows(StatusRuntimeException.class, () ->
                stub.withDeadlineAfter(5, TimeUnit.SECONDS)
                        .consulterOffre(ConsulterOffreRequete.newBuilder()
                                .setOffreId("ch-999")
                                .setSejour(sejourValide(1))
                                .build()));
        assertEquals(Status.Code.NOT_FOUND, inconnue.getStatus().getCode());

        StatusRuntimeException tropDePersonnes = assertThrows(StatusRuntimeException.class, () ->
                stub.withDeadlineAfter(5, TimeUnit.SECONDS)
                        .consulterOffre(ConsulterOffreRequete.newBuilder()
                                .setOffreId("ch-101")
                                .setSejour(sejourValide(3))
                                .build()));
        assertEquals(Status.Code.FAILED_PRECONDITION, tropDePersonnes.getStatus().getCode());
    }

    @Test
    void obtenirPhotoRetourneImageBinaireValideEnregistrable(@TempDir Path tempDir) throws Exception {
        ObtenirPhotoReponse reponse = stub.withDeadlineAfter(5, TimeUnit.SECONDS)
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

        StatusRuntimeException inconnue = assertThrows(StatusRuntimeException.class, () ->
                stub.withDeadlineAfter(5, TimeUnit.SECONDS)
                        .obtenirPhoto(ObtenirPhotoRequete.newBuilder().setOffreId("ch-999").build()));
        assertEquals(Status.Code.NOT_FOUND, inconnue.getStatus().getCode());
    }
}
