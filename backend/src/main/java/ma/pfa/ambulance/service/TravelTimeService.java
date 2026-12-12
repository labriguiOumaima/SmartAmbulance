package ma.pfa.ambulance.service;

import java.time.Instant;
import java.time.Duration;
import java.net.http.HttpClient;
import java.util.List;
import java.util.Map;
import ma.pfa.ambulance.dto.Point;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

@Service
public class TravelTimeService {
    public record Prediction(int travelTimeInSeconds, int trafficDelayInSeconds,
                             int lengthInMeters, String estimatedAt) {}
    private final String key;
    private final RestClient client;

    public TravelTimeService(@Value("${tomtom.api.key:}") String key) {
        this.key = key;
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(4)).build());
        factory.setReadTimeout(Duration.ofSeconds(8));
        this.client = RestClient.builder().requestFactory(factory)
                .baseUrl("https://api.tomtom.com").build();
    }

    public Prediction predict(Point origin, Point destination) {
        if (key.isBlank()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "Clé TomTom non configurée (TOMTOM_API_KEY).");
        validate(origin); validate(destination);
        try {
            Map<?, ?> body = client.get().uri(b -> b
                    .path("/maps/orbis/routing/calculateRoute/{locations}/json")
                    .queryParam("apiVersion", 2).queryParam("traffic", "live")
                    .queryParam("key", "{key}")
                    .build(origin.lat() + "," + origin.lng() + ":" + destination.lat() + "," + destination.lng(), key))
                    .retrieve().body(Map.class);
            return parse(body);
        } catch (RuntimeException ex) {
            // Ne pas exposer les exceptions HTTP : elles peuvent contenir la clé.
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Estimation TomTom indisponible. Vérifie la clé, le quota ou la connexion.");
        }
    }

    static void validate(Point p) {
        if (p == null || !Double.isFinite(p.lat()) || !Double.isFinite(p.lng())
                || Math.abs(p.lat()) > 90 || Math.abs(p.lng()) > 180)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Coordonnées invalides.");
    }

    static Prediction parse(Map<?, ?> body) {
        if (body == null || !(body.get("routes") instanceof List<?> routes) || routes.isEmpty()
                || !(routes.get(0) instanceof Map<?, ?> route)
                || !(route.get("summary") instanceof Map<?, ?> summary))
            throw new IllegalArgumentException("Réponse sans itinéraire.");
        return new Prediction(metric(summary, "travelTimeInSeconds"),
                metric(summary, "trafficDelayInSeconds"), metric(summary, "lengthInMeters"), Instant.now().toString());
    }

    private static int metric(Map<?, ?> summary, String name) {
        if (!(summary.get(name) instanceof Number n) || !Double.isFinite(n.doubleValue())
                || n.doubleValue() < 0 || n.doubleValue() > Integer.MAX_VALUE
                || n.doubleValue() != n.intValue()) throw new IllegalArgumentException("Mesure invalide : " + name);
        return n.intValue();
    }
}
