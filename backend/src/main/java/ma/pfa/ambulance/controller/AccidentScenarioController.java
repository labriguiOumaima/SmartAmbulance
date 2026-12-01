package ma.pfa.ambulance.controller;

import ma.pfa.ambulance.simulation.AccidentSimulationService;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/simulation/accident")
public class AccidentScenarioController {
    private final AccidentSimulationService simulation;
    public AccidentScenarioController(AccidentSimulationService simulation) { this.simulation = simulation; }

    @PostMapping("/executer")
    public AccidentSimulationService.Result executer(
            @RequestParam(defaultValue = "true") boolean detour,
            @RequestParam(defaultValue = "false") boolean gui,
            @RequestParam(defaultValue = "0") int delaiMs) {
        return simulation.run(detour, gui, delaiMs);
    }

    @GetMapping("/etat")
    public AccidentSimulationService.State etat() { return simulation.state(); }
}
