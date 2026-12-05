package tcp.server;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

import common.net.ImageUtils;

/**
 * Servidor TCP del juego "¿Quién lo dijo?".
 *
 * Uso: gradlew runServer  [-Pport=8080]
 *
 * - Acepta clientes en un bucle infinito. Cada cliente se atiende en su propio hilo
 *   (ClientHandler), asi el servidor siempre queda disponible para nuevos clientes.
 * - Carga los personajes desde data/characters.json y el marcador desde data/leaderboard.json.
 */
public final class GameServer {

    public static final int DEFAULT_PORT = 8080;
    public static final String CHARACTERS_FILE = "data/characters.json";
    public static final String LEADERBOARD_FILE = "data/leaderboard.json";
    public static final String WIN_IMAGE = "img/win.jpg";
    public static final String LOSE_IMAGE = "img/lose.jpg";

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final Map<String, String> IMAGE_CACHE = new ConcurrentHashMap<>();

    private GameServer() {
    }

    public static void main(String[] args) {
        int port = parsePort(args.length > 0 ? args[0] : null);

        CharacterBank bank;
        try {
            bank = CharacterBank.load(Path.of(CHARACTERS_FILE));
        } catch (IOException e) {
            System.err.println("No se pudo iniciar el servidor: " + e.getMessage());
            System.err.println("Ejecuta el servidor desde la carpeta raiz del proyecto (gradlew runServer lo hace solo).");
            System.exit(1);
            return;
        }
        for (String img : new String[] {WIN_IMAGE, LOSE_IMAGE}) {
            if (!Files.exists(Path.of(img))) {
                log("AVISO: falta " + img + " (el juego funciona, pero sin esa imagen)");
            }
        }
        Leaderboard leaderboard = new Leaderboard(Path.of(LEADERBOARD_FILE));
        ScheduledExecutorService timer = Executors.newScheduledThreadPool(1, r -> {
            Thread t = new Thread(r, "temporizador");
            t.setDaemon(true);
            return t;
        });
        ExecutorService clients = Executors.newCachedThreadPool();

        try (ServerSocket server = new ServerSocket(port)) {
            log("=====================================================");
            log(" Servidor TCP '¿Quién lo dijo?' escuchando en el puerto " + port);
            log(" Personajes cargados: " + bank.size() + " (4 frases cada uno)");
            log(" IPs de esta máquina (para conectar el cliente remoto): " + localIps());
            log(" Ctrl+C para detener.");
            log("=====================================================");
            while (true) {
                try {
                    Socket socket = server.accept();
                    clients.execute(new ClientHandler(socket, bank, leaderboard, timer));
                } catch (IOException e) {
                    log("Error aceptando un cliente: " + e.getMessage() + " (se sigue escuchando)");
                }
            }
        } catch (IOException e) {
            System.err.println("No se pudo abrir el puerto " + port + ": " + e.getMessage()
                    + "\n¿Ya hay otro programa usando ese puerto? Prueba con -Pport=<otro>.");
            System.exit(1);
        }
    }

    static int parsePort(String text) {
        if (text == null || text.isBlank()) {
            return DEFAULT_PORT;
        }
        try {
            int port = Integer.parseInt(text.trim());
            if (port < 1 || port > 65535) {
                throw new NumberFormatException();
            }
            return port;
        } catch (NumberFormatException e) {
            System.err.println("Puerto inválido '" + text + "'. Se usa el puerto por defecto " + DEFAULT_PORT);
            return DEFAULT_PORT;
        }
    }

    /** Devuelve la imagen en Base64 (con cache). null si no se puede leer. */
    static String imageBase64(String path) {
        String cached = IMAGE_CACHE.get(path);
        if (cached != null) {
            return cached;
        }
        try {
            String b64 = ImageUtils.toBase64(ImageUtils.readImage(path));
            IMAGE_CACHE.put(path, b64);
            return b64;
        } catch (IOException e) {
            log("ERROR leyendo imagen " + path + ": " + e.getMessage());
            return null;
        }
    }

    static String localIps() {
        StringBuilder sb = new StringBuilder();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) {
                    continue;
                }
                for (InetAddress addr : Collections.list(ni.getInetAddresses())) {
                    if (addr instanceof Inet4Address) {
                        sb.append(sb.length() == 0 ? "" : ", ").append(addr.getHostAddress());
                    }
                }
            }
        } catch (IOException e) {
            return "desconocidas";
        }
        return sb.length() == 0 ? "solo localhost" : sb.toString();
    }

    public static synchronized void log(String msg) {
        System.out.println("[" + LocalTime.now().format(TIME) + "] " + msg);
    }
}
