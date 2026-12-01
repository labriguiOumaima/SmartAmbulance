package ma.pfa.ambulance.controller;

import java.time.Instant;
import java.util.*;

import ma.pfa.ambulance.entity.InterventionEntity;
import ma.pfa.ambulance.repository.InterventionRepository;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/historique/interventions")
public class HistoriqueController {

    private final InterventionRepository repository;

    public HistoriqueController(
            InterventionRepository repository
    ) {
        this.repository = repository;
    }

    public record HistoriqueResponse(
            Long id,
            String statut,
            boolean detourApplique,
            double tempsSimulation,
            String destinationNom,
            String description,
            Double latitudeFinale,
            Double longitudeFinale,
            Instant dateCreation,
            Long utilisateurId,
            String utilisateurNom
    ) {
        public static HistoriqueResponse from(
                InterventionEntity intervention
        ) {
            var utilisateur = intervention.getUtilisateur();

            return new HistoriqueResponse(
                    intervention.getId(),
                    intervention.getStatut(),
                    intervention.isDetourApplique(),
                    intervention.getTempsSimulation(),
                    intervention.getDestinationNom(),
                    intervention.getDescription(),
                    intervention.getLatitudeFinale(),
                    intervention.getLongitudeFinale(),
                    intervention.getDateCreation(),
                    utilisateur == null ? null : utilisateur.getId(),
                    utilisateur == null ? null : utilisateur.getNom()
            );
        }
    }

    @GetMapping
    public List<HistoriqueResponse> lister(
            Authentication authentication
    ) {
        var list = admin(authentication)
                ? repository.findAllByOrderByDateCreationDesc()
                : repository
                    .findAllByUtilisateur_EmailOrderByDateCreationDesc(
                            authentication.getName()
                    );

        return list.stream()
                .map(HistoriqueResponse::from)
                .toList();
    }

    @GetMapping("/{id}")
    public HistoriqueResponse consulter(
            @PathVariable Long id,
            Authentication authentication
    ) {
        var intervention = admin(authentication)
                ? repository.findById(id)
                : repository.findByIdAndUtilisateur_Email(
                        id, authentication.getName()
                );

        return intervention.map(HistoriqueResponse::from)
                .orElseThrow(
                        () -> new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Intervention introuvable."
                        )
                );
    }

    private boolean admin(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .anyMatch(
                        a -> "ROLE_ADMIN".equals(a.getAuthority())
                );
    }
}