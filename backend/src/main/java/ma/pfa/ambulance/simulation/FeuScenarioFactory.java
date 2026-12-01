package ma.pfa.ambulance.simulation;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.*;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

import org.w3c.dom.*;

public final class FeuScenarioFactory {

    public record Prepared(Path network, Path scenario) {}

    private FeuScenarioFactory() {
    }

    public static Prepared prepare(SumoConfiguration config) throws IOException {
        return prepare(config, 42, false);
    }

    public static Prepared prepare(SumoConfiguration config, int seed) throws IOException {
        return prepare(config, seed, true);
    }

    private static Prepared prepare(SumoConfiguration config, int seed, boolean aleatoire) throws IOException {

        try {
            Path directory = config.root()
                    .resolve("resultats_backend")
                    .resolve("feu-" + UUID.randomUUID());

            Files.createDirectories(directory);

            Document network = read(config.network());

            boolean configured = false;

            var logics = network.getElementsByTagName("tlLogic");

            for (int i = 0; i < logics.getLength(); i++) {
                var logic = (Element) logics.item(i);

                if (!"GS_2138359128".equals(
                        logic.getAttribute("id")
                ) || !"0".equals(
                        logic.getAttribute("programID")
                )) {
                    continue;
                }

                var phases = logic.getElementsByTagName("phase");

                if (phases.getLength() == 0) {
                    throw new IOException(
                            "Le programme du premier feu est vide."
                    );
                }

                var first = (Element) phases.item(0);
                String state = first.getAttribute("state");

                if (state.length() <= 12
                        || Character.toLowerCase(
                                state.charAt(12)
                        ) != 'r') {

                    throw new IOException(
                            "Le signal 12 du premier feu"
                            + " n'est pas rouge dans la phase initiale."
                    );
                }

                logic.setAttribute("type", "static");
                logic.setAttribute("offset", "0");

                for (int j = 0; j < phases.getLength(); j++) {
                    var phase = (Element) phases.item(j);

                    phase.removeAttribute("minDur");
                    phase.removeAttribute("maxDur");
                    phase.removeAttribute("earlyTarget");
                    phase.removeAttribute("finalTarget");
                }

                first.setAttribute("duration", "180");
                configured = true;
                break;
            }

            if (!configured) {
                throw new IOException(
                        "Premier feu GS_2138359128 introuvable."
                );
            }

            if (aleatoire) randomizeSignals(network, seed);

            Path generatedNetwork =
                    directory.resolve("reseau-feu.net.xml");

            write(network, generatedNetwork);

            Path sourceTraffic = config.root().resolve(
                    "scenarios/04_accident_simple/trafic.rou.xml"
            );

            Document traffic = read(sourceTraffic);
            var vehicles = traffic.getElementsByTagName("vehicle");

            for (int i = vehicles.getLength() - 1; i >= 0; i--) {
                var vehicle = (Element) vehicles.item(i);

                String id = vehicle.getAttribute("id")
                        .toLowerCase(Locale.ROOT);

                String type = vehicle.getAttribute("type")
                        .toLowerCase(Locale.ROOT);

                if (id.startsWith("accident_")
                        || type.contains("accidente")) {

                    vehicle.getParentNode().removeChild(vehicle);
                }
            }

            Path generatedTraffic =
                    directory.resolve("trafic-feu.rou.xml");

            write(traffic, generatedTraffic);

            Path types = config.root().resolve(
                    "reseau/vehicules.rou.xml"
            );

            Path destination = config.root().resolve(
                    "reseau/destination.add.xml"
            );

            if (!Files.isRegularFile(types)
                    || !Files.isRegularFile(destination)) {

                throw new IOException(
                        "Fichiers de véhicules ou de destination absents."
                );
            }

            Document scenario = newDocument();
            Element root = scenario.createElement("configuration");
            scenario.appendChild(root);

            Element input = section(scenario, root, "input");

            option(
                    scenario, input, "net-file",
                    generatedNetwork.toString()
            );

            option(
                    scenario, input, "route-files",
                    types + "," + generatedTraffic
            );

            option(
                    scenario, input, "additional-files",
                    destination.toString()
            );

            Element time = section(scenario, root, "time");
            option(scenario, time, "end", "1200");

            Element processing = section(
                    scenario, root, "processing"
            );

            option(
                    scenario, processing,
                    "time-to-teleport", "-1"
            );

            option(
                    scenario, processing,
                    "collision.action", "warn"
            );

            option(
                    scenario, processing,
                    "collision.check-junctions", "true"
            );

            Element random = section(
                    scenario, root, "random_number"
            );

            option(scenario, random, "seed", Integer.toString(seed));

            Path generatedScenario =
                    directory.resolve("feu-rouge.sumocfg");

            write(scenario, generatedScenario);

            return new Prepared(
                    generatedNetwork,
                    generatedScenario
            );

        } catch (Exception e) {
            throw new IOException(
                    "Préparation du scénario feu rouge impossible : "
                    + e.getMessage(),
                    e
            );
        }
    }

    private static void randomizeSignals(Document network, int seed) {
        var random = new Random(seed);
        var logics = network.getElementsByTagName("tlLogic");
        for (int i = 0; i < logics.getLength(); i++) {
            var logic = (Element) logics.item(i);
            if (!Set.of("static", "actuated", "delay_based").contains(logic.getAttribute("type"))) continue;
            logic.setAttribute("type", "static");
            var phases = logic.getElementsByTagName("phase");
            double cycle = 0;
            for (int j = 0; j < phases.getLength(); j++) {
                var phase = (Element) phases.item(j);
                String state = phase.getAttribute("state");
                // Conserve les jaunes et les temps de dégagement du réseau.
                if ((state.contains("G") || state.contains("g")) && !state.contains("y") && !state.contains("Y")) {
                    phase.setAttribute("duration", Integer.toString(12 + random.nextInt(24)));
                }
                for (String attr : List.of("minDur", "maxDur", "earliestEnd", "latestEnd", "earlyTarget", "finalTarget")) {
                    phase.removeAttribute(attr);
                }
                cycle += Double.parseDouble(phase.getAttribute("duration"));
            }
            logic.setAttribute("offset", Double.toString(random.nextDouble() * cycle));
        }
    }

    private static DocumentBuilderFactory factory() {
        var factory = DocumentBuilderFactory.newInstance();

        factory.setAttribute(
                XMLConstants.ACCESS_EXTERNAL_DTD, ""
        );
        factory.setAttribute(
                XMLConstants.ACCESS_EXTERNAL_SCHEMA, ""
        );

        return factory;
    }

    private static Document read(Path path) throws Exception {
        return factory().newDocumentBuilder()
                .parse(path.toFile());
    }

    private static Document newDocument() throws Exception {
        return factory().newDocumentBuilder().newDocument();
    }

    private static Element section(
            Document document,
            Element parent,
            String name
    ) {
        Element element = document.createElement(name);
        parent.appendChild(element);

        return element;
    }

    private static void option(
            Document document,
            Element parent,
            String name,
            String value
    ) {
        Element element = section(document, parent, name);
        element.setAttribute("value", value);
    }

    private static void write(
            Document document,
            Path path
    ) throws Exception {

        TransformerFactory factory =
                TransformerFactory.newInstance();

        factory.setAttribute(
                XMLConstants.ACCESS_EXTERNAL_DTD, ""
        );
        factory.setAttribute(
                XMLConstants.ACCESS_EXTERNAL_STYLESHEET, ""
        );

        Transformer transformer = factory.newTransformer();

        transformer.setOutputProperty(
                OutputKeys.ENCODING, "UTF-8"
        );
        transformer.setOutputProperty(
                OutputKeys.INDENT, "yes"
        );

        transformer.transform(
                new DOMSource(document),
                new StreamResult(path.toFile())
        );
    }
}