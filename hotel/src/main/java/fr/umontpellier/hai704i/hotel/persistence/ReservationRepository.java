package fr.umontpellier.hai704i.hotel.persistence;

import java.time.LocalDate;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReservationRepository extends JpaRepository<ReservationEntity, Long> {

    Optional<ReservationEntity> findByAgenceIdAndCleIdempotence(String agenceId, String cleIdempotence);

    @Query("""
            SELECT COUNT(r) > 0 FROM ReservationEntity r
            WHERE r.offreId = :offreId
              AND r.dateArrivee < :depart
              AND r.dateDepart > :arrivee
            """)
    boolean existsChevauchement(
            @Param("offreId") String offreId,
            @Param("arrivee") LocalDate arrivee,
            @Param("depart") LocalDate depart);

    @Query("""
            SELECT DISTINCT r.offreId FROM ReservationEntity r
            WHERE r.dateArrivee < :depart
              AND r.dateDepart > :arrivee
            """)
    Set<String> findOffreIdsOccupes(
            @Param("arrivee") LocalDate arrivee,
            @Param("depart") LocalDate depart);
}
