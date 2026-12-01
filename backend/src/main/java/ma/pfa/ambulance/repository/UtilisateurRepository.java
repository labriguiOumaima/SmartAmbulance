package ma.pfa.ambulance.repository;

import java.util.List;
import java.util.Optional;

import ma.pfa.ambulance.entity.UtilisateurEntity;
import ma.pfa.ambulance.entity.UtilisateurEntity.Role;

import org.springframework.data.jpa.repository.JpaRepository;

public interface UtilisateurRepository
        extends JpaRepository<UtilisateurEntity, Long> {

    Optional<UtilisateurEntity> findByEmail(String email);

    boolean existsByEmail(String email);

    boolean existsByEmailAndIdNot(String email, Long id);

    List<UtilisateurEntity> findAllByRoleOrderByNomAsc(Role role);

    Optional<UtilisateurEntity> findByIdAndRole(Long id, Role role);
}