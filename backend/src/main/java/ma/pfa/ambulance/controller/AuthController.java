package ma.pfa.ambulance.controller;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import ma.pfa.ambulance.entity.UtilisateurEntity;
import ma.pfa.ambulance.entity.UtilisateurEntity.Role;
import ma.pfa.ambulance.repository.UtilisateurRepository;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.csrf.CsrfToken;

import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class AuthController {

    private final UtilisateurRepository repository;
    private final PasswordEncoder encoder;

    public AuthController(
            UtilisateurRepository repository,
            PasswordEncoder encoder
    ) {
        this.repository = repository;
        this.encoder = encoder;
    }

    public record InscriptionRequest(
            @NotBlank
            @Size(max = 100)
            String nom,

            @NotBlank
            @Email
            @Size(max = 254)
            String email,

            @NotBlank
            @Size(min = 8, max = 72)
            String password
    ) {}

    public record CompteResponse(
            Long id,
            String nom,
            String email,
            Role role
    ) {
        public static CompteResponse from(
                UtilisateurEntity utilisateur
        ) {
            return new CompteResponse(
                    utilisateur.getId(),
                    utilisateur.getNom(),
                    utilisateur.getEmail(),
                    utilisateur.getRole()
            );
        }
    }

    public record CsrfResponse(
            String headerName,
            String token
    ) {}

    @GetMapping("/api/auth/csrf")
    public CsrfResponse csrf(CsrfToken token) {
        return new CsrfResponse(
                token.getHeaderName(),
                token.getToken()
        );
    }

    @PostMapping("/api/auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    public CompteResponse inscrire(
            @Valid @RequestBody InscriptionRequest request
    ) {
        String email = request.email()
                .strip()
                .toLowerCase(Locale.ROOT);

        if (request.password().getBytes(
                StandardCharsets.UTF_8
        ).length > 72) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Mot de passe trop long pour BCrypt."
            );
        }

        if (repository.existsByEmail(email)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Cet email est déjà utilisé."
            );
        }

        // L'inscription publique crée uniquement des chauffeurs.
        var utilisateur = new UtilisateurEntity(
                request.nom(),
                email,
                encoder.encode(request.password()),
                Role.CHAUFFEUR
        );

        try {
            return CompteResponse.from(
                    repository.saveAndFlush(utilisateur)
            );

        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Impossible de créer ce compte : email déjà utilisé.",
                    e
            );
        }
    }

    @GetMapping("/api/auth/me")
    public CompteResponse monCompte(Authentication authentication) {
        return repository.findByEmail(authentication.getName())
                .map(CompteResponse::from)
                .orElseThrow(
                        () -> new ResponseStatusException(
                                HttpStatus.UNAUTHORIZED,
                                "Compte introuvable."
                        )
                );
    }

    @GetMapping("/api/admin/utilisateurs")
    public List<CompteResponse> utilisateurs() {
        return repository.findAll(Sort.by("email"))
                .stream()
                .map(CompteResponse::from)
                .toList();
    }
}