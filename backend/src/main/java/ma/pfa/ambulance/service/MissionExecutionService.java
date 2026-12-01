package ma.pfa.ambulance.service;

import java.util.List;
import ma.pfa.ambulance.dto.Point;
import ma.pfa.ambulance.entity.InterventionEntity;
import ma.pfa.ambulance.entity.UtilisateurEntity;
import ma.pfa.ambulance.repository.InterventionRepository;
import ma.pfa.ambulance.repository.UtilisateurRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Transactions courtes : aucun verrou SQL n'est conservé pendant les pas SUMO. */
@Service
public class MissionExecutionService {
    private final InterventionRepository missions;
    private final UtilisateurRepository utilisateurs;
    public MissionExecutionService(InterventionRepository missions, UtilisateurRepository utilisateurs) {
        this.missions = missions; this.utilisateurs = utilisateurs;
    }
    public record Started(Long id, Long chauffeurId, String owner, String destination) {}
    public record Mission(Long id, String destination, String statut, boolean executable) {}

    private UtilisateurEntity driver(Authentication auth) {
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken)
            throw problem(HttpStatus.UNAUTHORIZED, "Connexion requise.");
        var user = utilisateurs.findByEmail(auth.getName())
                .orElseThrow(() -> problem(HttpStatus.UNAUTHORIZED, "Compte introuvable."));
        if (!user.isActif() || user.getRole() != UtilisateurEntity.Role.CHAUFFEUR)
            throw problem(HttpStatus.FORBIDDEN, "Un compte chauffeur actif est requis pour démarrer.");
        return user;
    }

    @Transactional(readOnly = true)
    public boolean visible(Started mission, Authentication auth) {
        if (mission == null || auth == null || !auth.isAuthenticated()) return false;
        return utilisateurs.findByEmail(auth.getName())
                .filter(UtilisateurEntity::isActif)
                .map(user -> user.getRole() == UtilisateurEntity.Role.ADMIN || user.getId().equals(mission.chauffeurId()))
                .orElse(false);
    }

    @Transactional(readOnly = true)
    public List<Mission> assigned(Authentication auth) {
        var user = driver(auth);
        return missions.findAllByUtilisateur_EmailOrderByDateCreationDesc(user.getEmail()).stream()
                .filter(m -> "AFFECTEE".equals(m.getStatut()) || "EN_COURS".equals(m.getStatut()))
                .map(m -> new Mission(m.getId(), m.getDestinationNom(), m.getStatut(),
                        "AFFECTEE".equals(m.getStatut()) && DestinationCatalogue.CODE.equals(m.getDestinationCode())))
                .toList();
    }

    @Transactional
    public Started start(Long id, Authentication auth) {
        var user = driver(auth);
        if (id == null || id <= 0) throw problem(HttpStatus.BAD_REQUEST, "Numéro de mission requis.");
        var mission = require(id);
        // L'identité et l'attribution sont relues côté serveur sous verrou.
        if (mission.getUtilisateur() == null || !user.getId().equals(mission.getUtilisateur().getId()))
            throw problem(HttpStatus.NOT_FOUND, "Mission attribuée introuvable.");
        if (!"AFFECTEE".equals(mission.getStatut()))
            throw problem(HttpStatus.CONFLICT, "Cette mission ne peut pas être démarrée dans son état actuel.");
        if (!DestinationCatalogue.CODE.equals(mission.getDestinationCode()))
            throw problem(HttpStatus.CONFLICT, "L'administrateur doit sélectionner une destination du scénario avant le départ.");
        mission.demarrer();
        missions.saveAndFlush(mission);
        return new Started(mission.getId(), user.getId(), user.getEmail(), mission.getDestinationNom());
    }

    @Transactional
    public void finish(Started started, boolean detour, double temps, Point position) {
        var mission = running(started);
        mission.terminer("ARRIVEE", detour, temps,
                position == null ? null : position.lat(), position == null ? null : position.lng(), null);
        missions.saveAndFlush(mission);
    }

    @Transactional
    public void fail(Started started, boolean detour, double temps, Point position, String message) {
        var mission = running(started);
        mission.terminer("ERREUR", detour, temps,
                position == null ? null : position.lat(), position == null ? null : position.lng(), message);
        missions.saveAndFlush(mission);
    }

    private InterventionEntity running(Started started) {
        var mission = require(started.id());
        if (!"EN_COURS".equals(mission.getStatut()))
            throw problem(HttpStatus.CONFLICT, "La mission n'est plus en cours.");
        return mission;
    }
    private InterventionEntity require(Long id) {
        return missions.lockById(id).orElseThrow(() -> problem(HttpStatus.NOT_FOUND, "Intervention introuvable."));
    }
    private static ResponseStatusException problem(HttpStatus status, String message) {
        return new ResponseStatusException(status, message);
    }
}
