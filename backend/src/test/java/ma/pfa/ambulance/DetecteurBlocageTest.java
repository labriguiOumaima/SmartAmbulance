package ma.pfa.ambulance;

import java.nio.file.*;
import java.util.List;
import ma.pfa.ambulance.dto.Point;
import ma.pfa.ambulance.simulation.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;


class DetecteurBlocageTest {
    @TempDir Path temp;

    IncidentsAleatoires.Detecteur detector;
    IncidentsAleatoires.Mesure a, b;
    private IncidentsAleatoires.Mesure reading(String id, String lane, double speed, int stop) {
        return new IncidentsAleatoires.Mesure(id, lane, 50, speed, stop, new Point(33.59, -7.63));
    }
    @BeforeEach void prepare() throws Exception {
        Path net = temp.resolve("net.xml");
        Files.writeString(net, """
                <net><edge id="route-test">
                  <lane id="route-test_0" index="0" length="100" allow="emergency passenger"/>
                  <lane id="route-test_1" index="1" length="100" allow="emergency passenger"/>
                </edge></net>
                """);
        detector = new IncidentsAleatoires.Detecteur(net);
        a = reading("vehicule-a", "route-test_0", 0, 1);
        b = reading("vehicule-b", "route-test_1", 0, 1);
    }
    @Test void observesAllLanesForEightSecondsWithoutKnowingTheGenerator() throws Exception {
        assertTrue(detector.observe(List.of(a, b), 10).isEmpty());
        assertTrue(detector.observe(List.of(a, b), 17).isEmpty());
        var block = detector.observe(List.of(a, b), 18).orElseThrow();
        assertEquals("route-test", block.troncon());
        assertEquals(18, block.detecteA());
    }
    @Test void redLightQueuesAreNotReportedAsAccidents() throws Exception {
        a = reading(a.id(), a.voie(), 0, 0);
        b = reading(b.id(), b.voie(), 0, 0);
        assertTrue(detector.observe(List.of(a, b), 0).isEmpty());
        assertTrue(detector.observe(List.of(a, b), 100).isEmpty());
    }
    @Test void parkingAndBusStopsAreExcluded() throws Exception {
        a = reading(a.id(), a.voie(), 0, 3);
        b = reading(b.id(), b.voie(), 0, 17);
        assertTrue(detector.observe(List.of(a, b), 0).isEmpty());
        assertTrue(detector.observe(List.of(a, b), 100).isEmpty());
    }
    @Test void oneBlockedLaneDoesNotCloseTheWholeRoad() throws Exception {
        assertTrue(detector.observe(List.of(a), 0).isEmpty());
        assertTrue(detector.observe(List.of(a), 100).isEmpty());
    }
    @Test void movingAgainResetsTheObservationPeriod() throws Exception {
        detector.observe(List.of(a, b), 0);
        a = reading(a.id(), a.voie(), 5, 1);
        detector.observe(List.of(a, b), 7);
        a = reading(a.id(), a.voie(), 0, 1);
        assertTrue(detector.observe(List.of(a, b), 8).isEmpty());
        assertTrue(detector.observe(List.of(a, b), 15).isEmpty());
        assertTrue(detector.observe(List.of(a, b), 16).isPresent());
    }
}
