package ma.pfa.ambulance.controller;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import ma.pfa.ambulance.entity.InterventionEntity;
import ma.pfa.ambulance.service.DestinationCatalogue;
import ma.pfa.ambulance.entity.UtilisateurEntity;
import ma.pfa.ambulance.entity.UtilisateurEntity.Role;
import ma.pfa.ambulance.repository.InterventionRepository;
import ma.pfa.ambulance.repository.UtilisateurRepository;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin")
@Transactional
public class AdminController {

    private final UtilisateurRepository utilisateurs;
    private final InterventionRepository interventions;
    private final PasswordEncoder encoder;

    public AdminController(
            UtilisateurRepository utilisateurs,
            InterventionRepository interventions,
            PasswordEncoder encoder
    ) {
        this.utilisateurs = utilisateurs;
        this.interventions = interventions;
        this.encoder = encoder;
    }

    public record CreateDriver(
            @NotBlank @Size(max = 100) String nom,
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(min = 8, max = 72) String password,
            Boolean actif
    ) {}

    public record UpdateDriver(
            @NotBlank @Size(max = 100) String nom,
            @NotBlank @Email @Size(max = 254) String email,
            Boolean actif
    ) {}

    public record DriverDto(
            Long id,
            String nom,
            String email,
            boolean actif
    ) {}

    public record MissionRequest(
            @NotBlank @Size(max = 40) String destinationCode,
            @Size(max = 1000) String description
    ) {}

    public record AssignRequest(
            @Positive Long chauffeurId
    ) {}

    public record MissionDto(
            Long id,
            String destination,
            String destinationCode,
            String description,
            Instant date,
            String statut,
            Long chauffeurId,
            String chauffeurNom,
            boolean modifiable
    ) {}

    // ---------------- CHAUFFEURS ----------------

    @GetMapping("/drivers")
    @Transactional(readOnly = true)
    public List<DriverDto> chauffeurs() {
        return utilisateurs.findAllByRoleOrderByNomAsc(Role.CHAUFFEUR)
                .stream()
                .map(AdminController::driverDto)
                .toList();
    }

    @GetMapping("/drivers/{id}")
    @Transactional(readOnly = true)
    public DriverDto chauffeur(@PathVariable Long id) {
        return driverDto(requireDriver(id));
    }

    @PostMapping("/drivers")
    @ResponseStatus(HttpStatus.CREATED)
    public DriverDto creerChauffeur(
            @Valid @RequestBody CreateDriver request
    ) {
        String email = normalizeEmail(request.email());

        if (utilisateurs.existsByEmail(email)) {
            throw problem(
                    HttpStatus.CONFLICT,
                    "Cet email est déjà utilisé."
            );
        }

        if (request.password().getBytes(
                StandardCharsets.UTF_8
        ).length > 72) {
            throw problem(
                    HttpStatus.BAD_REQUEST,
                    "Mot de passe trop long pour BCrypt."
            );
        }

        var chauffeur = new UtilisateurEntity(
                request.nom(),
                email,
                encoder.encode(request.password()),
                Role.CHAUFFEUR
        );

        chauffeur.setActif(
                request.actif() == null || request.actif()
        );

        return driverDto(
                utilisateurs.saveAndFlush(chauffeur)
        );
    }

    @PutMapping("/drivers/{id}")
    public DriverDto modifierChauffeur(
            @PathVariable Long id,
            @Valid @RequestBody UpdateDriver request
    ) {
        var chauffeur = requireDriver(id);
        String email = normalizeEmail(request.email());

        if (utilisateurs.existsByEmailAndIdNot(email, id)) {
            throw problem(
                    HttpStatus.CONFLICT,
                    "Cet email est déjà utilisé."
            );
        }

        chauffeur.setNom(request.nom());
        chauffeur.setEmail(email);

        if (request.actif() != null) {
            chauffeur.setActif(request.actif());
        }

        return driverDto(
                utilisateurs.saveAndFlush(chauffeur)
        );
    }

    @DeleteMapping("/drivers/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void supprimerChauffeur(@PathVariable Long id) {
        var chauffeur = requireDriver(id);

        if (interventions.existsByUtilisateur_Id(id)) {
            throw problem(
                    HttpStatus.CONFLICT,
                    "Ce chauffeur possède des interventions."
                    + " Désactivez son compte pour conserver l'historique."
            );
        }

        utilisateurs.delete(chauffeur);
        utilisateurs.flush();
    }

    // ---------------- INTERVENTIONS ----------------

    @GetMapping("/interventions")
    @Transactional(readOnly = true)
    public List<MissionDto> missions() {
        return interventions.findAllByOrderByDateCreationDesc()
                .stream()
                .map(AdminController::missionDto)
                .toList();
    }

    @GetMapping("/interventions/{id}")
    @Transactional(readOnly = true)
    public MissionDto mission(@PathVariable Long id) {
        return missionDto(requireMission(id));
    }

    @PostMapping("/interventions")
    @ResponseStatus(HttpStatus.CREATED)
    public MissionDto creerMission(
            @Valid @RequestBody MissionRequest request
    ) {
        var mission = new InterventionEntity(
                "EN_ATTENTE", false, 0, null, null
        );

        mission.setDestinationNom(DestinationCatalogue.name(request.destinationCode()));
        mission.setDestinationCode(request.destinationCode());
        mission.setDescription(request.description());

        return missionDto(
                interventions.saveAndFlush(mission)
        );
    }

    @PutMapping("/interventions/{id}")
    public MissionDto modifierMission(
            @PathVariable Long id,
            @Valid @RequestBody MissionRequest request
    ) {
        var mission = lockMission(id);
        requireEditable(mission);

        mission.setDestinationNom(DestinationCatalogue.name(request.destinationCode()));
        mission.setDestinationCode(request.destinationCode());
        mission.setDescription(request.description());

        return missionDto(
                interventions.saveAndFlush(mission)
        );
    }

    @DeleteMapping("/interventions/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void supprimerMission(@PathVariable Long id) {
        var mission = lockMission(id);
        requireEditable(mission);

        interventions.delete(mission);
        interventions.flush();
    }

    @PostMapping("/interventions/{id}/assign")
    public MissionDto attribuer(
            @PathVariable Long id,
            @Valid @RequestBody AssignRequest request
    ) {
        var mission = lockMission(id);
        requireEditable(mission);

        if (request.chauffeurId() == null) {
            mission.setUtilisateur(null);
            mission.setStatut("EN_ATTENTE");
        } else {
            var chauffeur = requireDriver(request.chauffeurId());

            if (!chauffeur.isActif()) {
                throw problem(
                        HttpStatus.CONFLICT,
                        "Ce chauffeur est désactivé."
                );
            }

            mission.setUtilisateur(chauffeur);
            mission.setStatut("AFFECTEE");
        }

        return missionDto(
                interventions.saveAndFlush(mission)
        );
    }

    // ---------------- OUTILS ----------------

    private UtilisateurEntity requireDriver(Long id) {
        return utilisateurs.findByIdAndRole(id, Role.CHAUFFEUR)
                .orElseThrow(
                        () -> problem(
                                HttpStatus.NOT_FOUND,
                                "Chauffeur introuvable."
                        )
                );
    }

    private InterventionEntity requireMission(Long id) {
        return interventions.findById(id)
                .orElseThrow(
                        () -> problem(
                                HttpStatus.NOT_FOUND,
                                "Intervention introuvable."
                        )
                );
    }

    private InterventionEntity lockMission(Long id) {
        return interventions.lockById(id).orElseThrow(() -> problem(HttpStatus.NOT_FOUND, "Intervention introuvable."));
    }

    private static boolean editable(InterventionEntity mission) {
        return "EN_ATTENTE".equals(mission.getStatut())
                || "AFFECTEE".equals(mission.getStatut());
    }

    private static void requireEditable(
            InterventionEntity mission
    ) {
        if (!editable(mission)) {
            throw problem(
                    HttpStatus.CONFLICT,
                    "Cette intervention a déjà été exécutée"
                    + " ou démarrée. Son historique est protégé."
            );
        }
    }

    private static DriverDto driverDto(
            UtilisateurEntity chauffeur
    ) {
        return new DriverDto(
                chauffeur.getId(),
                chauffeur.getNom(),
                chauffeur.getEmail(),
                chauffeur.isActif()
        );
    }

    private static MissionDto missionDto(
            InterventionEntity mission
    ) {
        var utilisateur = mission.getUtilisateur();

        boolean chauffeur = utilisateur != null
                && utilisateur.getRole() == Role.CHAUFFEUR;

        return new MissionDto(
                mission.getId(),
                mission.getDestinationNom() == null
                        ? "Destination non renseignée"
                        : mission.getDestinationNom(),
                mission.getDestinationCode(),
                mission.getDescription(),
                mission.getDateCreation(),
                mission.getStatut(),
                chauffeur ? utilisateur.getId() : null,
                chauffeur ? utilisateur.getNom() : null,
                editable(mission)
        );
    }

    private static String normalizeEmail(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    private static ResponseStatusException problem(
            HttpStatus status,
            String message
    ) {
        return new ResponseStatusException(status, message);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, String>> conflit() {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Map.of(
                        "message",
                        "Conflit en base : email déjà utilisé"
                        + " ou données liées à un autre enregistrement."
                ));
    }
}