package ma.pfa.ambulance.service;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import jakarta.validation.constraints.*;
import ma.pfa.ambulance.controller.AuthController.CompteResponse;
import ma.pfa.ambulance.repository.UtilisateurRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class MonCompteService {
    private final UtilisateurRepository repository;
    private final PasswordEncoder encoder;

    public MonCompteService(UtilisateurRepository repository, PasswordEncoder encoder) {
        this.repository = repository;
        this.encoder = encoder;
    }

    public record Modification(
            @NotBlank @Size(max = 100) String nom,
            @NotBlank @Email @Size(max = 254) String email,
            @Size(max = 1024) String currentPassword,
            @Size(max = 72) String newPassword
    ) {}

    public record Resultat(CompteResponse compte, boolean reconnexionRequise) {}

    @Transactional
    public Resultat modifier(String authenticatedEmail, Modification request) {
        // L'identité vient uniquement de la session, jamais d'un identifiant envoyé par le navigateur.
        var account = repository.findByEmail(authenticatedEmail)
                .filter(a -> a.isActif())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Session à renouveler."));
        String email = request.email().strip().toLowerCase(Locale.ROOT);
        boolean emailChanged = !email.equals(account.getEmail());
        boolean passwordChanged = request.newPassword() != null && !request.newPassword().isEmpty();

        if (emailChanged || passwordChanged) {
            if (request.currentPassword() == null || request.currentPassword().isEmpty()
                    || request.currentPassword().getBytes(StandardCharsets.UTF_8).length > 72
                    || !encoder.matches(request.currentPassword(), account.getMotDePasseHash())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le mot de passe actuel est incorrect.");
            }
        }
        if (passwordChanged && (request.newPassword().length() < 8 || request.newPassword().isBlank()
                || request.newPassword().getBytes(StandardCharsets.UTF_8).length > 72)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Le nouveau mot de passe doit contenir au moins 8 caractères et au maximum 72 octets.");
        }
        if (emailChanged && repository.existsByEmailAndIdNot(email, account.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cette adresse e-mail est déjà utilisée.");
        }
        account.setNom(request.nom());
        account.setEmail(email);
        if (passwordChanged) account.setMotDePasseHash(encoder.encode(request.newPassword()));
        try {
            repository.saveAndFlush(account);
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cette adresse e-mail est déjà utilisée.", e);
        }
        return new Resultat(CompteResponse.from(account), emailChanged || passwordChanged);
    }
}
