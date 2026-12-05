package udp;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;

import org.json.JSONException;
import org.json.JSONObject;

import common.gui.ClientGui;
import common.net.JsonUtils;
import common.net.Protocol;

/**
 * Cliente grafico UDP: el usuario escribe su nombre, se envia al servidor y se muestra la imagen recibida.
 *
 * Uso: gradlew runUdpClient  [-Phost=localhost -Pport=8080]
 *
 * - Reensambla la imagen a partir de los fragmentos "image_chunk" (pueden llegar desordenados).
 * - Si en 3 s no llegan todos los fragmentos, reintenta (hasta 3 veces). Asi se maneja la
 *   perdida de paquetes propia de UDP o que el servidor no este encendido.
 */
public final class UdpClient {

    static final int TIMEOUT_MS = 3000;
    static final int MAX_RETRIES = 3;

    private final InetAddress address;
    private final int port;
    private final ClientGui gui;
    private volatile boolean busy = false;

    public UdpClient(InetAddress address, String host, int port) {
        this.address = address;
        this.port = port;
        this.gui = new ClientGui("UDP - Nombre e imagen - " + host + ":" + port);
    }

    public static void main(String[] args) {
        String host = args.length > 0 ? args[0] : "localhost";
        int port = 8080;
        if (args.length > 1) {
            try {
                port = Integer.parseInt(args[1]);
            } catch (NumberFormatException e) {
                System.err.println("Puerto inválido '" + args[1] + "', se usa 8080");
            }
        }
        try {
            new UdpClient(InetAddress.getByName(host), host, port).start();
        } catch (UnknownHostException e) {
            System.err.println("Host desconocido: " + host);
            System.exit(1);
        }
    }

    private void start() {
        gui.setSubmitListener(this::onName);
        gui.setOnClose(() -> System.exit(0));
        gui.show(false);
        gui.appendOutput("Cliente UDP -> servidor " + address.getHostAddress() + ":" + port);
        gui.appendOutput("Escribe tu nombre y presiona Enter. El servidor te responderá con una imagen.");
        gui.appendOutput("(Puedes enviar varios nombres. 'salir' para cerrar)");
    }

    private void onName(String name) {
        if (name.equalsIgnoreCase("salir") || name.equalsIgnoreCase("quit")) {
            gui.close();
            return;
        }
        if (busy) {
            gui.appendOutput("Espera, todavía estoy recibiendo la imagen anterior...");
            return;
        }
        busy = true;
        // la red se usa en otro hilo para no congelar la ventana
        new Thread(() -> {
            try {
                request(name);
            } finally {
                busy = false;
            }
        }, "udp-request").start();
    }

    private void request(String name) {
        String requestId = UUID.randomUUID().toString().substring(0, 8);
        JSONObject hello = Protocol.message(Protocol.HELLO, new JSONObject().put("name", name).put("requestId", requestId));
        byte[] out = JsonUtils.toByteArray(hello);

        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setSoTimeout(TIMEOUT_MS);
            socket.setReceiveBufferSize(1024 * 1024);
            for (int attempt = 1; attempt <= MAX_RETRIES; attempt++) {
                System.out.println("-> " + hello + (attempt > 1 ? " (reintento " + attempt + ")" : ""));
                socket.send(new DatagramPacket(out, out.length, address, port));
                if (receiveImage(socket, requestId)) {
                    return;
                }
                gui.appendOutput("No llegó la respuesta completa (intento " + attempt + "/" + MAX_RETRIES + ").");
            }
            gui.appendOutput("[ERROR] El servidor UDP no respondió. ¿Está encendido en " + address.getHostAddress() + ":" + port + "?");
        } catch (IOException e) {
            gui.appendOutput("[ERROR] Problema de red: " + e.getMessage());
        } catch (IllegalArgumentException e) {
            gui.appendOutput("[ERROR] Se recibió un fragmento de imagen dañado (Base64 inválido).");
        }
    }

    /** @return true si se recibio la imagen completa o un error definitivo del servidor. */
    private boolean receiveImage(DatagramSocket socket, String requestId) throws IOException {
        byte[] buffer = new byte[UdpServer.MAX_DATAGRAM];
        String[] parts = null;
        int received = 0;
        String message = "";
        while (true) {
            DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
            try {
                socket.receive(packet);
            } catch (SocketTimeoutException e) {
                return false;
            }
            JSONObject msg;
            try {
                msg = new JSONObject(new String(packet.getData(), 0, packet.getLength(), StandardCharsets.UTF_8));
            } catch (JSONException e) {
                continue; // datagrama corrupto: se ignora
            }
            JSONObject p = msg.optJSONObject("payload");
            if (p == null) {
                continue;
            }
            if (Protocol.ERROR.equals(msg.optString("type"))) {
                System.out.println("<- " + msg);
                gui.appendOutput("[Error " + p.optString("code") + "] " + p.optString("message"));
                return true;
            }
            if (!Protocol.IMAGE_CHUNK.equals(msg.optString("type")) || !requestId.equals(p.optString("requestId"))) {
                continue; // respuesta de otra peticion (vieja): se descarta
            }
            int total = p.optInt("total", 0);
            int seq = p.optInt("seq", -1);
            if (total <= 0 || total > 1000 || seq < 0 || seq >= total) {
                continue;
            }
            if (parts == null) {
                parts = new String[total];
            }
            if (parts.length == total && parts[seq] == null) {
                parts[seq] = p.optString("data");
                received++;
                message = p.optString("message");
                System.out.println("<- image_chunk " + (seq + 1) + "/" + total + " (" + p.optString("imageName") + ")");
            }
            if (received == total) {
                ByteArrayOutputStream image = new ByteArrayOutputStream();
                for (String part : parts) {
                    image.write(Base64.getDecoder().decode(part));
                }
                gui.appendOutput("\n" + message + "  [" + total + " fragmento(s), " + image.size() + " bytes]");
                gui.showImage(image.toByteArray());
                return true;
            }
        }
    }
}
