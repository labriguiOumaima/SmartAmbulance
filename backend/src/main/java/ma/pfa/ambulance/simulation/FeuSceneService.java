package ma.pfa.ambulance.simulation;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import ma.pfa.ambulance.dto.Point;
import ma.pfa.ambulance.service.ReseauSumoService;
import ma.pfa.ambulance.service.DestinationCatalogue;
import ma.pfa.ambulance.service.MissionExecutionService;
import ma.pfa.ambulance.service.MissionExecutionService.Started;
import ma.pfa.ambulance.simulation.IncidentsAleatoires.Blocage;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Suivi SUMO : trafic, feux, génération d'un incident et détection indépendante. */
@Service
public class FeuSceneService {
    private static final String AMBULANCE = "AMBULANCE";
    private static final String DESTINATION = DestinationCatalogue.TRONCON;

    public record Vehicule(String id, Point position, double vitesse) {}
    public record Feu(String id, int index, Point position, String etat, boolean prioritaire, Double distance) {}
    public record Scene(String statut, int tempsSimulation, Double depart, Double arriveeSoins,
                        boolean prioriteActivee, Long interventionId, List<Point> route,
                        Vehicule ambulance, List<Vehicule> vehicules, List<Feu> feux, String erreur,
                        boolean detourApplique, List<Blocage> blocages, List<Point> routeInitiale,
                        String message, Integer graine) {}
    private record OwnedScene(Started mission, Scene scene) {}

    private final SumoConfiguration config;
    private final ReseauSumoService routing;
    private final MissionExecutionService missions;
    private final SimulationCoordinator coordinator;
    private volatile OwnedScene current = new OwnedScene(null, new Etat(false, null).snapshot());

    public FeuSceneService(SumoConfiguration config, ReseauSumoService routing,
                           MissionExecutionService missions, SimulationCoordinator coordinator) {
        this.config = config; this.routing = routing; this.missions = missions; this.coordinator = coordinator;
    }

    public Scene scene(Authentication authentication) {
        OwnedScene snapshot = current;
        return missions.visible(snapshot.mission(), authentication)
                ? snapshot.scene() : new Etat(false, null).snapshot();
    }

    public Scene run(Long interventionId, boolean priorite, int delayMs, Authentication authentication) {
        return run(interventionId, priorite, delayMs, authentication, null);
    }

    public Scene run(Long interventionId, boolean priorite, int delayMs, Authentication authentication, Integer graine) {
        if (delayMs < 0 || delayMs > 1000) throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST, "delaiMs doit être entre 0 et 1000.");
        if (graine != null && graine < 0) throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST, "La graine doit être positive ou nulle.");
        if (!coordinator.acquire()) throw new ResponseStatusException(
                HttpStatus.CONFLICT, "Une simulation est déjà en cours.");
        Started mission = null;
        Path output = null;
        var state = new Etat(priorite, interventionId);
        state.graine = graine == null ? ThreadLocalRandom.current().nextInt(Integer.MAX_VALUE) : graine;
        try {
            mission = missions.start(interventionId, authentication);
            state.statut = "DEMARRAGE";
            state.message = "Préparation de la mission.";
            publish(mission, state);
            System.out.printf("SIMULATION | mission=%d | graine=%d%n", mission.id(), state.graine);
            var prepared = FeuScenarioFactory.prepare(config, state.graine);
            var network = new NetworkScene(prepared.network());
            var generator = new IncidentsAleatoires.Generateur(prepared.network(), routing, state.graine);
            var detector = new IncidentsAleatoires.Detecteur(prepared.network());
            boolean arrived = false;
            String road = null;
            try (var session = SumoSession.open(config, false, prepared.scenario())) {
                output = session.output();
                TraciClient client = session.client();
                var priority = new PrioriteFeux(client, prepared.network());
                for (int second = 1; second <= 1200; second++) {
                    client.step(second);
                    state.temps = second;
                    if (client.teleported().contains(AMBULANCE)) throw new IOException(
                            "Ambulance téléportée : essai non valide.");
                    if (client.arrived().contains(AMBULANCE)) {
                        if (state.ambulance == null || state.soins == null || !DESTINATION.equals(road))
                            throw new IOException("Arrivée sans arrêt confirmé aux soins.");
                        if (priorite) priority.finish(second);
                        state.feux = network.lights(client, List.of());
                        state.ambulance = new Vehicule(AMBULANCE, state.ambulance.position(), 0);
                        arrived = true;
                        break;
                    }
                    var ids = client.vehicles();
                    if (!ids.contains(AMBULANCE)) {
                        if (state.depart != null) throw new IOException("Ambulance disparue sans arrivée.");
                        state.statut = "ATTENTE_DEPART";
                        if (second % 10 == 0) publish(mission, state);
                        continue;
                    }
                    road = client.road(AMBULANCE);
                    if (state.depart == null) {
                        state.depart = (double) second;
                        var route = routing.calculerDetour(prepared.network(), road, DESTINATION, "")
                                .orElseThrow(() -> new IOException("Aucun trajet A* disponible."));
                        client.setRoute(AMBULANCE, route);
                        state.route = network.geometry(client, route);
                        state.routeInitiale = state.route;
                        state.message = "L'ambulance suit le trajet calculé. Surveillance du trafic active.";
                    }
                    // Le générateur agit dans SUMO, sans fournir sa cible au détecteur.
                    generator.update(client, second, state.depart, DESTINATION);
                    Optional<Blocage> detected = detector.update(client, ids, second);
                    if (detected.isPresent()) {
                        Blocage blockage = detected.get();
                        state.blocages = List.of(blockage);
                        if (!state.detour && !road.startsWith(":")) {
                            var route = client.route(AMBULANCE);
                            int index = client.routeIndex(AMBULANCE);
                            if (index >= 0 && route.subList(index, route.size()).contains(blockage.troncon())) {
                                var detour = routing.calculerDetour(prepared.network(), road, DESTINATION, blockage.troncon())
                                        .orElseThrow(() -> new IOException("Blocage détecté mais aucun détour praticable."));
                                client.setRoute(AMBULANCE, detour);
                                state.route = network.geometry(client, detour);
                                state.detour = true;
                                state.message = "Blocage détecté sur le trajet. Un nouvel itinéraire a été calculé automatiquement.";
                                System.out.printf("REACTION | t=%d | DETOUR_APPLIQUE | troncon_evite=%s%n", second, blockage.troncon());
                            }
                        }
                    }
                    if (priorite) priority.update(AMBULANCE, second);
                    state.ambulance = new Vehicule(AMBULANCE, client.position(AMBULANCE), client.speed(AMBULANCE));
                    if (state.soins == null && DESTINATION.equals(road) && client.atCareStop(AMBULANCE))
                        state.soins = (double) second;
                    var traffic = new ArrayList<Vehicule>();
                    for (String id : ids) if (!AMBULANCE.equals(id))
                        traffic.add(new Vehicule(id, client.position(id), client.speed(id)));
                    state.vehicules = List.copyOf(traffic);
                    state.feux = network.lights(client, client.nextLights(AMBULANCE));
                    state.statut = state.soins == null ? "EN_ROUTE" : "AU_POINT_DE_SOINS";
                    publish(mission, state);
                    if (delayMs > 0) Thread.sleep(delayMs);
                }
                if (!arrived) throw new IOException("L'ambulance n'est pas arrivée avant 1200 s.");
            }
            missions.finish(mission, state.detour, state.temps, state.ambulance.position());
            state.statut = "ARRIVEE";
            state.message = state.detour ? "Mission terminée après détection d'un blocage et recalcul du trajet."
                    : "Mission terminée. Aucun détour n'a été nécessaire.";
            publish(mission, state);
            return state.snapshot();
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            String message = e.getMessage() + (output == null ? "" : " — détails : " + output.resolve("sumo.log"));
            fail(mission, state, message, e);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, message, e);
        } catch (RuntimeException e) {
            if (mission != null) fail(mission, state, e instanceof DataAccessException
                    ? "Enregistrement PostgreSQL impossible. Vérifiez cette mission avant de la relancer."
                    : "Simulation interrompue : " + e.getMessage(), e);
            throw e;
        } finally {
            coordinator.release();
        }
    }

    private void fail(Started mission, Etat state, String message, Exception original) {
        if (mission == null) return;
        state.statut = "ERREUR";
        state.erreur = message;
        publish(mission, state);
        try {
            missions.fail(mission, state.detour, state.temps,
                    state.ambulance == null ? null : state.ambulance.position(), message);
        } catch (RuntimeException failure) { original.addSuppressed(failure); }
    }

    private void publish(Started mission, Etat state) { current = new OwnedScene(mission, state.snapshot()); }

    private static final class Etat {
        final boolean priorite;
        final Long id;
        String statut = "INACTIVE";
        int temps;
        Double depart, soins;
        boolean detour;
        List<Point> route = List.of(), routeInitiale = List.of();
        List<Vehicule> vehicules = List.of();
        List<Feu> feux = List.of();
        List<Blocage> blocages = List.of();
        Vehicule ambulance;
        String erreur;
        String message = "Sélectionne une mission attribuée pour commencer.";
        Integer graine;
        Etat(boolean priorite, Long id) { this.priorite = priorite; this.id = id; }
        Scene snapshot() {
            return new Scene(statut, temps, depart, soins, priorite, id, route, ambulance,
                    vehicules, feux, erreur, detour, blocages, routeInitiale, message, graine);
        }
    }

    private static final class NetworkScene {

        private record XY(double x, double y) {}
        private record SignalKey(String id, int index) {}

        private final Map<String, List<XY>> shapes =
                new HashMap<>();

        private final Map<String, String> edgeLane =
                new HashMap<>();

        private final Map<SignalKey, String> signalLane =
                new HashMap<>();

        private final Map<SignalKey, Point> signalPositions =
                new HashMap<>();

        private final Set<SignalKey> observed =
                new LinkedHashSet<>();

        NetworkScene(Path path) throws IOException {
            try {
                var factory =
                        DocumentBuilderFactory.newInstance();

                factory.setAttribute(
                        XMLConstants.ACCESS_EXTERNAL_DTD, ""
                );
                factory.setAttribute(
                        XMLConstants.ACCESS_EXTERNAL_SCHEMA, ""
                );

                var document = factory.newDocumentBuilder()
                        .parse(path.toFile());

                var edges =
                        document.getElementsByTagName("edge");

                for (int i = 0; i < edges.getLength(); i++) {
                    var edge = (Element) edges.item(i);

                    var lanes =
                            edge.getElementsByTagName("lane");

                    for (int j = 0; j < lanes.getLength(); j++) {
                        var lane = (Element) lanes.item(j);

                        String laneId =
                                lane.getAttribute("id");

                        String shape =
                                lane.getAttribute("shape");

                        var points = new ArrayList<XY>();

                        if (!shape.isBlank()) {
                            for (String pair : shape.split("\\s+")) {
                                String[] xy = pair.split(",");

                                points.add(new XY(
                                        Double.parseDouble(xy[0]),
                                        Double.parseDouble(xy[1])
                                ));
                            }
                        }

                        shapes.put(laneId, List.copyOf(points));

                        if (j == 0) {
                            edgeLane.put(
                                    edge.getAttribute("id"),
                                    laneId
                            );
                        }
                    }
                }

                var connections =
                        document.getElementsByTagName("connection");

                for (int i = 0; i < connections.getLength(); i++) {
                    var connection =
                            (Element) connections.item(i);

                    String light =
                            connection.getAttribute("tl");

                    if (light.isBlank()
                            || !connection.hasAttribute("linkIndex")) {
                        continue;
                    }

                    var key = new SignalKey(
                            light,
                            Integer.parseInt(
                                    connection.getAttribute("linkIndex")
                            )
                    );

                    signalLane.putIfAbsent(
                            key,
                            connection.getAttribute("from")
                            + "_"
                            + connection.getAttribute("fromLane")
                    );
                }

            } catch (Exception e) {
                throw new IOException(
                        "Lecture de la géométrie du scénario impossible.",
                        e
                );
            }
        }

        List<Point> geometry(
                TraciClient client,
                List<String> route
        ) throws IOException {

            var result = new ArrayList<Point>();

            for (String edge : route) {
                var points = shapes.get(edgeLane.get(edge));

                if (points == null || points.isEmpty()) {
                    throw new IOException(
                            "Géométrie absente pour " + edge
                    );
                }

                for (XY xy : points) {
                    Point gps = client.geo(xy.x(), xy.y());

                    if (result.isEmpty()
                            || !result.get(result.size() - 1)
                            .equals(gps)) {

                        result.add(gps);
                    }
                }
            }

            return List.copyOf(result);
        }

        List<Feu> lights(
                TraciClient client,
                List<TraciClient.NextLight> upcoming
        ) throws IOException {

            var distances = new HashMap<SignalKey, Double>();

            for (var next : upcoming) {
                var key = new SignalKey(
                        next.id(), next.linkIndex()
                );

                distances.merge(
                        key, next.distance(), Math::min
                );
            }

            upcoming.stream().limit(2).forEach(
                    next -> observed.add(
                            new SignalKey(
                                    next.id(),
                                    next.linkIndex()
                            )
                    )
            );

            var states = new HashMap<String, String>();
            var programs = new HashMap<String, String>();
            var result = new ArrayList<Feu>();

            for (SignalKey key : observed) {
                if (!states.containsKey(key.id())) {
                    states.put(
                            key.id(),
                            client.lightState(key.id())
                    );

                    programs.put(
                            key.id(),
                            client.lightProgram(key.id())
                    );
                }

                String state = states.get(key.id());

                if (key.index() < 0
                        || key.index() >= state.length()) {
                    throw new IOException(
                            "Index de feu invalide : " + key
                    );
                }

                Point position = signalPositions.get(key);

                if (position == null) {
                    var points = shapes.get(
                            signalLane.get(key)
                    );

                    if (points == null || points.isEmpty()) {
                        throw new IOException(
                                "Position du feu introuvable : " + key
                        );
                    }

                    XY last = points.get(points.size() - 1);

                    position = client.geo(last.x(), last.y());
                    signalPositions.put(key, position);
                }

                char color = state.charAt(key.index());

                boolean priority =
                        "online".equals(programs.get(key.id()))
                        && color == 'G';

                result.add(new Feu(
                        key.id(),
                        key.index(),
                        position,
                        String.valueOf(color),
                        priority,
                        distances.get(key)
                ));
            }

            return List.copyOf(result);
        }
    }
}