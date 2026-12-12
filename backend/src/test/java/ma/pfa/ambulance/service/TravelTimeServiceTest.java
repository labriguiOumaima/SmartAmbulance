package ma.pfa.ambulance.service;

import java.util.List;
import java.util.Map;
import ma.pfa.ambulance.dto.Point;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

class TravelTimeServiceTest {
    @Test void readsPrediction() {
        var result = TravelTimeService.parse(Map.of("routes", List.of(Map.of("summary", Map.of(
                "travelTimeInSeconds", 780, "trafficDelayInSeconds", 120, "lengthInMeters", 6500)))));
        assertEquals(780, result.travelTimeInSeconds());
        assertEquals(120, result.trafficDelayInSeconds());
        assertEquals(6500, result.lengthInMeters());
        assertNotNull(result.estimatedAt());
    }
    @Test void rejectsMissingRoute() {
        assertThrows(IllegalArgumentException.class, () -> TravelTimeService.parse(Map.of("routes", List.of())));
    }
    @Test void rejectsInvalidCoordinates() {
        assertThrows(ResponseStatusException.class, () -> TravelTimeService.validate(new Point(91, 0)));
    }
    @Test void missingKeyDoesNotCallNetwork() {
        var ex = assertThrows(ResponseStatusException.class, () -> new TravelTimeService("")
                .predict(new Point(33.58, -7.62), new Point(33.59, -7.61)));
        assertEquals(503, ex.getStatusCode().value());
    }
}
