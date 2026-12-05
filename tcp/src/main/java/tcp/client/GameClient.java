package tcp.client;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import javax.swing.JOptionPane;
import javax.swing.Timer;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import common.gui.ClientGui;
import common.net.ImageUtils;
import common.net.JsonUtils;
import common.net.NetworkUtils;
import common.net.Protocol;

/**
 * Cliente grafico TCP del juego "¿Quién lo dijo?".
 *
 * Uso: gradlew runClient  [-Phost=localhost -Pport=8080]
 *
 * - Usa la GUI del codigo base (ClientGui: imagen arriba, caja de texto + Submit, salida abajo).
 * - Un hilo lector recibe los mensajes JSON del servidor y actualiza la GUI.
 * - Lo que escribe el usuario se traduce a mensajes JSON segun la fase del juego.
 * - El temporizador mostrado en el titulo se sincroniza con "remainingSeconds" del servidor
 *   (el servidor es quien realmente controla el tiempo).
 */
public final class GameClient {

    private static final int CONNECT_TIMEOUT_MS = 5000;

    /** Fase del juego segun el ultimo mensaje recibido (para interpretar lo que escribe el usuario). */
    private enum Phase { NAME, MENU, PLAYING, CONTINUE, CLOSED }

    private final String host;
    private final int port;
    private final ClientGui gui;
    private Socket socket;
    private OutputStream out;
    private volatile Phase phase = Phase.NAME;

    // temporizador visual
    private final Timer countdown;
    private volatile long deadlineMillis = 0;
    private volatile String status = "";

    public GameClient(String host, int port) {
        this.host = host;
        this.port = port;
        this.gui = new ClientGui("¿Quién lo dijo? - " + host + ":" + port);
        this.countdown = new Timer(250, e -> refreshTitle());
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
        new GameClient(host, port).start();
    }

    private void start() {
        gui.setSubmitListener(this::onUserInput);
        gui.setOnClose(this::onWindowClosed);
        gui.show(false);
        gui.appendOutput("Conectando a " + host + ":" + port + " ...");

        try {
            socket = new Socket();
            socket.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MS);
            out = socket.getOutputStream();
        } catch (IOException e) {
            String msg = "No se pudo conectar a " + host + ":" + port + " (" + e.getMessage() + ").\n"
                    + "¿Está el servidor encendido? ¿El host/puerto son correctos? ¿El firewall permite el puerto?";
            System.err.println(msg);
            gui.appendOutput("[ERROR] " + msg);
            gui.setInputEnabled(false);
            JOptionPane.showMessageDialog(null, msg, "Error de conexión", JOptionPane.ERROR_MESSAGE);
            System.exit(1);
            return;
        }
        gui.appendOutput("Conectado.\n");
        countdown.start();

        Thread reader = new Thread(this::readLoop, "lector-red");
        reader.start();
    }

    // ------------------------------------------------------------------
    // Recepcion (hilo lector)
    // ------------------------------------------------------------------

    private void readLoop() {
        try {
            InputStream in = socket.getInputStream();
            while (phase != Phase.CLOSED) {
                byte[] data = NetworkUtils.receive(in);
                if (data == null) {
                    break;
                }
                JSONObject msg;
                try {
                    msg = JsonUtils.fromByteArray(data);
                } catch (JSONException e) {
                    gui.appendOutput("[!] El servidor envió un mensaje que no es JSON válido; se ignora.");
                    continue;
                }
                System.out.println("<- " + JsonUtils.preview(msg));
                try {
                    handle(msg);
                } catch (JSONException | IllegalArgumentException e) {
                    gui.appendOutput("[!] Mensaje del servidor con formato inesperado: " + e.getMessage());
                }
            }
        } catch (IOException e) {
            if (phase != Phase.CLOSED) {
                gui.appendOutput("\n[ERROR] Se perdió la conexión con el servidor: " + e.getMessage());
            }
        }
        if (phase != Phase.CLOSED) {
            gui.appendOutput("\nEl servidor cerró la conexión.");
        }
        disconnect();
    }

    private void handle(JSONObject msg) {
        String type = msg.optString("type", "");
        JSONObject p = msg.optJSONObject("payload");
        if (p == null) {
            p = new JSONObject();
        }
        syncTimer(p);

        switch (type) {
            case Protocol.WELCOME:
                phase = Phase.NAME;
                gui.appendOutput(p.optString("message"));
                status = "Escribe tu nombre";
                break;
            case Protocol.GREETING:
                gui.appendOutput(p.optString("message"));
                printLeaderboard(p.optJSONArray("leaderboard"));
                break;
            case Protocol.MENU:
                phase = Phase.MENU;
                status = "Menú";
                gui.appendOutput("\n" + p.optString("message"));
                break;
            case Protocol.GAME_START:
                phase = Phase.PLAYING;
                deadlineMillis = System.currentTimeMillis() + p.optInt("durationSeconds", 60) * 1000L;
                gui.appendOutput("\n=========== ¡NUEVA PARTIDA! ===========");
                gui.appendOutput(p.optString("message"));
                gui.appendOutput(p.optString("scoring"));
                gui.appendOutput("(También puedes escribir el nombre directamente, sin 'guess')");
                break;
            case Protocol.QUESTION:
                phase = Phase.PLAYING;
                showImage(p);
                status = "Aciertos " + p.optInt("correctCount") + "/" + p.optInt("goal") + " | Puntos " + p.optInt("score");
                gui.appendOutput("\n--- Frase #" + p.optInt("round") + " (pista " + p.optInt("hintNumber") + "/"
                        + p.optInt("totalHints") + ", vale " + p.optInt("pointsAvailable") + " pts) ---");
                gui.appendOutput("  \"" + p.optString("quote") + "\"");
                gui.appendOutput("¿Quién lo dijo?");
                break;
            case Protocol.HINT:
                gui.appendOutput("Pista " + p.optInt("hintNumber") + "/" + p.optInt("totalHints") + " (ahora vale "
                        + p.optInt("pointsAvailable") + " pts):");
                gui.appendOutput("  \"" + p.optString("quote") + "\"");
                break;
            case Protocol.RESULT:
                gui.appendOutput((p.optBoolean("correct") ? "[OK] " : "[X] ") + p.optString("message"));
                status = "Aciertos " + p.optInt("correctCount") + "/" + p.optInt("goal") + " | Puntos " + p.optInt("score");
                break;
            case Protocol.SKIPPED:
                gui.appendOutput("» " + p.optString("message"));
                break;
            case Protocol.GAME_OVER:
                deadlineMillis = 0;
                showImage(p);
                boolean won = "win".equals(p.optString("result"));
                status = won ? "¡GANASTE!" : "Perdiste";
                gui.appendOutput("\n=========== " + (won ? "¡VICTORIA!" : "DERROTA") + " ===========");
                gui.appendOutput(p.optString("message"));
                printLeaderboard(p.optJSONArray("leaderboard"));
                break;
            case Protocol.ASK_CONTINUE:
                phase = Phase.CONTINUE;
                gui.appendOutput("\n" + p.optString("message"));
                break;
            case Protocol.LEADERBOARD:
                printLeaderboard(p.optJSONArray("entries"));
                break;
            case Protocol.BYE:
                gui.appendOutput("\n" + p.optString("message"));
                gui.appendOutput("Puedes cerrar esta ventana.");
                phase = Phase.CLOSED;
                break;
            case Protocol.ERROR:
                gui.appendOutput("[Error " + p.optString("code") + "] " + p.optString("message")
                        + (p.has("expected") ? "  Comandos válidos ahora: " + p.getJSONArray("expected").join(", ").replace("\"", "") : ""));
                break;
            default:
                gui.appendOutput("[!] Mensaje desconocido del servidor: " + type);
        }
    }

    private void showImage(JSONObject p) {
        String b64 = p.optString("image", "");
        if (b64.isEmpty()) {
            if (p.has("imageError")) {
                gui.appendOutput("[!] " + p.optString("imageError"));
            }
            return;
        }
        try {
            gui.showImage(ImageUtils.fromBase64(b64));
        } catch (IllegalArgumentException e) {
            gui.appendOutput("[!] La imagen recibida no es Base64 válido.");
        }
    }

    private void printLeaderboard(JSONArray entries) {
        gui.appendOutput("+------ MARCADOR (TOP 10) ------------------------+");
        if (entries == null || entries.isEmpty()) {
            gui.appendOutput("|  (todavía no hay partidas registradas)          |");
        } else {
            for (int i = 0; i < entries.length(); i++) {
                JSONObject e = entries.getJSONObject(i);
                gui.appendOutput(String.format("| %2d. %-16s %5d pts  %-8s %s",
                        e.optInt("rank", i + 1), e.optString("name"), e.optInt("score"),
                        "win".equals(e.optString("result")) ? "victoria" : "derrota", e.optString("date")));
            }
        }
        gui.appendOutput("+-------------------------------------------------+");
    }

    // ------------------------------------------------------------------
    // Entrada del usuario -> mensajes JSON
    // ------------------------------------------------------------------

    private void onUserInput(String text) {
        if (phase == Phase.CLOSED) {
            gui.appendOutput("La conexión está cerrada.");
            return;
        }
        String lower = text.toLowerCase(Locale.ROOT).trim();
        String first = lower.split("\\s+")[0];
        String rest = text.trim().contains(" ") ? text.trim().substring(text.trim().indexOf(' ') + 1).trim() : "";

        // Comando de prueba: envia texto crudo (sirve para demostrar el manejo de errores del protocolo)
        if (first.equals("raw")) {
            sendRaw(rest);
            return;
        }
        // Comandos validos en cualquier fase
        if (first.equals("quit") || first.equals("salir") || first.equals("exit")) {
            send(Protocol.message(Protocol.QUIT));
            return;
        }
        if (first.equals("leaderboard") || first.equals("marcador") || first.equals("ranking")) {
            send(Protocol.message(Protocol.LEADERBOARD));
            return;
        }

        switch (phase) {
            case NAME:
                send(Protocol.message(Protocol.HELLO, new JSONObject().put("name", text.trim())));
                break;
            case MENU:
                if (first.equals("start") || first.equals("jugar") || first.equals("play")) {
                    send(Protocol.message(Protocol.START));
                } else {
                    // se envia tal cual: el servidor respondera UNKNOWN_TYPE / INVALID_STATE
                    send(Protocol.message(first));
                }
                break;
            case PLAYING:
                if (first.equals("more") || first.equals("pista") || first.equals("mas") || first.equals("más")) {
                    send(Protocol.message(Protocol.MORE));
                } else if (first.equals("next") || first.equals("siguiente") || first.equals("pasar")) {
                    send(Protocol.message(Protocol.NEXT));
                } else if (first.equals("guess") || first.equals("g")) {
                    send(Protocol.message(Protocol.GUESS, new JSONObject().put("answer", rest)));
                } else {
                    // atajo: cualquier otro texto se toma como intento
                    send(Protocol.message(Protocol.GUESS, new JSONObject().put("answer", text.trim())));
                }
                break;
            case CONTINUE:
                if (lower.matches("s|si|sí|y|yes|continue|start|jugar")) {
                    send(Protocol.message(Protocol.CONTINUE, new JSONObject().put("answer", true)));
                } else if (lower.matches("n|no")) {
                    send(Protocol.message(Protocol.CONTINUE, new JSONObject().put("answer", false)));
                } else {
                    gui.appendOutput("Responde 'si' o 'no'.");
                }
                break;
            default:
                break;
        }
    }

    private synchronized void send(JSONObject msg) {
        System.out.println("-> " + JsonUtils.preview(msg));
        try {
            NetworkUtils.send(out, JsonUtils.toByteArray(msg));
        } catch (IOException e) {
            gui.appendOutput("[ERROR] No se pudo enviar: " + e.getMessage());
            disconnect();
        }
    }

    private synchronized void sendRaw(String text) {
        System.out.println("-> (raw) " + text);
        try {
            NetworkUtils.send(out, text.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            gui.appendOutput("[ERROR] No se pudo enviar: " + e.getMessage());
            disconnect();
        }
    }

    // ------------------------------------------------------------------
    // Temporizador visual y cierre
    // ------------------------------------------------------------------

    private void syncTimer(JSONObject p) {
        if (p.has("remainingSeconds") && phase == Phase.PLAYING) {
            deadlineMillis = System.currentTimeMillis() + p.optInt("remainingSeconds") * 1000L;
        }
    }

    private void refreshTitle() {
        String time = "";
        if (phase == Phase.PLAYING && deadlineMillis > 0) {
            long left = Math.max(0, (deadlineMillis - System.currentTimeMillis() + 999) / 1000);
            time = " | Tiempo: " + left + " s";
        }
        gui.setTitle("¿Quién lo dijo? - " + host + ":" + port + (status.isEmpty() ? "" : " | " + status) + time);
    }

    private void onWindowClosed() {
        if (phase != Phase.CLOSED && out != null) {
            send(Protocol.message(Protocol.QUIT));
        }
        disconnect();
        System.exit(0);
    }

    private void disconnect() {
        phase = Phase.CLOSED;
        deadlineMillis = 0;
        gui.setInputEnabled(false);
        try {
            if (socket != null) {
                socket.close();
            }
        } catch (IOException ignored) {
            // nada que hacer
        }
    }
}
