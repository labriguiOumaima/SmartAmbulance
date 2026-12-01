package ma.pfa.ambulance.simulation;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Element;

import ma.pfa.ambulance.dto.Point;
import ma.pfa.ambulance.entity.InterventionEntity;
import ma.pfa.ambulance.repository.InterventionRepository;
import ma.pfa.ambulance.repository.UtilisateurRepository;
import ma.pfa.ambulance.service.ReseauSumoService;

import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class FeuSceneService {

    private static final String AMBULANCE = "AMBULANCE";
    private static final String DESTINATION = "588802766#1";

    public record Vehicule(
            String id,
            Point position,
            double vitesse
    ) {}

    public record Feu(
            String id,
            int index,
            Point position,
            String etat,
            boolean prioritaire,
            Double distance
    ) {}

    public record Scene(
            String statut,
            int tempsSimulation,
            Double depart,
            Double arriveeSoins,
            boolean prioriteActivee,
            Long interventionId,
            List<Point> route,
            Vehicule ambulance,
            List<Vehicule> vehicules,
            List<Feu> feux,
            String erreur
    ) {}

    private record OwnedScene(String owner, Scene scene) {}

    private final SumoConfiguration config;
    private final ReseauSumoService routing;
    private final InterventionRepository interventions;
    private final UtilisateurRepository utilisateurs;

    private final AtomicBoolean running = new AtomicBoolean();

    private volatile OwnedScene current =
            new OwnedScene("", empty());

    public FeuSceneService(
            SumoConfiguration config,
            ReseauSumoService routing,
            InterventionRepository interventions,
            UtilisateurRepository utilisateurs
    ) {
        this.config = config;
        this.routing = routing;
        this.interventions = interventions;
        this.utilisateurs = utilisateurs;
    }

    public Scene scene(Authentication authentication) {
        OwnedScene snapshot = current;

        boolean admin = authentication.getAuthorities().stream()
                .anyMatch(
                        a -> "ROLE_ADMIN".equals(a.getAuthority())
                );

        if (admin || snapshot.owner().equals(
                authentication.getName()
        )) {
            return snapshot.scene();
        }

        return empty();
    }

    public Scene run(
            boolean priorite,
            int delayMs,
            Authentication authentication
    ) {
        if (delayMs < 0 || delayMs > 1000) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "delaiMs doit être entre 0 et 1000."
            );
        }

        var utilisateur = utilisateurs
                .findByEmail(authentication.getName())
                .orElseThrow(
                        () -> new ResponseStatusException(
                                HttpStatus.UNAUTHORIZED,
                                "Compte connecté introuvable."
                        )
                );

        if (!running.compareAndSet(false, true)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Un essai feu rouge est déjà en cours."
            );
        }

        String owner = utilisateur.getEmail();
        Path output = null;

        try {
            publish(owner, new Scene(
                    "DEMARRAGE", 0, null, null,
                    priorite, null, List.of(), null,
                    List.of(), List.of(), null
            ));

            var prepared = FeuScenarioFactory.prepare(config);
            var network = new NetworkScene(prepared.network());

            Scene completed = null;

            try (var session = SumoSession.open(
                    config, false, prepared.scenario()
            )) {
                output = session.output();

                TraciClient client = session.client();

                var priority = new PrioriteFeux(
                        client, prepared.network()
                );

                Double departed = null;
                Double care = null;

                List<Point> geometry = List.of();
                List<Vehicule> traffic = List.of();
                List<Feu> lights = List.of();

                Vehicule ambulance = null;
                String road = null;

                for (int second = 1; second <= 1200; second++) {
                    client.step(second);

                    if (client.teleported().contains(AMBULANCE)) {
                        throw new IOException(
                                "Ambulance téléportée : essai non valide."
                        );
                    }

                    if (client.arrived().contains(AMBULANCE)) {
                        if (ambulance == null
                                || care == null
                                || !DESTINATION.equals(road)) {

                            throw new IOException(
                                    "Arrivée sans arrêt confirmé aux soins."
                            );
                        }

                        if (priorite) {
                            priority.finish(second);
                        }

                        lights = network.lights(
                                client, List.of()
                        );

                        ambulance = new Vehicule(
                                AMBULANCE,
                                ambulance.position(),
                                0
                        );

                        completed = new Scene(
                                "ARRIVEE", second, departed, care,
                                priorite, null, geometry, ambulance,
                                traffic, lights, null
                        );

                        publish(owner, completed);
                        break;
                    }

                    var ids = client.vehicles();

                    if (!ids.contains(AMBULANCE)) {
                        if (departed != null) {
                            throw new IOException(
                                    "Ambulance disparue sans arrivée."
                            );
                        }

                        if (second % 10 == 0) {
                            publish(owner, new Scene(
                                    "ATTENTE_DEPART", second,
                                    null, null, priorite, null,
                                    List.of(), null,
                                    List.of(), List.of(), null
                            ));
                        }

                        continue;
                    }

                    road = client.road(AMBULANCE);

                    if (departed == null) {
                        departed = (double) second;

                        // Aucun tronçon bloqué dans ce scénario.
                        var route = routing.calculerDetour(
                                prepared.network(),
                                road,
                                DESTINATION,
                                ""
                        ).orElseThrow(
                                () -> new IOException(
                                        "Aucun trajet A* disponible."
                                )
                        );

                        client.setRoute(AMBULANCE, route);
                        geometry = network.geometry(client, route);
                    }

                    if (priorite) {
                        priority.update(AMBULANCE, second);
                    }

                    ambulance = new Vehicule(
                            AMBULANCE,
                            client.position(AMBULANCE),
                            client.speed(AMBULANCE)
                    );

                    if (care == null
                            && DESTINATION.equals(road)
                            && client.atCareStop(AMBULANCE)) {

                        care = (double) second;
                    }

                    var vehicles = new ArrayList<Vehicule>();

                    for (String id : ids) {
                        if (!AMBULANCE.equals(id)) {
                            vehicles.add(new Vehicule(
                                    id,
                                    client.position(id),
                                    client.speed(id)
                            ));
                        }
                    }

                    traffic = List.copyOf(vehicles);

                    lights = network.lights(
                            client,
                            client.nextLights(AMBULANCE)
                    );

                    publish(owner, new Scene(
                            care == null
                                    ? "EN_ROUTE"
                                    : "AU_POINT_DE_SOINS",
                            second, departed, care, priorite,
                            null, geometry, ambulance,
                            traffic, lights, null
                    ));

                    if (delayMs > 0) {
                        Thread.sleep(delayMs);
                    }
                }

                if (completed == null) {
                    throw new IOException(
                            "L'ambulance n'est pas arrivée avant 1200 s."
                    );
                }
            }

            Point position = completed.ambulance().position();

            var intervention = new InterventionEntity(
                    "ARRIVEE",
                    false,
                    completed.tempsSimulation(),
                    position.lat(),
                    position.lng()
            );

            intervention.setUtilisateur(utilisateur);

            var saved = interventions.save(intervention);

            Scene result = copy(
                    completed,
                    "ARRIVEE",
                    saved.getId(),
                    null
            );

            publish(owner, result);

            System.out.printf(
                    "BDD | Essai feu rouge enregistré"
                    + " | id=%d | priorite=%s%n",
                    saved.getId(),
                    priorite
            );

            return result;

        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }

            String message = e.getMessage()
                    + (output == null
                    ? ""
                    : " — détails : " + output.resolve("sumo.log"));

            publish(owner, copy(
                    current.scene(),
                    "ERREUR",
                    null,
                    message
            ));

            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY, message, e
            );

        } catch (DataAccessException e) {
            String message =
                    "Trajet terminé, mais enregistrement PostgreSQL échoué.";

            publish(owner, copy(
                    current.scene(),
                    "ARRIVEE",
                    null,
                    message
            ));

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    message,
                    e
            );

        } finally {
            running.set(false);
        }
    }

    private void publish(String owner, Scene scene) {
        current = new OwnedScene(owner, scene);
    }

    private static Scene empty() {
        return new Scene(
                "INACTIVE", 0, null, null, false,
                null, List.of(), null,
                List.of(), List.of(), null
        );
    }

    private static Scene copy(
            Scene source,
            String statut,
            Long interventionId,
            String erreur
    ) {
        return new Scene(
                statut,
                source.tempsSimulation(),
                source.depart(),
                source.arriveeSoins(),
                source.prioriteActivee(),
                interventionId,
                source.route(),
                source.ambulance(),
                source.vehicules(),
                source.feux(),
                erreur
        );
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