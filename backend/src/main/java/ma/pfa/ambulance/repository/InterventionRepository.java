package ma.pfa.ambulance.repository;

import java.util.List;
import java.util.Optional;

import ma.pfa.ambulance.entity.InterventionEntity;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InterventionRepository
        extends JpaRepository<InterventionEntity, Long> {

    @EntityGraph(attributePaths = "utilisateur")
    List<InterventionEntity> findAllByOrderByDateCreationDesc();

    @EntityGraph(attributePaths = "utilisateur")
    List<InterventionEntity>
    findAllByUtilisateur_EmailOrderByDateCreationDesc(String email);

    @Override
    @EntityGraph(attributePaths = "utilisateur")
    Optional<InterventionEntity> findById(Long id);

    @EntityGraph(attributePaths = "utilisateur")
    Optional<InterventionEntity> findByIdAndUtilisateur_Email(
            Long id,
            String email
    );

    // Sans jointure externe : FOR UPDATE ne peut pas verrouiller le côté nullable sous PostgreSQL.
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select i from InterventionEntity i where i.id = :id")
    Optional<InterventionEntity> lockById(@org.springframework.data.repository.query.Param("id") Long id);

    boolean existsByUtilisateur_Id(Long utilisateurId);
}