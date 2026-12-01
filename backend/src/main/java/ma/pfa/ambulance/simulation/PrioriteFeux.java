package ma.pfa.ambulance.simulation;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Element;

public final class PrioriteFeux {

    // Attendre l'approche de la ligne pour observer aussi la file réelle
    // du dernier tronçon, sans bloquer un mouvement devant l'ambulance.
    private static final double DETECTION = 40;
    private static final double MAX_CLEARANCE_WAIT = 45;
    private static final double MAX_PRIORITY = 90;

    private enum Stage {
        ENTRY_YELLOW,
        ENTRY_RED,
        GREEN,
        EXIT_YELLOW,
        EXIT_RED
    }

    private record ProgramKey(String id, String program) {}
    private record SignalKey(String id, int index) {}

    private record Timing(double yellow, double clearance) {}

    private final TraciClient client;

    private final Map<ProgramKey, Timing> timings =
            new HashMap<>();

    private final Map<String, Set<String>> internalLanes =
            new HashMap<>();

    private final Map<SignalKey, Integer> signalConnections =
            new HashMap<>();

    private final Map<String, Double> cooldown = new HashMap<>();

    private String activeId;
    private int activeLink;

    private String savedProgram;
    private int savedPhase;
    private double savedRemaining;

    private String redState;
    private double yellowDuration;
    private double clearanceDuration;

    private Stage stage;
    private double deadline;

    public PrioriteFeux(
            TraciClient client,
            Path network
    ) throws IOException {

        this.client = client;
        loadNetwork(network);
    }

    public void update(String vehicle, double now)
            throws IOException {

        TraciClient.NextLight next = null;

        if (vehicle != null) {
            var lights = client.nextLights(vehicle);

            if (!lights.isEmpty()) {
                next = lights.get(0);
            }
        }

        if (activeId == null) {
            if (next != null
                    && next.distance() >= 0
                    && next.distance() <= DETECTION
                    && now >= cooldown.getOrDefault(next.id(), 0.0)
                    && isRed(next)
                    && !hasConflictingLeader(vehicle, next)) {

                begin(next, now);
            }

            return;
        }

        boolean sameSignal = next != null
                && activeId.equals(next.id())
                && activeLink == next.linkIndex();

        switch (stage) {
            case ENTRY_YELLOW -> {
                if (now >= deadline) {
                    client.setLightState(activeId, redState);
                    stage = Stage.ENTRY_RED;
                    deadline = now + clearanceDuration;

                    log(now, "ROUGE - DEGAGEMENT");
                }
            }

            case ENTRY_RED -> {
                if (now < deadline) {
                    return;
                }

                if (!isClear()) {
                    checkClearanceTimeout(now);
                    return;
                }

                if (!sameSignal) {
                    restore(now);
                    return;
                }

                char[] states = redState.toCharArray();
                states[activeLink] = 'G';

                client.setLightState(
                        activeId, new String(states)
                );

                stage = Stage.GREEN;
                deadline = now + MAX_PRIORITY;

                log(now, "VERT PRIORITAIRE SUR LE PASSAGE AMBULANCE");
            }

            case GREEN -> {
                if (sameSignal && hasConflictingLeader(vehicle, next)) {
                    cooldown.put(activeId, now + 30);
                    exitYellow(now, "PRIORITE SUSPENDUE - LIBERER LA FILE");
                    return;
                }
                if (now > deadline) {
                    if (isInsideIntersection(vehicle)) throw new IOException(
                            "L'ambulance reste immobilisée à l'intérieur du carrefour " + activeId);
                    cooldown.put(activeId, now + 30);
                    exitYellow(now, "PRIORITE SUSPENDUE - REPRISE DU TRAFIC");
                    return;
                }

                // Conserve le vert pendant la traversée.
                if (sameSignal || isInsideIntersection(vehicle)) {
                    return;
                }

                exitYellow(now, "JAUNE APRES PASSAGE");
            }

            case EXIT_YELLOW -> {
                if (now >= deadline) {
                    client.setLightState(activeId, redState);
                    stage = Stage.EXIT_RED;
                    deadline = now + clearanceDuration;

                    log(now, "ROUGE AVANT REPRISE");
                }
            }

            case EXIT_RED -> {
                if (now < deadline) {
                    return;
                }

                if (!isClear()) {
                    checkClearanceTimeout(now);
                    return;
                }

                restore(now);
            }
        }
    }

    public void finish(double now) throws IOException {
        if (activeId == null) {
            return;
        }

        // Termine les transitions après l'arrivée du véhicule.
        int second = (int) Math.floor(now);

        for (int i = 0; i < 180 && activeId != null; i++) {
            client.step(++second);
            update(null, second);
        }

        if (activeId != null) {
            throw new IOException(
                    "Impossible de terminer la priorité aux feux."
            );
        }
    }

    private void begin(
            TraciClient.NextLight next,
            double now
    ) throws IOException {

        String id = next.id();
        String program = client.lightProgram(id);

        Timing timing = timings.get(
                new ProgramKey(id, program)
        );

        if (timing == null) {
            throw new IOException(
                    "Programme de feux absent du réseau : "
                    + id + " / " + program
            );
        }

        String state = client.lightState(id);
        int index = next.linkIndex();

        if (index < 0 || index >= state.length()) {
            throw new IOException(
                    "Index de signal invalide pour " + id
            );
        }

        int count = signalConnections.getOrDefault(
                new SignalKey(id, index), 0
        );

        // Un signal regroupant plusieurs mouvements demande
        // une vérification de leurs conflits avant d'imposer G.
        if (count != 1) {
            throw new IOException(
                    "Le signal " + id + "/" + index
                    + " contrôle " + count + " connexions."
                    + " Priorité exclusive à vérifier pour ce groupe."
            );
        }

        Set<String> lanes = internalLanes.get(id);

        if (lanes == null || lanes.isEmpty()) {
            throw new IOException(
                    "Voies internes introuvables pour " + id
            );
        }

        activeId = id;
        activeLink = index;

        savedProgram = program;
        savedPhase = client.lightPhase(id);
        savedRemaining = client.lightRemaining(id, now);

        yellowDuration = timing.yellow();
        clearanceDuration = timing.clearance();

        redState = "r".repeat(state.length());

        char[] yellow = state.toCharArray();

        for (int i = 0; i < yellow.length; i++) {
            char value = yellow[i];

            yellow[i] = switch (value) {
                case 'G', 'g', 's', 'y', 'Y' -> 'y';
                default -> 'r';
            };
        }

        client.setLightState(id, new String(yellow));

        stage = Stage.ENTRY_YELLOW;
        deadline = now + yellowDuration;

        log(now, "JAUNE AVANT PRIORITE");
    }

    private void exitYellow(double now, String message) throws IOException {
        char[] states = redState.toCharArray();
        states[activeLink] = 'y';
        client.setLightState(activeId, new String(states));
        stage = Stage.EXIT_YELLOW;
        deadline = now + yellowDuration;
        log(now, message);
    }

    private boolean hasConflictingLeader(String vehicle, TraciClient.NextLight target) throws IOException {
        if (vehicle == null) return false;
        String lane = client.lane(vehicle);
        double position = client.lanePosition(vehicle);
        String leader = null;
        double smallestGap = Double.POSITIVE_INFINITY;
        for (String id : client.vehicles()) {
            if (id.equals(vehicle) || !lane.equals(client.lane(id))) continue;
            double gap = client.lanePosition(id) - position;
            if (gap > 0 && gap < smallestGap) { smallestGap = gap; leader = id; }
        }
        if (leader == null) return false;
        var lights = client.nextLights(leader);
        return !lights.isEmpty() && target.id().equals(lights.get(0).id())
                && target.linkIndex() != lights.get(0).linkIndex();
    }

    private boolean isRed(TraciClient.NextLight next) throws IOException {
        String state = client.lightState(next.id());
        if (next.linkIndex() < 0 || next.linkIndex() >= state.length())
            throw new IOException("Index de feu invalide : " + next.id());
        return Character.toLowerCase(state.charAt(next.linkIndex())) == 'r';
    }

    private boolean isInsideIntersection(String vehicle) throws IOException {
        if (vehicle == null) return false;
        String road = client.road(vehicle);
        if (!road.startsWith(":")) return false;
        return internalLanes.getOrDefault(activeId, Set.of()).stream()
                .anyMatch(lane -> lane.startsWith(road + "_"));
    }

    private boolean isClear() throws IOException {
        for (String lane : internalLanes.get(activeId)) {
            if (client.laneVehicleCount(lane) > 0) {
                return false;
            }
        }

        return true;
    }

    private void checkClearanceTimeout(double now)
            throws IOException {

        if (now - deadline > MAX_CLEARANCE_WAIT) {
            throw new IOException(
                    "Le carrefour " + activeId
                    + " ne se dégage pas."
                    + " Aucun vert exclusif n'est forcé."
                    + " Vérifier ses voies et signaux internes."
            );
        }
    }

    private void restore(double now) throws IOException {
        client.setLightProgram(activeId, savedProgram);
        client.setLightPhase(activeId, savedPhase);

        client.setLightRemaining(
                activeId,
                Math.max(1, savedRemaining)
        );

        log(now, "RETOUR AU CYCLE NORMAL");

        activeId = null;
        stage = null;
    }

    private void log(double now, String message) {
        System.out.printf(
                "FEUX | t=%.0f | %s | %s | signal=%d%n",
                now, message, activeId, activeLink
        );
    }

    private void loadNetwork(Path network)
            throws IOException {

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
                    .parse(network.toFile());

            var logics =
                    document.getElementsByTagName("tlLogic");

            for (int i = 0; i < logics.getLength(); i++) {
                var logic = (Element) logics.item(i);
                var phases =
                        logic.getElementsByTagName("phase");

                double yellow = 4;
                double clearance = 2;

                for (int j = 0; j < phases.getLength(); j++) {
                    var phase = (Element) phases.item(j);

                    String state =
                            phase.getAttribute("state");

                    double duration = Double.parseDouble(
                            phase.getAttribute("duration")
                    );

                    if (state.indexOf('y') >= 0
                            || state.indexOf('Y') >= 0) {

                        yellow = Math.max(yellow, duration);
                    }

                    if (!state.isEmpty()
                            && state.chars().allMatch(
                                    c -> c == 'r' || c == 'R'
                            )) {

                        clearance = Math.max(
                                clearance, duration
                        );
                    }
                }

                timings.put(
                        new ProgramKey(
                                logic.getAttribute("id"),
                                logic.getAttribute("programID")
                        ),
                        new Timing(yellow, clearance)
                );
            }

            var junctionLanes =
                    new HashMap<String, Set<String>>();

            var junctions =
                    document.getElementsByTagName("junction");

            for (int i = 0; i < junctions.getLength(); i++) {
                var junction = (Element) junctions.item(i);

                var lanes = new LinkedHashSet<String>();

                addWords(
                        lanes,
                        junction.getAttribute("intLanes")
                );

                junctionLanes.put(
                        junction.getAttribute("id"), lanes
                );
            }

            var edgeDestination =
                    new HashMap<String, String>();

            var edges = document.getElementsByTagName("edge");

            for (int i = 0; i < edges.getLength(); i++) {
                var edge = (Element) edges.item(i);

                if (edge.hasAttribute("to")) {
                    edgeDestination.put(
                            edge.getAttribute("id"),
                            edge.getAttribute("to")
                    );
                }
            }

            // Ajoute aussi les voies internes secondaires,
            // les traversées et les zones de marche du nœud.
            for (int i = 0; i < edges.getLength(); i++) {
                var edge = (Element) edges.item(i);

                String edgeId = edge.getAttribute("id");

                if (!edgeId.startsWith(":")) {
                    continue;
                }

                var lanes = edge.getElementsByTagName("lane");

                for (var entry : junctionLanes.entrySet()) {
                    if (!edgeId.startsWith(
                            ":" + entry.getKey() + "_"
                    )) {
                        continue;
                    }

                    for (int j = 0; j < lanes.getLength(); j++) {
                        var lane = (Element) lanes.item(j);

                        entry.getValue().add(
                                lane.getAttribute("id")
                        );
                    }
                }
            }

            var connections =
                    document.getElementsByTagName("connection");

            for (int i = 0; i < connections.getLength(); i++) {
                var connection =
                        (Element) connections.item(i);

                String light = connection.getAttribute("tl");

                if (light.isBlank()
                        || !connection.hasAttribute("linkIndex")) {
                    continue;
                }

                int index = Integer.parseInt(
                        connection.getAttribute("linkIndex")
                );

                signalConnections.merge(
                        new SignalKey(light, index),
                        1,
                        Integer::sum
                );

                Set<String> lanes = internalLanes.computeIfAbsent(
                        light,
                        ignored -> new LinkedHashSet<>()
                );

                String junction = edgeDestination.get(
                        connection.getAttribute("from")
                );

                if (junction != null) {
                    lanes.addAll(
                            junctionLanes.getOrDefault(
                                    junction, Set.of()
                            )
                    );
                }

                addWords(
                        lanes,
                        connection.getAttribute("via")
                );
            }

        } catch (Exception e) {
            throw new IOException(
                    "Lecture des feux et voies internes impossible.",
                    e
            );
        }
    }

    private static void addWords(
            Set<String> target,
            String text
    ) {
        if (text == null || text.isBlank()) {
            return;
        }

        target.addAll(
                Arrays.asList(text.strip().split("\\s+"))
        );
    }
}