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
import ma.pfa.ambulance.entity.UtilisateurEntity;
import ma.pfa.ambulance.repository.InterventionRepository;
import ma.pfa.ambulance.repository.UtilisateurRepository;
import ma.pfa.ambulance.service.ReseauSumoService;

import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AccidentSimulationService {

    public static final String AMBULANCE = "AMBULANCE";
    public static final String BLOCKED = "-421566989#1";
    public static final String DESTINATION = "588802766#1";

    private final SumoConfiguration config;
    private final ReseauSumoService routing;
    private final InterventionRepository interventionRepository;
    private final UtilisateurRepository utilisateurRepository;

    private final AtomicBoolean running = new AtomicBoolean();

    private volatile State state = new State(
            "INACTIVE", 0, null, null, 0, false,
            List.of(), List.of(), List.of(),
            null, null, null, null
    );

    public AccidentSimulationService(
            SumoConfiguration config,
            ReseauSumoService routing,
            InterventionRepository interventionRepository,
            UtilisateurRepository utilisateurRepository
    ) {
        this.config = config;
        this.routing = routing;
        this.interventionRepository = interventionRepository;
        this.utilisateurRepository = utilisateurRepository;
    }

    public State state() {
        return state;
    }

    public Result run(boolean detour, boolean gui, int delayMs) {
        if (delayMs < 0 || delayMs > 1000) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "delaiMs doit être entre 0 et 1000."
            );
        }

        if (!running.compareAndSet(false, true)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Une simulation est déjà en cours."
            );
        }

        Path output = null;
        Result result = null;
        var trace = new ArrayList<Sample>();

        try {
            // Identité issue de la session Spring Security.
            UtilisateurEntity utilisateur = utilisateurConnecte();

            state = new State(
                    "DEMARRAGE", 0, null, null, 0, false,
                    List.of(), List.of(), List.of(),
                    null, null, null, null
            );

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

                        state = new State(
                                "ARRIVEE", second, position, road, 0,
                                applied, original, route, geometry,
                                departed, care, (double) second, null
                        );

                        result = new Result(
                                state,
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

                        state = new State(
                                care == null
                                        ? "EN_ROUTE"
                                        : "AU_POINT_DE_SOINS",
                                second, position, road, speed,
                                applied, original, route, geometry,
                                departed, care, null, null
                        );

                    } else if (departed != null) {
                        throw new IOException(
                                "L'ambulance a disparu sans événement d'arrivée."
                        );
                    } else {
                        state = new State(
                                "ATTENTE_DEPART", second,
                                null, null, 0, false,
                                List.of(), List.of(), List.of(),
                                null, null, null, null
                        );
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

            enregistrerIntervention(result.etat(), utilisateur);

            return result;

        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }

            State previous = state;

            String message = e.getMessage()
                    + (output == null
                    ? ""
                    : " — détails : " + output.resolve("sumo.log"));

            state = new State(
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
            );

            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY, message, e
            );

        } finally {
            running.set(false);
        }
    }

    private UtilisateurEntity utilisateurConnecte() {
        var authentication = SecurityContextHolder
                .getContext()
                .getAuthentication();

        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Connexion requise."
            );
        }

        return utilisateurRepository
                .findByEmail(authentication.getName())
                .orElseThrow(
                        () -> new ResponseStatusException(
                                HttpStatus.UNAUTHORIZED,
                                "Compte connecté introuvable."
                        )
                );
    }

    private void enregistrerIntervention(
            State finalState,
            UtilisateurEntity utilisateur
    ) {
        Point position = finalState.position();

        var intervention = new InterventionEntity(
                finalState.statut(),
                finalState.detourApplique(),
                finalState.tempsSimulation(),
                position == null ? null : position.lat(),
                position == null ? null : position.lng()
        );

        intervention.setUtilisateur(utilisateur);

        try {
            var saved = interventionRepository.save(intervention);

            System.out.printf(
                    "BDD | Intervention enregistrée"
                    + " | id=%d | utilisateur=%s%n",
                    saved.getId(),
                    utilisateur.getEmail()
            );

        } catch (DataAccessException e) {
            String message =
                    "Simulation terminée, mais l'enregistrement"
                    + " dans PostgreSQL a échoué.";

            state = new State(
                    finalState.statut(),
                    finalState.tempsSimulation(),
                    finalState.position(),
                    finalState.troncon(),
                    finalState.vitesse(),
                    finalState.detourApplique(),
                    finalState.routeInitiale(),
                    finalState.troncons(),
                    finalState.route(),
                    finalState.depart(),
                    finalState.arriveeSoins(),
                    finalState.fin(),
                    message
            );

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, message, e
            );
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