package udp;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.SocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

import org.json.JSONException;
import org.json.JSONObject;

import common.net.JsonUtils;
import common.net.Protocol;

/**
 * Servidor UDP (version reducida): el cliente envia su nombre y el servidor responde con una imagen.
 *
 * Uso: gradlew runUdpServer  [-Pport=8080]
 *
 * Detalles de UDP que se resuelven aqui:
 *  - Un datagrama UDP tiene un maximo de ~65 507 bytes, y una imagen puede ser mas grande.
 *    Por eso la imagen se FRAGMENTA en varios datagramas "image_chunk" numerados (seq / total).
 *  - UDP no garantiza orden ni entrega: el cliente reordena por "seq" y, si falta algun
 *    fragmento, repite la peticion (el requestId permite descartar respuestas viejas).
 *  - No hay conexion: cada datagrama se procesa de forma independiente y el servidor nunca se bloquea.
 *
 * Que imagen se envia: se elige de forma deterministica segun el nombre
 * ("tu personaje de la suerte"), entre las imagenes de img/characters/.
 */
public final class UdpServer {

    public static final int DEFAULT_PORT = 8080;
    /** Bytes de imagen por fragmento: 32 KB -> ~43.7 KB en Base64, bien por debajo del limite de UDP. */
    public static final int CHUNK_BYTES = 32 * 1024;
    public static final int MAX_DATAGRAM = 65507;
    static final String IMAGES_DIR = "img/characters";

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    private UdpServer() {
    }

    public static void main(String[] args) {
        int port = DEFAULT_PORT;
        if (args.length > 0) {
            try {
                port = Integer.parseInt(args[0]);
            } catch (NumberFormatException e) {
                System.err.println("Puerto inválido '" + args[0] + "', se usa " + DEFAULT_PORT);
            }
        }
        List<Path> images = loadImages();
        if (images.isEmpty()) {
            System.err.println("No hay imágenes en " + IMAGES_DIR + ". Ejecuta desde la raíz del proyecto.");
            System.exit(1);
        }

        try (DatagramSocket socket = new DatagramSocket(port)) {
            log("=====================================================");
            log(" Servidor UDP escuchando en el puerto " + port + " (" + images.size() + " imágenes disponibles)");
            log(" Ctrl+C para detener.");
            log("=====================================================");
            byte[] buffer = new byte[MAX_DATAGRAM];
            while (true) {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                try {
                    socket.receive(packet);
                    handle(socket, packet, images);
                } catch (IOException | RuntimeException e) {
                    // un datagrama problematico nunca tumba al servidor
                    log("Error procesando datagrama: " + e.getMessage());
                }
            }
        } catch (IOException e) {
            System.err.println("No se pudo abrir el puerto UDP " + port + ": " + e.getMessage());
            System.exit(1);
        }
    }

    private static void handle(DatagramSocket socket, DatagramPacket packet, List<Path> images) throws IOException {
        SocketAddress client = packet.getSocketAddress();
        String text = new String(packet.getData(), 0, packet.getLength(), StandardCharsets.UTF_8);

        JSONObject msg;
        try {
            msg = new JSONObject(text);
        } catch (JSONException e) {
            log("<- " + client + " JSON inválido");
            reply(socket, client, Protocol.error(Protocol.E_INVALID_JSON, "El datagrama no es un objeto JSON válido."));
            return;
        }
        log("<- " + client + " " + JsonUtils.preview(msg));

        String type = msg.optString("type", "");
        JSONObject payload = msg.optJSONObject("payload");
        if (type.isEmpty()) {
            reply(socket, client, Protocol.error(Protocol.E_MISSING_FIELD, "Falta el campo \"type\"."));
            return;
        }
        if (!Protocol.HELLO.equals(type)) {
            reply(socket, client, Protocol.error(Protocol.E_UNKNOWN_TYPE,
                    "Tipo desconocido: \"" + type + "\". En UDP solo existe \"hello\" con {name}."));
            return;
        }
        if (payload == null || !payload.has("name")) {
            reply(socket, client, Protocol.error(Protocol.E_MISSING_FIELD, "El mensaje hello necesita payload.name"));
            return;
        }
        String name = String.valueOf(payload.get("name")).trim();
        if (name.isEmpty() || name.length() > 20) {
            reply(socket, client, Protocol.error(Protocol.E_INVALID_VALUE, "El nombre debe tener entre 1 y 20 caracteres."));
            return;
        }
        String requestId = payload.optString("requestId", "sin-id");

        // Imagen "de la suerte" segun el nombre (siempre la misma para el mismo nombre)
        Path image = images.get(Math.floorMod(name.toLowerCase(Locale.ROOT).hashCode(), images.size()));
        byte[] bytes = Files.readAllBytes(image);
        String imageName = image.getFileName().toString();
        String character = prettyName(imageName);
        int total = Math.max(1, (bytes.length + CHUNK_BYTES - 1) / CHUNK_BYTES);

        for (int seq = 0; seq < total; seq++) {
            byte[] part = Arrays.copyOfRange(bytes, seq * CHUNK_BYTES, Math.min(bytes.length, (seq + 1) * CHUNK_BYTES));
            JSONObject chunk = Protocol.message(Protocol.IMAGE_CHUNK, new JSONObject()
                    .put("requestId", requestId)
                    .put("seq", seq)
                    .put("total", total)
                    .put("totalBytes", bytes.length)
                    .put("imageName", imageName)
                    .put("message", "¡Hola, " + name + "! Tu personaje de la suerte es " + character + ".")
                    .put("data", Base64.getEncoder().encodeToString(part)));
            reply(socket, client, chunk);
            pause(); // pequena pausa para no desbordar el buffer de recepcion del cliente
        }
        log("-> " + client + " imagen " + imageName + " (" + bytes.length + " bytes en " + total + " fragmentos)");
    }

    private static void reply(DatagramSocket socket, SocketAddress to, JSONObject msg) throws IOException {
        byte[] data = JsonUtils.toByteArray(msg);
        if (data.length > MAX_DATAGRAM) {
            throw new IOException("Datagrama demasiado grande: " + data.length);
        }
        if (!Protocol.IMAGE_CHUNK.equals(msg.getString("type"))) {
            log("-> " + to + " " + msg);
        }
        socket.send(new DatagramPacket(data, data.length, to));
    }

    private static List<Path> loadImages() {
        List<Path> list = new ArrayList<>();
        try (var stream = Files.list(Path.of(IMAGES_DIR))) {
            stream.filter(p -> p.toString().toLowerCase(Locale.ROOT).matches(".*\\.(jpg|jpeg|png)$"))
                    .sorted()
                    .forEach(list::add);
        } catch (IOException e) {
            log("No se pudo leer " + IMAGES_DIR + ": " + e.getMessage());
        }
        return list;
    }

    /** "ian_malcolm.jpg" -> "Ian Malcolm" */
    static String prettyName(String fileName) {
        String base = fileName.replaceAll("\\.[^.]+$", "").replace('_', ' ');
        StringBuilder sb = new StringBuilder();
        for (String w : base.split(" ")) {
            if (!w.isEmpty()) {
                sb.append(sb.length() == 0 ? "" : " ").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
            }
        }
        return sb.toString();
    }

    private static void pause() {
        try {
            Thread.sleep(2);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    static synchronized void log(String msg) {
        System.out.println("[" + LocalTime.now().format(TIME) + "] " + msg);
    }
}
