package ma.pfa.ambulance.simulation;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import ma.pfa.ambulance.dto.Point;
import ma.pfa.ambulance.service.ReseauSumoService;
import org.w3c.dom.Element;

/** Un incident par essai. Le générateur et le détecteur ne partagent pas son emplacement. */
public final class IncidentsAleatoires {
    private IncidentsAleatoires() {}

    public record Mesure(String id, String voie, double position, double vitesse, int arret, Point gps) {}
    public record Blocage(String troncon, Point position, int detecteA, String type) {}
    private record Voie(String id, int index, double longueur, boolean passager) {}

    private static final class Reseau {
        final Map<String, List<Voie>> voies = new TreeMap<>();
        final Map<String, Voie> parId = new HashMap<>();
        Reseau(Path path) throws IOException {
            try {
                var factory = DocumentBuilderFactory.newInstance();
                factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
                factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
                var document = factory.newDocumentBuilder().parse(path.toFile());
                var edges = document.getElementsByTagName("edge");
                for (int i = 0; i < edges.getLength(); i++) {
                    var edge = (Element) edges.item(i);
                    String id = edge.getAttribute("id");
                    if (id.startsWith(":")) continue;
                    var lanes = edge.getElementsByTagName("lane");
                    var result = new ArrayList<Voie>();
                    for (int j = 0; j < lanes.getLength(); j++) {
                        var lane = (Element) lanes.item(j);
                        if (!allowed(lane, "emergency")) continue;
                        var value = new Voie(lane.getAttribute("id"),
                                Integer.parseInt(lane.getAttribute("index")),
                                Double.parseDouble(lane.getAttribute("length")), allowed(lane, "passenger"));
                        result.add(value);
                        parId.put(value.id(), value);
                    }
                    if (!result.isEmpty()) voies.put(id, List.copyOf(result));
                }
            } catch (Exception e) {
                throw new IOException("Lecture des voies d'incident impossible.", e);
            }
        }
        private static boolean allowed(Element lane, String vehicleClass) {
            var allow = Arrays.asList(lane.getAttribute("allow").strip().split("\\s+"));
            var disallow = Arrays.asList(lane.getAttribute("disallow").strip().split("\\s+"));
            return (!lane.hasAttribute("allow") || allow.contains("all") || allow.contains(vehicleClass))
                    && !disallow.contains("all") && !disallow.contains(vehicleClass);
        }
    }

    public static final class Generateur {
        private final Path network;
        private final Reseau reseau;
        private final ReseauSumoService routing;
        private final Random random;
        private final int delai;
        private boolean programmed;
        private boolean absenceLogged;

        public Generateur(Path network, ReseauSumoService routing, int seed) throws IOException {
            this.network = network;
            this.reseau = new Reseau(network);
            this.routing = routing;
            this.random = new Random(seed);
            this.delai = 4 + random.nextInt(8);
        }

        public void update(TraciClient client, int now, double departed, String destination) throws IOException {
            if (programmed || now - departed < delai) return;
            String road = client.road("AMBULANCE");
            if (road.startsWith(":")) return;
            var route = client.route("AMBULANCE");
            int index = client.routeIndex("AMBULANCE");
            if (index < 0 || index >= route.size()) return;
            var candidates = new ArrayList<String>();
            double ahead = -client.lanePosition("AMBULANCE");
            for (int i = index; i < route.size(); i++) {
                String edge = route.get(i);
                var lanes = reseau.voies.getOrDefault(edge, List.of());
                double edgeLength = lanes.stream().mapToDouble(Voie::longueur).max().orElse(0);
                if (i > index + 1 && ahead >= 300 && !edge.equals(destination)
                        && !lanes.isEmpty() && lanes.stream().allMatch(v ->
                        v.passager() && v.longueur() >= 70 && v.index() <= 127)) {
                    candidates.add(edge);
                }
                ahead += edgeLength;
            }
            Collections.shuffle(candidates, random);
            for (String edge : candidates) {
                // Valide le terrain d'essai : il existe un détour avant de créer le blocage.
                // Cette route n'est ni appliquée ni communiquée au détecteur.
                if (routing.calculerDetour(network, road, destination, edge).isEmpty()) continue;
                String routeId = "incident-route-" + UUID.randomUUID();
                client.addRoute(routeId, List.of(edge));
                double fraction = 0.45 + random.nextDouble() * 0.10;
                int n = 0;
                for (Voie lane : reseau.voies.get(edge)) {
                    client.addStoppedVehicle("incident-" + UUID.randomUUID(), routeId, edge,
                            lane.index(), lane.longueur() * fraction, 600);
                    n++;
                }
                programmed = true;
                System.out.printf("GENERATEUR | t=%d | INCIDENT_PROGRAMME | troncon=%s | vehicules=%d%n", now, edge, n);
                return;
            }
            if (!absenceLogged) {
                System.out.printf("GENERATEUR | t=%d | aucun troncon eligible avec un detour : aucun incident force%n", now);
                absenceLogged = true;
            }
        }
    }

    public static final class Detecteur {
        private static final int CONFIRMATION = 8;
        private record Observation(String voie, double position, int depuis) {}
        private final Reseau reseau;
        private final Map<String, Observation> observations = new HashMap<>();
        private Blocage confirmed;

        public Detecteur(Path network) throws IOException { reseau = new Reseau(network); }

        public Optional<Blocage> update(TraciClient client, List<String> ids, int now) throws IOException {
            if (confirmed != null) return Optional.of(confirmed);
            var readings = new ArrayList<Mesure>();
            for (String id : ids) {
                if ("AMBULANCE".equals(id)) continue;
                double speed = client.speed(id);
                if (speed > 0.1) continue;
                int stop = client.stopState(id);
                if (stop != 1) continue;
                readings.add(new Mesure(id, client.lane(id), client.lanePosition(id), speed, stop, client.position(id)));
            }
            return observe(readings, now);
        }

        public Optional<Blocage> observe(List<Mesure> readings, int now) {
            if (confirmed != null) return Optional.of(confirmed);
            var seen = new HashSet<String>();
            var immobilised = new HashMap<String, Point>();
            for (Mesure reading : readings) {
                if ("AMBULANCE".equals(reading.id()) || reading.vitesse() > 0.1 || reading.arret() != 1) continue;
                Voie lane = reseau.parId.get(reading.voie());
                if (lane == null) continue;
                double pos = reading.position();
                if (pos < 20 || pos > lane.longueur() - 20) continue;
                seen.add(reading.id());
                Observation previous = observations.get(reading.id());
                if (previous == null || !previous.voie().equals(reading.voie()) || Math.abs(previous.position() - pos) > 2) {
                    previous = new Observation(reading.voie(), pos, now);
                    observations.put(reading.id(), previous);
                }
                if (now - previous.depuis() >= CONFIRMATION) immobilised.put(reading.voie(), reading.gps());
            }
            observations.keySet().retainAll(seen);
            for (var entry : reseau.voies.entrySet()) {
                List<Voie> lanes = entry.getValue();
                if (!lanes.stream().allMatch(v -> immobilised.containsKey(v.id()))) continue;
                double lat = lanes.stream().mapToDouble(v -> immobilised.get(v.id()).lat()).average().orElseThrow();
                double lng = lanes.stream().mapToDouble(v -> immobilised.get(v.id()).lng()).average().orElseThrow();
                confirmed = new Blocage(entry.getKey(), new Point(lat, lng), now, "BLOCAGE_DETECTE");
                System.out.printf("DETECTION | t=%d | BLOCAGE_CONFIRME | troncon=%s | voies=%d | immobilite>=%ds%n",
                        now, confirmed.troncon(), lanes.size(), CONFIRMATION);
                return Optional.of(confirmed);
            }
            return Optional.empty();
        }
    }
}
