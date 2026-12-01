package ma.pfa.ambulance.simulation;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

import ma.pfa.ambulance.dto.Point;

public final class TraciClient implements AutoCloseable {

    private final Socket socket;
    private final DataInputStream input;
    private final DataOutputStream output;

    public TraciClient(int port) throws IOException {
        socket = new Socket();

        try {
            socket.connect(
                    new InetSocketAddress("127.0.0.1", port), 1000
            );
            socket.setSoTimeout(10000);
            socket.setTcpNoDelay(true);

            input = new DataInputStream(
                    new BufferedInputStream(socket.getInputStream())
            );
            output = new DataOutputStream(
                    new BufferedOutputStream(socket.getOutputStream())
            );
        } catch (IOException e) {
            socket.close();
            throw e;
        }
    }

    public void step(int second) throws IOException {
        exchange(0x02, bytes(out -> out.writeDouble(second)));
    }

    public List<String> vehicles() throws IOException {
        return strings(variable(0xA4, 0x00, ""));
    }

    public List<String> arrived() throws IOException {
        return strings(variable(0xAB, 0x7A, ""));
    }

    public List<String> teleported() throws IOException {
        return strings(variable(0xAB, 0x76, ""));
    }

    public String road(String id) throws IOException {
        return readString(variable(0xA4, 0x50, id));
    }

    public List<String> route(String id) throws IOException {
        return strings(variable(0xA4, 0x54, id));
    }

    public double speed(String id) throws IOException {
        return variable(0xA4, 0x40, id).readDouble();
    }

    public double distance(String id) throws IOException {
        return variable(0xA4, 0x84, id).readDouble();
    }

    public double length(String id) throws IOException {
        return variable(0xA4, 0x44, id).readDouble();
    }

    public boolean atCareStop(String id) throws IOException {
        return (variable(0xA4, 0xB5, id).readInt() & 16) != 0;
    }

    public Point position(String id) throws IOException {
        var value = variable(0xA4, 0x42, id);
        return geo(value.readDouble(), value.readDouble());
    }

    public Point geo(double x, double y) throws IOException {
        var value = variable(0xAB, 0x82, "", bytes(out -> {
            out.writeByte(0x0F);
            out.writeInt(2);

            out.writeByte(0x01);
            out.writeDouble(x);
            out.writeDouble(y);

            out.writeByte(0x07);
            out.writeByte(0x00);
        }));

        double longitude = value.readDouble();
        double latitude = value.readDouble();

        return new Point(latitude, longitude);
    }

    public void setRoute(String id, List<String> edges)
            throws IOException {

        exchange(0xC4, bytes(out -> {
            out.writeByte(0x57);
            writeString(out, id);

            out.writeByte(0x0E);
            out.writeInt(edges.size());

            for (String edge : edges) {
                writeString(out, edge);
            }
        }));

        List<String> actual = route(id);
        int index = routeIndex(id);
        // SUMO peut conserver les tronçons déjà parcourus en préfixe.
        // Vérifier exactement le trajet restant à partir de l'index courant.
        if (index < 0 || index >= actual.size() || !edges.equals(actual.subList(index, actual.size()))) {
            throw new IOException("SUMO n'a pas enregistré le trajet restant demandé."
                    + " Index=" + index + ", demandé=" + edges + ", enregistré=" + actual);
        }
    }

    public record NextLight(
            String id,
            int linkIndex,
            double distance,
            char state
    ) {}

    public List<NextLight> nextLights(String vehicleId)
            throws IOException {

        var in = variable(0xA4, 0x70, vehicleId);

        in.readInt();

        expectType(in, 0x09);
        int count = in.readInt();

        if (count < 0 || count > 10000) {
            throw new IOException("Nombre de feux TraCI invalide.");
        }

        var result = new ArrayList<NextLight>();

        for (int i = 0; i < count; i++) {
            expectType(in, 0x0C);
            String id = readString(in);

            expectType(in, 0x09);
            int index = in.readInt();

            expectType(in, 0x0B);
            double distance = in.readDouble();

            expectType(in, 0x08);
            char state = (char) in.readUnsignedByte();

            result.add(
                    new NextLight(id, index, distance, state)
            );
        }

        return List.copyOf(result);
    }

    public String lightState(String id) throws IOException {
        return readString(variable(0xA2, 0x20, id));
    }

    public String lightProgram(String id) throws IOException {
        return readString(variable(0xA2, 0x29, id));
    }

    public int lightPhase(String id) throws IOException {
        return variable(0xA2, 0x28, id).readInt();
    }

    public double lightSpent(String id) throws IOException {
        return variable(0xA2, 0x38, id).readDouble();
    }

    public double lightRemaining(String id, double now)
            throws IOException {

        double nextSwitch =
                variable(0xA2, 0x2D, id).readDouble();

        return Math.max(0, nextSwitch - now);
    }

    public int laneVehicleCount(String lane) throws IOException {
        return variable(0xA3, 0x10, lane).readInt();
    }

    public void setLightState(String id, String state)
            throws IOException {

        exchange(0xC2, bytes(out -> {
            out.writeByte(0x20);
            writeString(out, id);
            out.writeByte(0x0C);
            writeString(out, state);
        }));
    }

    public void setLightProgram(String id, String program)
            throws IOException {

        exchange(0xC2, bytes(out -> {
            out.writeByte(0x23);
            writeString(out, id);
            out.writeByte(0x0C);
            writeString(out, program);
        }));
    }

    public void setLightPhase(String id, int phase)
            throws IOException {

        exchange(0xC2, bytes(out -> {
            out.writeByte(0x22);
            writeString(out, id);
            out.writeByte(0x09);
            out.writeInt(phase);
        }));
    }

    public void setLightRemaining(String id, double seconds)
            throws IOException {

        exchange(0xC2, bytes(out -> {
            out.writeByte(0x24);
            writeString(out, id);
            out.writeByte(0x0B);
            out.writeDouble(seconds);
        }));
    }

    public int routeIndex(String vehicleId) throws IOException {
        return variable(0xA4, 0x69, vehicleId).readInt();
    }

    public String lane(String vehicleId) throws IOException {
        return readString(variable(0xA4, 0x51, vehicleId));
    }

    public double lanePosition(String vehicleId) throws IOException {
        return variable(0xA4, 0x56, vehicleId).readDouble();
    }

    public int stopState(String vehicleId) throws IOException {
        return variable(0xA4, 0xB5, vehicleId).readInt();
    }

    public void addRoute(String routeId, List<String> edges)
            throws IOException {
        if (edges == null || edges.isEmpty()) {
            throw new IOException("Impossible de créer une route vide.");
        }

        exchange(0xC6, bytes(out -> {
            out.writeByte(0x80);
            writeString(out, routeId);
            out.writeByte(0x0E);
            out.writeInt(edges.size());
            for (String edge : edges) writeString(out, edge);
        }));
    }

    /**
     * Programme un véhicule immobilisé sur la chaussée.
     * La route doit exister et autoriser DEFAULT_VEHTYPE (passenger).
     * SUMO conserve ses contrôles d'insertion : une place occupée
     * peut retarder l'apparition du véhicule.
     */
    public void addStoppedVehicle(
            String vehicleId,
            String routeId,
            String edgeId,
            int laneIndex,
            double stopPosition,
            double durationSeconds
    ) throws IOException {
        if (laneIndex < 0 || laneIndex > 127) {
            throw new IOException("Index de voie non pris en charge : " + laneIndex);
        }
        if (!Double.isFinite(stopPosition) || stopPosition <= 10
                || !Double.isFinite(durationSeconds) || durationSeconds <= 0) {
            throw new IOException("Position ou durée d'incident invalide.");
        }

        List<String> values = List.of(
                routeId, "DEFAULT_VEHTYPE", "now",
                Integer.toString(laneIndex), Double.toString(stopPosition - 1),
                "0", "current", "max", "current", "", "", ""
        );

        exchange(0xC4, bytes(out -> {
            out.writeByte(0x85);
            writeString(out, vehicleId);
            out.writeByte(0x0F);
            out.writeInt(14);
            for (String value : values) {
                out.writeByte(0x0C);
                writeString(out, value);
            }
            out.writeByte(0x09);
            out.writeInt(0);
            out.writeByte(0x09);
            out.writeInt(0);
        }));

        // Désactive les changements de voie autonomes, conserve
        // la prévention des collisions et les distances de sécurité.
        exchange(0xC4, bytes(out -> {
            out.writeByte(0xB6);
            writeString(out, vehicleId);
            out.writeByte(0x09);
            out.writeInt(512);
        }));

        // Arrêt sur la voie : aucun indicateur de stationnement.
        exchange(0xC4, bytes(out -> {
            out.writeByte(0x12);
            writeString(out, vehicleId);
            out.writeByte(0x0F);
            out.writeInt(4);
            out.writeByte(0x0C);
            writeString(out, edgeId);
            out.writeByte(0x0B);
            out.writeDouble(stopPosition);
            out.writeByte(0x08);
            out.writeByte(laneIndex);
            out.writeByte(0x0B);
            out.writeDouble(durationSeconds);
        }));
    }

    private DataInputStream variable(
            int command,
            int variable,
            String id
    ) throws IOException {
        return variable(command, variable, id, new byte[0]);
    }

    private DataInputStream variable(
            int command,
            int variable,
            String id,
            byte[] extra
    ) throws IOException {

        var response = exchange(command, bytes(out -> {
            out.writeByte(variable);
            writeString(out, id);
            out.write(extra);
        }));

        if (commandCode(response) != command + 0x10
                || response.readUnsignedByte() != variable
                || !readString(response).equals(id)) {

            throw new IOException("Réponse TraCI inattendue.");
        }

        response.readUnsignedByte();
        return response;
    }

    private DataInputStream exchange(
            int command,
            byte[] payload
    ) throws IOException {

        int size = payload.length + 2;

        if (size <= 255) {
            output.writeInt(size + 4);
            output.writeByte(size);
        } else {
            size = payload.length + 6;
            output.writeInt(size + 4);
            output.writeByte(0);
            output.writeInt(size);
        }

        output.writeByte(command);
        output.write(payload);
        output.flush();

        int length = input.readInt() - 4;

        if (length < 0 || length > 16_777_216) {
            throw new IOException(
                    "Taille de réponse TraCI invalide."
            );
        }

        byte[] data = new byte[length];
        input.readFully(data);

        var response = new DataInputStream(
                new ByteArrayInputStream(data)
        );

        int responseCommand = commandCode(response);
        int status = response.readUnsignedByte();
        String message = readString(response);

        if (responseCommand != command || status != 0) {
            throw new IOException("TraCI : " + message);
        }

        return response;
    }

    private static int commandCode(DataInputStream in)
            throws IOException {

        if (in.readUnsignedByte() == 0) {
            in.readInt();
        }

        return in.readUnsignedByte();
    }

    private static void expectType(
            DataInputStream in,
            int expected
    ) throws IOException {

        int actual = in.readUnsignedByte();

        if (actual != expected) {
            throw new IOException(
                    "Type TraCI inattendu : " + actual
                    + ", attendu : " + expected
            );
        }
    }

    private static void writeString(
            DataOutputStream out,
            String text
    ) throws IOException {

        byte[] data = text.getBytes(StandardCharsets.UTF_8);

        out.writeInt(data.length);
        out.write(data);
    }

    private static String readString(DataInputStream in)
            throws IOException {

        int length = in.readInt();

        if (length < 0 || length > in.available()) {
            throw new IOException("Texte TraCI invalide.");
        }

        return new String(
                in.readNBytes(length),
                StandardCharsets.UTF_8
        );
    }

    private static List<String> strings(DataInputStream in)
            throws IOException {

        int size = in.readInt();

        if (size < 0 || size > in.available() / 4) {
            throw new IOException("Liste TraCI invalide.");
        }

        var result = new ArrayList<String>();

        for (int i = 0; i < size; i++) {
            result.add(readString(in));
        }

        return List.copyOf(result);
    }

    private interface Writer {
        void write(DataOutputStream out) throws IOException;
    }

    private static byte[] bytes(Writer writer)
            throws IOException {

        var data = new ByteArrayOutputStream();
        writer.write(new DataOutputStream(data));

        return data.toByteArray();
    }

    @Override
    public void close() throws IOException {
        try {
            exchange(0x7F, new byte[0]);
        } finally {
            socket.close();
        }
    }
}
