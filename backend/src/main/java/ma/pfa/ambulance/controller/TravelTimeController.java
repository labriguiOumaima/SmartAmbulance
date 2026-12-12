package ma.pfa.ambulance.controller;

import ma.pfa.ambulance.service.TravelTimeService;
import ma.pfa.ambulance.simulation.FeuSceneService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/chauffeur/travel-time")
public class TravelTimeController {
    private final FeuSceneService scenes;
    private final TravelTimeService travel;
    private Long cachedMission;
    private TravelTimeService.Prediction cached;
    private long lastAttempt;
    private boolean failed;

    public TravelTimeController(FeuSceneService scenes, TravelTimeService travel) {
        this.scenes = scenes; this.travel = travel;
    }

    @GetMapping
    public synchronized TravelTimeService.Prediction predict(Authentication authentication) {
        var scene = scenes.scene(authentication);
        if (!"EN_ROUTE".equals(scene.statut()) || scene.ambulance() == null || scene.route().isEmpty())
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Aucune mission en déplacement.");
        if (!java.util.Objects.equals(cachedMission, scene.interventionId())) {
            cachedMission = scene.interventionId(); cached = null; lastAttempt = 0; failed = false;
        }
        long now = System.currentTimeMillis();
        if (now - lastAttempt < 30_000) {
            if (failed) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Estimation indisponible. Nouvelle tentative dans 30 secondes.");
            if (cached != null) return cached;
        }
        lastAttempt = now;
        try {
            cached = travel.predict(scene.ambulance().position(), scene.route().get(scene.route().size() - 1));
            failed = false;
            return cached;
        } catch (RuntimeException ex) { failed = true; throw ex; }
    }
}
