package ma.pfa.ambulance.simulation;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Element;

import ma.pfa.ambulance.dto.Point;
import ma.pfa.ambulance.service.ReseauSumoService;
import ma.pfa.ambulance.service.DestinationCatalogue;
import ma.pfa.ambulance.service.MissionExecutionService;
import ma.pfa.ambulance.service.MissionExecutionService.Started;
import org.springframework.security.core.Authentication;

import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AccidentSimulationService {

    public static final String AMBULANCE = "AMBULANCE";
    public static final String BLOCKED = "-421566989#1";
    public static final String DESTINATION = DestinationCatalogue.TRONCON;

    private final SumoConfiguration config;
    private final ReseauSumoService routing;
    private final MissionExecutionService missions;
    private final SimulationCoordinator coordinator;
    private record OwnedState(Started mission, State state) {}
    private volatile OwnedState current = new OwnedState(null, empty());

    public AccidentSimulationService(SumoConfiguration config, ReseauSumoService routing,
                                     MissionExecutionService missions, SimulationCoordinator coordinator) {
        this.config = config;
        this.routing = routing;
        this.missions = missions;
        this.coordinator = coordinator;
    }

    public State state(Authentication auth) {
        var snapshot = current;
        if (missions.visible(snapshot.mission(), auth)) return snapshot.state();
        return empty();
    }

    private static State empty() {
        return new State(null, null, "INACTIVE", 0, null, null, 0, false,
                List.of(), List.of(), List.of(), null, null, null, null);
    }

    private void publish(Started mission, State state) {
        current = new OwnedState(mission, state);
    }

    public Result run(Long interventionId, boolean detour, boolean gui, int delayMs) {
        if (delayMs < 0 || delayMs > 1000) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "delaiMs doit être entre 0 et 1000."
            );
        }

        if (!coordinator.acquire()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Une simulation est déjà en cours."
            );
        }

        Path output = null;
        Result result = null;
        var trace = new ArrayList<Sample>();

        Started mission = null;
        boolean completed = false;
        try {
            mission = missions.start(interventionId, SecurityContextHolder.getContext().getAuthentication());

            publish(mission, new State(mission.id(), mission.destination(),
                    "DEMARRAGE", 0, null, null, 0, false,
                    List.of(), List.of(), List.of(),
                    null, null, null, null
            ));

            try (SumoSession session = SumoSession.open(config, gui)) {
                output = session.output();

                TraciClient client = session.client();
                PrioriteFeux prioriteFeux =
                        new PrioriteFeux(client, config.network());

                Double departed = null;
                Double care = null;

                List<String> original = List.of();
                List<String> route = List.of();
                List<Point> geometry = List.of();

                var visited = new ArrayList<String>();

                Point position = null;
                String road = null;
                boolean applied = false;

                for (int second = 1; second <= 1200; second++) {
                    client.step(second);

                    if (client.teleported().contains(AMBULANCE)) {
                        throw new IOException(
                                "L'ambulance a été téléportée : essai non valide."
                        );
                    }

                    if (client.arrived().contains(AMBULANCE)) {
                        prioriteFeux.finish(second);

                        if (departed == null
                                || care == null
                                || !DESTINATION.equals(road)) {
                            throw new IOException(
                                    "L'ambulance a disparu sans arrêt"
                                    + " confirmé au point de soins."
                            );
                        }

                        State arrived = new State(mission.id(), mission.destination(),
                                "ARRIVEE", second, position, road, 0,
                                applied, original, route, geometry,
                                departed, care, (double) second, null
                        );

                        result = new Result(
                                arrived,
                                List.copyOf(visited),
                                List.copyOf(trace)
                        );
                        break;
                    }

                    if (client.vehicles().contains(AMBULANCE)) {
                        road = client.road(AMBULANCE);

                        if (departed == null) {
                            departed = (double) second;
                            original = client.route(AMBULANCE);
                            route = original;

                            if (detour) {
                                route = routing.calculerDetour(
                                        config.network(),
                                        road,
                                        DESTINATION,
                                        BLOCKED
                                ).orElseThrow(
                                        () -> new IOException(
                                                "Aucun détour praticable."
                                        )
                                );

                                client.setRoute(AMBULANCE, route);
                                applied = true;
                            }

                            geometry = geometry(client, route);
                        }

                        if (visited.isEmpty()
                                || !visited.get(visited.size() - 1)
                                .equals(road)) {
                            visited.add(road);
                        }

                        if (detour && BLOCKED.equals(road)) {
                            throw new IOException(
                                    "L'ambulance a emprunté le tronçon à éviter."
                            );
                        }

                        prioriteFeux.update(AMBULANCE, second);

                        position = client.position(AMBULANCE);
                        double speed = client.speed(AMBULANCE);

                        if (care == null
                                && DESTINATION.equals(road)
                                && client.atCareStop(AMBULANCE)) {
                            care = (double) second;
                        }

                        trace.add(
                                new Sample(second, road, position, speed)
                        );

                        publish(mission, new State(mission.id(), mission.destination(),
                                care == null
                                        ? "EN_ROUTE"
                                        : "AU_POINT_DE_SOINS",
                                second, position, road, speed,
                                applied, original, route, geometry,
                                departed, care, null, null
                        ));

                    } else if (departed != null) {
                        throw new IOException(
                                "L'ambulance a disparu sans événement d'arrivée."
                        );
                    } else {
                        publish(mission, new State(mission.id(), mission.destination(),
                                "ATTENTE_DEPART", second,
                                null, null, 0, false,
                                List.of(), List.of(), List.of(),
                                null, null, null, null
                        ));
                    }

                    if (delayMs > 0 && departed != null) {
                        Thread.sleep(delayMs);
                    }
                }

                if (result == null) {
                    throw new IOException(
                            "L'ambulance n'est pas arrivée avant 1200 secondes."
                    );
                }
            }

            State finalState = result.etat();
            missions.finish(mission, finalState.detourApplique(), finalState.tempsSimulation(), finalState.position());
            completed = true;
            publish(mission, finalState);

            return result;

        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }

            State previous = current.state();

            String message = e.getMessage()
                    + (output == null
                    ? ""
                    : " — détails : " + output.resolve("sumo.log"));

            publish(mission, new State(mission.id(), mission.destination(),
                    "ERREUR",
                    previous.tempsSimulation(),
                    previous.position(),
                    previous.troncon(),
                    previous.vitesse(),
                    previous.detourApplique(),
                    previous.routeInitiale(),
                    previous.troncons(),
                    previous.route(),
                    previous.depart(),
                    previous.arriveeSoins(),
                    null,
                    message
            ));

            recordFailure(mission, message, e);

            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY, message, e
            );

        } catch (RuntimeException e) {
            if (mission != null && !completed) {
                State previous = current.state();
                String message = e instanceof DataAccessException
                        ? "Enregistrement PostgreSQL impossible. Vérifiez cette mission avant de la relancer."
                        : "Simulation interrompue : " + e.getMessage();
                publish(mission, new State(mission.id(), mission.destination(), "ERREUR",
                        previous.tempsSimulation(), previous.position(), previous.troncon(), previous.vitesse(),
                        previous.detourApplique(), previous.routeInitiale(), previous.troncons(), previous.route(),
                        previous.depart(), previous.arriveeSoins(), null, message));
                recordFailure(mission, message, e);
            }
            throw e;
        } finally {
            coordinator.release();
        }
    }

    private void recordFailure(Started mission, String message, Exception original) {
        var state = current.state();
        try {
            missions.fail(mission, state.detourApplique(), state.tempsSimulation(), state.position(), message);
        } catch (RuntimeException persistenceFailure) {
            // Conserver l'erreur initiale ; aucune deuxième intervention n'est créée.
            original.addSuppressed(persistenceFailure);
        }
    }

    private List<Point> geometry(
            TraciClient client,
            List<String> route
    ) throws IOException {
        try {
            var factory = DocumentBuilderFactory.newInstance();

            factory.setAttribute(
                    XMLConstants.ACCESS_EXTERNAL_DTD, ""
            );
            factory.setAttribute(
                    XMLConstants.ACCESS_EXTERNAL_SCHEMA, ""
            );

            var document = factory.newDocumentBuilder()
                    .parse(config.network().toFile());

            var edges = document.getElementsByTagName("edge");
            var shapes = new HashMap<String, String>();

            for (int i = 0; i < edges.getLength(); i++) {
                var edge = (Element) edges.item(i);
                var lanes = edge.getElementsByTagName("lane");

                if (lanes.getLength() > 0) {
                    shapes.put(
                            edge.getAttribute("id"),
                            ((Element) lanes.item(0))
                                    .getAttribute("shape")
                    );
                }
            }

            var points = new ArrayList<Point>();

            for (String edge : route) {
                String shape = shapes.get(edge);

                if (shape == null || shape.isBlank()) {
                    throw new IOException(
                            "Géométrie absente : " + edge
                    );
                }

                for (String xy : shape.split("\\s+")) {
                    String[] pair = xy.split(",");

                    Point point = client.geo(
                            Double.parseDouble(pair[0]),
                            Double.parseDouble(pair[1])
                    );

                    if (points.isEmpty()
                            || !points.get(points.size() - 1)
                            .equals(point)) {
                        points.add(point);
                    }
                }
            }

            return List.copyOf(points);

        } catch (
                javax.xml.parsers.ParserConfigurationException
                | org.xml.sax.SAXException e
        ) {
            throw new IOException(
                    "Lecture de la géométrie SUMO impossible.", e
            );
        }
    }

    public record State(
            Long interventionId,
            String destinationNom,
            String statut,
            double tempsSimulation,
            Point position,
            String troncon,
            double vitesse,
            boolean detourApplique,
            List<String> routeInitiale,
            List<String> troncons,
            List<Point> route,
            Double depart,
            Double arriveeSoins,
            Double fin,
            String erreur
    ) {}

    public record Sample(
            double tempsSimulation,
            String troncon,
            Point position,
            double vitesse
    ) {}

    public record Result(
            State etat,
            List<String> tronconsParcourus,
            List<Sample> trace
    ) {}
}
