package ma.pfa.ambulance.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import ma.pfa.ambulance.service.MonCompteService;
import ma.pfa.ambulance.service.MonCompteService.Modification;
import ma.pfa.ambulance.service.MonCompteService.Resultat;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

@RestController
public class MonCompteController {
    private final MonCompteService comptes;

    public MonCompteController(MonCompteService comptes) { this.comptes = comptes; }

    @PatchMapping("/api/auth/me")
    public Resultat modifier(Authentication authentication, @Valid @RequestBody Modification modification,
                             HttpServletRequest request) {
        var result = comptes.modifier(authentication.getName(), modification);
        // La transaction est validée avant de déconnecter la session dont les identifiants ont changé.
        if (result.reconnexionRequise()) {
            var session = request.getSession(false);
            if (session != null) session.invalidate();
            SecurityContextHolder.clearContext();
        }
        return result;
    }
}
