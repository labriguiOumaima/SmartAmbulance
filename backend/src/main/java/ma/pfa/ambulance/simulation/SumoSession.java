package ma.pfa.ambulance.simulation;

import java.io.IOException;
import java.net.ServerSocket;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

public final class SumoSession implements AutoCloseable {

    private final Process process;
    private final TraciClient client;
    private final Path output;

    private SumoSession(
            Process process,
            TraciClient client,
            Path output
    ) {
        this.process = process;
        this.client = client;
        this.output = output;
    }

    public TraciClient client() {
        return client;
    }

    public Path output() {
        return output;
    }

    public static SumoSession open(
            SumoConfiguration config,
            boolean gui
    ) throws IOException, InterruptedException {

        return open(config, gui, config.scenario());
    }

    public static SumoSession open(
            SumoConfiguration config,
            boolean gui,
            Path scenario
    ) throws IOException, InterruptedException {

        if (!Files.isRegularFile(scenario)) {
            throw new IOException(
                    "Scénario SUMO introuvable : " + scenario
            );
        }

        Path output = config.root()
                .resolve("resultats_backend")
                .resolve(UUID.randomUUID().toString());

        Files.createDirectories(output);

        int port;

        try (var available = new ServerSocket(0)) {
            port = available.getLocalPort();
        }

        var args = new ArrayList<>(List.of(
                config.binary(gui),
                "-c", scenario.toAbsolutePath().toString(),
                "--remote-port", Integer.toString(port),
                "--no-step-log", "true",
                "--tripinfo-output",
                output.resolve("trajets.xml").toString(),
                "--summary-output",
                output.resolve("resume.xml").toString(),
                "--vehroute-output",
                output.resolve("itineraires.xml").toString()
        ));

        if (gui) {
            args.addAll(List.of(
                    "--start",
                    "--quit-on-end",
                    "--delay", "0"
            ));
        }

        Process process = new ProcessBuilder(args)
                .redirectErrorStream(true)
                .redirectOutput(
                        output.resolve("sumo.log").toFile()
                )
                .start();

        try {
            IOException last = null;

            for (int attempt = 0; attempt < 100; attempt++) {
                if (!process.isAlive()) {
                    throw new IOException(
                            "SUMO s'est arrêté. Voir "
                            + output.resolve("sumo.log")
                    );
                }

                try {
                    return new SumoSession(
                            process,
                            new TraciClient(port),
                            output
                    );
                } catch (IOException e) {
                    last = e;
                    Thread.sleep(100);
                }
            }

            throw new IOException(
                    "Connexion à SUMO impossible. Voir "
                    + output.resolve("sumo.log"),
                    last
            );

        } catch (IOException | InterruptedException | RuntimeException e) {
            stop(process);
            throw e;
        }
    }

    private static void stop(Process process) {
        if (!process.isAlive()) {
            return;
        }

        process.destroy();

        try {
            if (!process.waitFor(3, TimeUnit.SECONDS)) {
                process.destroyForcibly();
            }
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void close() throws IOException {
        try {
            client.close();
        } finally {
            try {
                if (!process.waitFor(3, TimeUnit.SECONDS)) {
                    stop(process);
                }
            } catch (InterruptedException e) {
                stop(process);
                Thread.currentThread().interrupt();
            }
        }
    }
}