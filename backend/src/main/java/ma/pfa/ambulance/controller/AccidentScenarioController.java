package ma.pfa.ambulance.controller;

import ma.pfa.ambulance.simulation.AccidentSimulationService;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.core.Authentication;

@RestController
@RequestMapping("/api/simulation/accident")
public class AccidentScenarioController {
    private final AccidentSimulationService simulation;
    public AccidentScenarioController(AccidentSimulationService simulation) { this.simulation = simulation; }

    @PostMapping("/executer")
    public AccidentSimulationService.Result executer(
            @RequestParam Long interventionId,
            @RequestParam(defaultValue = "true") boolean detour,
            @RequestParam(defaultValue = "false") boolean gui,
            @RequestParam(defaultValue = "0") int delaiMs) {
        return simulation.run(interventionId, detour, gui, delaiMs);
    }

    @GetMapping("/etat")
    public AccidentSimulationService.State etat(Authentication authentication) { return simulation.state(authentication); }
}
