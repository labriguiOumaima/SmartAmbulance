package ma.pfa.ambulance.service;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Destinations réellement prises en charge par le réseau de démonstration. */
public final class DestinationCatalogue {
    public static final String CODE = "SOINS_DEMO";
    public static final String NOM = "Point de soins du scénario SUMO";
    public static final String TRONCON = "588802766#1";
    private DestinationCatalogue() {}
    public record Destination(String code, String nom) {}
    public static List<Destination> all() {
        return List.of(new Destination(CODE, NOM));
    }
    public static String name(String code) {
        if (!CODE.equals(code)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Choisissez une destination prise en charge par la simulation.");
        return NOM;
    }
}
