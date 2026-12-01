package ma.pfa.ambulance.controller;

import ma.pfa.ambulance.simulation.FeuSceneService;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/simulation/feu")
public class FeuSceneController {

    private final FeuSceneService service;

    public FeuSceneController(FeuSceneService service) {
        this.service = service;
    }

    @GetMapping("/scene")
    public FeuSceneService.Scene scene(
            Authentication authentication
    ) {
        return service.scene(authentication);
    }

    @PostMapping("/executer")
    public FeuSceneService.Scene executer(
            @RequestParam Long interventionId,
            @RequestParam(defaultValue = "true")
            boolean priorite,

            @RequestParam(defaultValue = "500")
            int delaiMs,

            @RequestParam(required = false) Integer graine,
            Authentication authentication
    ) {
        return service.run(
                interventionId,
                priorite,
                delaiMs,
                authentication,
                graine
        );
    }
}