package ma.pfa.ambulance.service;

import java.io.IOException;
import ma.pfa.ambulance.dto.Point;
import ma.pfa.ambulance.simulation.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class SumoService {
    private final SumoConfiguration config;
    public SumoService(SumoConfiguration config) { this.config = config; }

    public synchronized PositionAmbulance lirePremierePosition() {
        try (var session = SumoSession.open(config, false)) {
            var client = session.client();
            for (int second = 1; second <= 300; second++) {
                client.step(second);
                if (client.vehicles().contains("AMBULANCE"))
                    return new PositionAmbulance("AMBULANCE", second, client.position("AMBULANCE"));
            }
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "L'ambulance n'est pas apparue avant 300 s.");
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Échange avec SUMO impossible : " + e.getMessage(), e);
        }
    }
    public record PositionAmbulance(String id, double tempsSimulation, Point position) {}
}
