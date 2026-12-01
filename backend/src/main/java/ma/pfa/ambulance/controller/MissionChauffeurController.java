package ma.pfa.ambulance.controller;

import java.util.List;
import ma.pfa.ambulance.service.MissionExecutionService;
import ma.pfa.ambulance.service.DestinationCatalogue;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
public class MissionChauffeurController {
    private final MissionExecutionService missions;
    public MissionChauffeurController(MissionExecutionService missions) { this.missions = missions; }
    @GetMapping("/api/chauffeur/missions")
    public List<MissionExecutionService.Mission> assigned(Authentication auth) { return missions.assigned(auth); }
    @GetMapping("/api/destinations")
    public List<DestinationCatalogue.Destination> destinations() { return DestinationCatalogue.all(); }
}
