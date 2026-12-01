package ma.pfa.ambulance.simulation;

import java.nio.file.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class SumoConfiguration {
    private final Path root;
    private final String binary;
    public SumoConfiguration(@Value("${sumo.directory:}") String directory,
                             @Value("${sumo.binary:sumo}") String binary) {
        root = (directory.isBlank()
                ? (Files.isDirectory(Path.of("simulation")) ? Path.of("simulation") : Path.of("../simulation"))
                : Path.of(directory)).toAbsolutePath().normalize();
        this.binary = binary;
    }
    public Path root() { return root; }
    public Path network() { return root.resolve("reseau/casa.net.xml"); }
    public Path scenario() { return root.resolve("scenarios/04_accident_simple/04_accident_simple.sumocfg"); }
    public String binary(boolean gui) {
        Path configured = Path.of(binary);
        String name = configured.getFileName().toString();
        if (gui && name.equalsIgnoreCase("sumo.exe")) return configured.resolveSibling("sumo-gui.exe").toString();
        if (gui && name.equals("sumo")) return configured.resolveSibling("sumo-gui").toString();
        if (!gui && (name.equals("sumo-gui") || name.equalsIgnoreCase("sumo-gui.exe")))
            return configured.resolveSibling(name.replace("-gui", "")).toString();
        return binary;
    }
}
