package fr.umontpellier.hai704i.hotel.grpc;

import io.grpc.Context;
import io.grpc.Contexts;
import io.grpc.Metadata;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import org.springframework.stereotype.Component;

/**
 * Intercepteur gRPC qui extrait les metadonnees d'authentification de l'agence
 * (x-agence-id, x-agence-secret) et les propage dans le Context gRPC.
 *
 * Il ne bloque pas directement l'appel afin que la reflexion/sante restent
 * accessibles et que le controle d'identite vive explicitement dans le service.
 */
@Component
public class AgenceMetadataInterceptor implements ServerInterceptor {

    public static final Metadata.Key<String> HEADER_AGENCE_ID =
            Metadata.Key.of("x-agence-id", Metadata.ASCII_STRING_MARSHALLER);
    public static final Metadata.Key<String> HEADER_AGENCE_SECRET =
            Metadata.Key.of("x-agence-secret", Metadata.ASCII_STRING_MARSHALLER);

    public static final Context.Key<String> CTX_AGENCE_ID = Context.key("agence-id");
    public static final Context.Key<String> CTX_AGENCE_SECRET = Context.key("agence-secret");

    @Override
    public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(
            ServerCall<ReqT, RespT> call,
            Metadata headers,
            ServerCallHandler<ReqT, RespT> next) {
        String agenceId = headers.get(HEADER_AGENCE_ID);
        String agenceSecret = headers.get(HEADER_AGENCE_SECRET);

        Context contexte = Context.current()
                .withValues(CTX_AGENCE_ID, agenceId, CTX_AGENCE_SECRET, agenceSecret);
        return Contexts.interceptCall(contexte, call, headers, next);
    }
}
