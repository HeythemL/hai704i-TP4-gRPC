package fr.umontpellier.hai704i.hotel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import fr.umontpellier.hai704i.hotel.contrat.Date;
import fr.umontpellier.hai704i.hotel.contrat.HotelServiceGrpc;
import fr.umontpellier.hai704i.hotel.contrat.HotelServiceGrpc.HotelServiceBlockingStub;
import fr.umontpellier.hai704i.hotel.contrat.Personne;
import fr.umontpellier.hai704i.hotel.contrat.ReserverReponse;
import fr.umontpellier.hai704i.hotel.contrat.ReserverRequete;
import fr.umontpellier.hai704i.hotel.contrat.Sejour;
import fr.umontpellier.hai704i.hotel.grpc.AgenceMetadataInterceptor;
import fr.umontpellier.hai704i.hotel.persistence.ReservationRepository;
import io.grpc.ManagedChannel;
import io.grpc.Metadata;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.Server;
import io.grpc.stub.MetadataUtils;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Verifie qu'une reservation et sa cle d'idempotence survivent a un arret puis
 * redemarrage complet du contexte Spring / base H2 en mode fichier.
 */
class HotelPersistanceRedemarrageTest {

    @Test
    void reservationEtCleIdempotenceSurviventAuRedemarrage(@TempDir Path tempDir) throws Exception {
        String dbFile = tempDir.resolve("hotel-restart-db").toAbsolutePath().toString().replace("\\", "/");
        String jdbcUrl = "jdbc:h2:file:" + dbFile + ";DB_CLOSE_DELAY=-1";
        String cleIdempotence = UUID.randomUUID().toString();

        ReserverRequete req = ReserverRequete.newBuilder()
                .setOffreId("ch-101")
                .setSejour(Sejour.newBuilder()
                        .setArrivee(Date.newBuilder().setAnnee(2027).setMois(8).setJour(1).build())
                        .setDepart(Date.newBuilder().setAnnee(2027).setMois(8).setJour(4).build())
                        .setNbPersonnes(1)
                        .build())
                .setPersonnePrincipale(Personne.newBuilder().setNom("Lovelace").setPrenom("Ada").build())
                .setCleIdempotence(cleIdempotence)
                .build();

        String referenceInitiale;

        // 1er demarrage : creation de la reservation en base H2 fichier
        try (ConfigurableApplicationContext ctx1 = demarrerContexte(jdbcUrl)) {
            String serverName = "restart-test-1-" + UUID.randomUUID();
            Server server = demarrerServeurInProcess(ctx1, serverName);
            ManagedChannel channel = InProcessChannelBuilder.forName(serverName).directExecutor().build();
            try {
                HotelServiceBlockingStub stub = stubAgenceA(channel);
                ReserverReponse rep1 = stub.withDeadlineAfter(5, TimeUnit.SECONDS).reserver(req);
                referenceInitiale = rep1.getReference();
                assertEquals(1L, ctx1.getBean(ReservationRepository.class).count());
            } finally {
                channel.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
                server.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
            }
        }

        // 2e demarrage sur le meme fichier H2 : rejeu identique + blocage du chevauchement
        try (ConfigurableApplicationContext ctx2 = demarrerContexte(jdbcUrl)) {
            assertEquals(1L, ctx2.getBean(ReservationRepository.class).count());
            String serverName = "restart-test-2-" + UUID.randomUUID();
            Server server = demarrerServeurInProcess(ctx2, serverName);
            ManagedChannel channel = InProcessChannelBuilder.forName(serverName).directExecutor().build();
            try {
                HotelServiceBlockingStub stub = stubAgenceA(channel);

                // Rejeu apres redemarrage -> meme reference, toujours 1 ligne
                ReserverReponse rejeu = stub.withDeadlineAfter(5, TimeUnit.SECONDS).reserver(req);
                assertEquals(referenceInitiale, rejeu.getReference());
                assertEquals(1L, ctx2.getBean(ReservationRepository.class).count());

                // Nouvelle reservation sur memes nuits -> FAILED_PRECONDITION
                ReserverRequete autre = req.toBuilder().setCleIdempotence(UUID.randomUUID().toString()).build();
                StatusRuntimeException ex = assertThrows(StatusRuntimeException.class, () ->
                        stub.withDeadlineAfter(5, TimeUnit.SECONDS).reserver(autre));
                assertEquals(Status.Code.FAILED_PRECONDITION, ex.getStatus().getCode());
            } finally {
                channel.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
                server.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
            }
        }
    }

    private ConfigurableApplicationContext demarrerContexte(String jdbcUrl) {
        return new SpringApplicationBuilder(HotelApplication.class)
                .run(
                        "--spring.datasource.url=" + jdbcUrl,
                        "--spring.jpa.hibernate.ddl-auto=update",
                        "--spring.grpc.server.port=0");
    }

    private Server demarrerServeurInProcess(ConfigurableApplicationContext ctx, String name) throws Exception {
        return InProcessServerBuilder.forName(name)
                .directExecutor()
                .addService(ctx.getBean(fr.umontpellier.hai704i.hotel.grpc.HotelGrpcService.class))
                .intercept(ctx.getBean(AgenceMetadataInterceptor.class))
                .build()
                .start();
    }

    private HotelServiceBlockingStub stubAgenceA(ManagedChannel channel) {
        Metadata headers = new Metadata();
        headers.put(AgenceMetadataInterceptor.HEADER_AGENCE_ID, "agence-a");
        headers.put(AgenceMetadataInterceptor.HEADER_AGENCE_SECRET, "secret-agence-a");
        return HotelServiceGrpc.newBlockingStub(channel)
                .withInterceptors(MetadataUtils.newAttachHeadersInterceptor(headers));
    }
}
