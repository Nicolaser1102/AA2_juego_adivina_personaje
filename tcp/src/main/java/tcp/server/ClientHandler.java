package tcp.server;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import common.net.JsonUtils;
import common.net.NetworkUtils;
import common.net.Protocol;

/**
 * Atiende a UN cliente conectado por TCP. Es una maquina de estados:
 *
 * <pre>
 *   AWAITING_NAME --hello--> MENU --start--> PLAYING --(3 aciertos | 60 s)--> AWAITING_CONTINUE
 *                                                ^                                   |
 *                                                +--------- continue(true) ----------+
 *                                         continue(false) / quit --> CLOSED (bye + cierre del socket)
 * </pre>
 *
 * Hay dos hilos que pueden enviar mensajes a este cliente: el hilo lector (este Runnable)
 * y el temporizador de la partida. Por eso el estado y los envios se protegen con
 * synchronized(this).
 */
public final class ClientHandler implements Runnable {

    /** Tiempo maximo que un cliente puede estar sin enviar nada (fuera de partida). */
    static final int IDLE_TIMEOUT_MS = 5 * 60 * 1000;
    private static final String NAME_PATTERN = "[\\p{L}\\p{N} _.\\-]{1,20}";

    enum State { AWAITING_NAME, MENU, PLAYING, AWAITING_CONTINUE, CLOSED }

    private final Socket socket;
    private final CharacterBank bank;
    private final Leaderboard leaderboard;
    private final ScheduledExecutorService timer;
    private final String clientId;

    private InputStream in;
    private OutputStream out;
    private State state = State.AWAITING_NAME;
    private String playerName;
    private GameSession session;
    private ScheduledFuture<?> timeoutTask;

    public ClientHandler(Socket socket, CharacterBank bank, Leaderboard leaderboard, ScheduledExecutorService timer) {
        this.socket = socket;
        this.bank = bank;
        this.leaderboard = leaderboard;
        this.timer = timer;
        this.clientId = socket.getRemoteSocketAddress().toString();
    }

    @Override
    public void run() {
        GameServer.log("Cliente conectado: " + clientId);
        try {
            socket.setSoTimeout(IDLE_TIMEOUT_MS);
            in = socket.getInputStream();
            out = socket.getOutputStream();

            // ---- Conexion inicial: el servidor saluda y pide el nombre ----
            send(Protocol.message(Protocol.WELCOME, new JSONObject()
                    .put("message", "¡Bienvenido a '¿Quién lo dijo?'! Adivina qué personaje de película dijo cada frase. "
                            + "Para empezar, escribe tu nombre.")
                    .put("protocolVersion", Protocol.VERSION)
                    .put("expected", new JSONArray(List.of(Protocol.HELLO)))));

            while (!isClosed()) {
                byte[] data;
                try {
                    data = NetworkUtils.receive(in);
                } catch (SocketTimeoutException e) {
                    sendAndClose(Protocol.error(Protocol.E_IDLE_TIMEOUT,
                            "Estuviste inactivo más de " + IDLE_TIMEOUT_MS / 60000 + " minutos. Se cierra la conexión."));
                    break;
                } catch (NetworkUtils.MessageTooLargeException e) {
                    // el flujo quedo desincronizado: no se puede seguir leyendo de forma segura
                    sendAndClose(Protocol.error(Protocol.E_TOO_LARGE, e.getMessage()));
                    break;
                }
                if (data == null) {
                    GameServer.log("El cliente " + who() + " cerró la conexión sin despedirse.");
                    break;
                }
                handleRaw(data);
            }
        } catch (IOException e) {
            if (!isClosed()) {
                GameServer.log("Conexión perdida con " + who() + ": " + e.getMessage());
            }
        } catch (RuntimeException e) {
            GameServer.log("ERROR inesperado con " + who() + ": " + e);
            try {
                sendAndClose(Protocol.error(Protocol.E_SERVER_ERROR, "Error interno del servidor. Se cierra la conexión."));
            } catch (IOException ignored) {
                // ya no se puede avisar al cliente
            }
        } finally {
            close();
            GameServer.log("Conexión cerrada con " + who() + ". El servidor sigue aceptando clientes.");
        }
    }

    // ------------------------------------------------------------------
    // Recepcion y validacion del mensaje
    // ------------------------------------------------------------------

    private void handleRaw(byte[] data) throws IOException {
        JSONObject msg;
        try {
            msg = JsonUtils.fromByteArray(data);
        } catch (JSONException e) {
            GameServer.log("<- " + who() + " JSON inválido");
            send(Protocol.error(Protocol.E_INVALID_JSON,
                    "El mensaje no es un objeto JSON válido. Formato esperado: {\"type\": \"...\", \"payload\": {...}}"));
            return;
        }
        GameServer.log("<- " + who() + " " + JsonUtils.preview(msg));

        if (!msg.has("type") || !(msg.get("type") instanceof String)) {
            send(Protocol.error(Protocol.E_MISSING_FIELD, "Falta el campo \"type\" (texto) en el mensaje."));
            return;
        }
        Object rawPayload = msg.opt("payload");
        if (rawPayload != null && !(rawPayload instanceof JSONObject)) {
            send(Protocol.error(Protocol.E_INVALID_VALUE, "El campo \"payload\" debe ser un objeto JSON."));
            return;
        }
        String type = msg.getString("type").trim().toLowerCase();
        JSONObject payload = rawPayload == null ? new JSONObject() : (JSONObject) rawPayload;

        synchronized (this) {
            dispatch(type, payload);
        }
    }

    private void dispatch(String type, JSONObject payload) throws IOException {
        // Si el tiempo ya se acabo pero el temporizador aun no lo proceso, se termina aqui.
        if (state == State.PLAYING && session.isTimeUp()) {
            endGame(false);
            if (!Protocol.QUIT.equals(type) && !Protocol.LEADERBOARD.equals(type)) {
                return;
            }
        }
        switch (type) {
            case Protocol.HELLO:
                onHello(payload);
                break;
            case Protocol.START:
                onStart();
                break;
            case Protocol.GUESS:
                onGuess(payload);
                break;
            case Protocol.MORE:
                onMore();
                break;
            case Protocol.NEXT:
                onNext();
                break;
            case Protocol.LEADERBOARD:
                send(Protocol.message(Protocol.LEADERBOARD, new JSONObject().put("entries", leaderboard.topAsJson())));
                break;
            case Protocol.CONTINUE:
                onContinue(payload);
                break;
            case Protocol.QUIT:
                onQuit();
                break;
            default:
                send(withExpected(Protocol.error(Protocol.E_UNKNOWN_TYPE,
                        "Tipo de mensaje desconocido: \"" + type + "\".")));
        }
    }

    // ------------------------------------------------------------------
    // Comandos
    // ------------------------------------------------------------------

    private void onHello(JSONObject payload) throws IOException {
        if (state != State.AWAITING_NAME) {
            invalidState("Ya te presentaste como " + playerName + ".");
            return;
        }
        if (!payload.has("name")) {
            send(Protocol.error(Protocol.E_MISSING_FIELD, "El mensaje hello necesita el campo \"name\"."));
            return;
        }
        String name = String.valueOf(payload.get("name")).trim();
        if (!name.matches(NAME_PATTERN)) {
            send(Protocol.error(Protocol.E_INVALID_VALUE,
                    "Nombre inválido. Usa de 1 a 20 caracteres (letras, números, espacio, punto, guion)."));
            return;
        }
        playerName = name;
        GameServer.log(clientId + " se identificó como '" + playerName + "'");
        send(Protocol.message(Protocol.GREETING, new JSONObject()
                .put("message", "¡Hola, " + playerName + "! Este es el marcador actual:")
                .put("leaderboard", leaderboard.topAsJson())));
        goToMenu();
    }

    private void goToMenu() throws IOException {
        state = State.MENU;
        send(Protocol.message(Protocol.MENU, new JSONObject()
                .put("message", "¿Qué quieres hacer? start = jugar, leaderboard = ver marcador, quit = salir")
                .put("options", new JSONArray(List.of(Protocol.START, Protocol.LEADERBOARD, Protocol.QUIT)))));
    }

    private void onStart() throws IOException {
        if (state != State.MENU) {
            invalidState("Solo puedes iniciar una partida desde el menú.");
            return;
        }
        startGame();
    }

    private void startGame() throws IOException {
        session = new GameSession(playerName, bank.all());
        state = State.PLAYING;
        GameServer.log("Partida iniciada por '" + playerName + "'");
        send(Protocol.message(Protocol.GAME_START, new JSONObject()
                .put("durationSeconds", GameSession.DURATION_SECONDS)
                .put("goal", GameSession.GOAL)
                .put("hintsPerCharacter", MovieCharacter.QUOTES_PER_CHARACTER)
                .put("message", "Tienes " + GameSession.DURATION_SECONDS + " segundos para adivinar "
                        + GameSession.GOAL + " frases. Comandos: guess <nombre>, more (otra pista), next (otro personaje).")
                .put("scoring", "Acierto = 100 pts - 20 por intento fallido - 15 por pista extra (mínimo 10). "
                        + "Si ganas: +2 pts por cada segundo sobrante.")));
        sendQuestion();
        // Temporizador del lado del servidor (no se puede hacer trampa desde el cliente)
        final GameSession thisGame = session;
        timeoutTask = timer.schedule(() -> onTimeUp(thisGame),
                thisGame.getDeadlineMillis() - System.currentTimeMillis(), TimeUnit.MILLISECONDS);
    }

    private void sendQuestion() throws IOException {
        MovieCharacter c = session.getCurrent();
        JSONObject payload = new JSONObject()
                .put("round", session.getRound())
                .put("quote", session.currentQuote())
                .put("hintNumber", session.getHintNumber())
                .put("totalHints", MovieCharacter.QUOTES_PER_CHARACTER)
                .put("pointsAvailable", session.pointsForCurrent())
                .put("score", session.getScore())
                .put("correctCount", session.getCorrectCount())
                .put("goal", GameSession.GOAL)
                .put("remainingSeconds", session.remainingSeconds());
        putImage(payload, c.getImagePath());
        send(Protocol.message(Protocol.QUESTION, payload));
    }

    private void onGuess(JSONObject payload) throws IOException {
        if (state != State.PLAYING) {
            invalidState("No hay una partida en curso.");
            return;
        }
        String answer = payload.optString("answer", "").trim();
        if (!payload.has("answer")) {
            send(Protocol.error(Protocol.E_MISSING_FIELD, "El mensaje guess necesita el campo \"answer\"."));
            return;
        }
        if (answer.isEmpty() || answer.length() > 60) {
            send(Protocol.error(Protocol.E_INVALID_VALUE, "La respuesta no puede estar vacía ni superar 60 caracteres."));
            return;
        }
        GameSession.GuessOutcome outcome = session.guess(answer);
        if (outcome.correct) {
            GameServer.log("'" + playerName + "' acertó: " + outcome.characterName + " (+" + outcome.points + ")");
            send(Protocol.message(Protocol.RESULT, new JSONObject()
                    .put("correct", true)
                    .put("message", "¡Correcto! Era " + outcome.characterName + ". +" + outcome.points + " puntos.")
                    .put("answer", outcome.characterName)
                    .put("pointsEarned", outcome.points)
                    .put("score", session.getScore())
                    .put("correctCount", session.getCorrectCount())
                    .put("goal", GameSession.GOAL)
                    .put("remainingSeconds", session.remainingSeconds())));
            if (session.isFinished()) {
                endGame(true);
            } else {
                sendQuestion();
            }
        } else {
            send(Protocol.message(Protocol.RESULT, new JSONObject()
                    .put("correct", false)
                    .put("message", "Incorrecto. Intenta otra vez, pide otra pista (more) o pasa al siguiente (next).")
                    .put("pointsEarned", 0)
                    .put("wrongAttempts", session.getWrongAttempts())
                    .put("pointsAvailable", session.pointsForCurrent())
                    .put("score", session.getScore())
                    .put("correctCount", session.getCorrectCount())
                    .put("goal", GameSession.GOAL)
                    .put("remainingSeconds", session.remainingSeconds())));
        }
    }

    private void onMore() throws IOException {
        if (state != State.PLAYING) {
            invalidState("No hay una partida en curso.");
            return;
        }
        if (!session.moreHint()) {
            send(Protocol.error(Protocol.E_NO_MORE_HINTS, "Ya viste las " + MovieCharacter.QUOTES_PER_CHARACTER
                    + " frases de este personaje. Adivina (guess) o pasa al siguiente (next)."));
            return;
        }
        send(Protocol.message(Protocol.HINT, new JSONObject()
                .put("quote", session.currentQuote())
                .put("hintNumber", session.getHintNumber())
                .put("totalHints", MovieCharacter.QUOTES_PER_CHARACTER)
                .put("pointsAvailable", session.pointsForCurrent())
                .put("remainingSeconds", session.remainingSeconds())));
    }

    private void onNext() throws IOException {
        if (state != State.PLAYING) {
            invalidState("No hay una partida en curso.");
            return;
        }
        String skipped = session.skip();
        send(Protocol.message(Protocol.SKIPPED, new JSONObject()
                .put("message", "Saltaste esa frase. Era " + skipped + ". ¡Va otra!")
                .put("answer", skipped)
                .put("remainingSeconds", session.remainingSeconds())));
        sendQuestion();
    }

    private void onContinue(JSONObject payload) throws IOException {
        if (state != State.AWAITING_CONTINUE) {
            invalidState("Solo se responde 'continue' cuando termina una partida.");
            return;
        }
        if (!payload.has("answer")) {
            send(Protocol.error(Protocol.E_MISSING_FIELD, "El mensaje continue necesita el campo \"answer\" (true/false)."));
            return;
        }
        if (!(payload.get("answer") instanceof Boolean)) {
            send(Protocol.error(Protocol.E_INVALID_VALUE, "El campo \"answer\" debe ser true o false."));
            return;
        }
        if (payload.getBoolean("answer")) {
            startGame();
        } else {
            sendAndClose(Protocol.message(Protocol.BYE, new JSONObject()
                    .put("message", "¡Gracias por jugar, " + playerName + "! Cerrando la conexión.")));
        }
    }

    private void onQuit() throws IOException {
        if (state == State.PLAYING) {
            cancelTimer();
            GameServer.log("'" + playerName + "' abandonó la partida.");
        }
        String name = playerName == null ? "" : ", " + playerName;
        sendAndClose(Protocol.message(Protocol.BYE, new JSONObject()
                .put("message", "¡Hasta luego" + name + "! Cerrando la conexión.")));
    }

    // ------------------------------------------------------------------
    // Fin de partida (por victoria o por tiempo)
    // ------------------------------------------------------------------

    /** Llamado por el hilo del temporizador cuando se cumplen los 60 segundos. */
    private void onTimeUp(GameSession game) {
        synchronized (this) {
            if (state != State.PLAYING || session != game || game.isFinished()) {
                return; // la partida ya termino (gano o abandono)
            }
            try {
                GameServer.log("Se acabó el tiempo para '" + playerName + "'");
                endGame(false);
            } catch (IOException e) {
                GameServer.log("No se pudo avisar fin de tiempo a " + who() + ": " + e.getMessage());
                close();
            }
        }
    }

    private void endGame(boolean won) throws IOException {
        cancelTimer();
        session.finish(won);
        leaderboard.record(playerName, session.getScore(), won, session.getCorrectCount());
        GameServer.log("Partida terminada para '" + playerName + "': " + (won ? "VICTORIA" : "DERROTA")
                + " con " + session.getScore() + " puntos");

        String message = won
                ? "¡FELICITACIONES! Adivinaste " + GameSession.GOAL + " frases en " + session.elapsedSeconds()
                        + " s. Puntaje: " + session.getScore() + " (incluye +" + session.getTimeBonus() + " por tiempo)."
                : "¡Se acabó el tiempo! Adivinaste " + session.getCorrectCount() + " de " + GameSession.GOAL
                        + ". Puntaje: " + session.getScore() + ".";
        JSONObject payload = new JSONObject()
                .put("result", won ? "win" : "lose")
                .put("message", message)
                .put("score", session.getScore())
                .put("timeBonus", session.getTimeBonus())
                .put("correctCount", session.getCorrectCount())
                .put("goal", GameSession.GOAL)
                .put("attempts", session.getTotalAttempts())
                .put("elapsedSeconds", session.elapsedSeconds())
                .put("leaderboard", leaderboard.topAsJson());
        putImage(payload, won ? GameServer.WIN_IMAGE : GameServer.LOSE_IMAGE);
        send(Protocol.message(Protocol.GAME_OVER, payload));

        state = State.AWAITING_CONTINUE;
        send(Protocol.message(Protocol.ASK_CONTINUE, new JSONObject()
                .put("message", "¿Quieres seguir jugando? (si / no)")));
    }

    private void cancelTimer() {
        if (timeoutTask != null) {
            timeoutTask.cancel(false);
            timeoutTask = null;
        }
    }

    // ------------------------------------------------------------------
    // Utilidades
    // ------------------------------------------------------------------

    /** Agrega la imagen en Base64. Si no se puede leer, el juego sigue sin imagen. */
    private void putImage(JSONObject payload, String path) {
        String base64 = GameServer.imageBase64(path);
        payload.put("image", base64 == null ? "" : base64);
        payload.put("imageFormat", path.substring(path.lastIndexOf('.') + 1).toLowerCase());
        if (base64 == null) {
            payload.put("imageError", "No se pudo cargar la imagen en el servidor.");
        }
    }

    private void invalidState(String reason) throws IOException {
        if (state == State.AWAITING_NAME) {
            reason = "Primero preséntate: envía hello con tu nombre.";
        }
        send(withExpected(Protocol.error(Protocol.E_INVALID_STATE, reason)));
    }

    /** Agrega al error la lista de comandos validos en el estado actual (ayuda al cliente). */
    private JSONObject withExpected(JSONObject error) {
        List<String> expected;
        switch (state) {
            case AWAITING_NAME:
                expected = List.of(Protocol.HELLO, Protocol.LEADERBOARD, Protocol.QUIT);
                break;
            case MENU:
                expected = List.of(Protocol.START, Protocol.LEADERBOARD, Protocol.QUIT);
                break;
            case PLAYING:
                expected = List.of(Protocol.GUESS, Protocol.MORE, Protocol.NEXT, Protocol.LEADERBOARD, Protocol.QUIT);
                break;
            case AWAITING_CONTINUE:
                expected = List.of(Protocol.CONTINUE, Protocol.LEADERBOARD, Protocol.QUIT);
                break;
            default:
                expected = List.of();
        }
        error.getJSONObject("payload").put("expected", new JSONArray(expected));
        return error;
    }

    private synchronized void send(JSONObject msg) throws IOException {
        if (isClosed()) {
            return;
        }
        GameServer.log("-> " + who() + " " + JsonUtils.preview(msg));
        NetworkUtils.send(out, JsonUtils.toByteArray(msg));
    }

    private synchronized void sendAndClose(JSONObject msg) throws IOException {
        try {
            send(msg);
        } finally {
            close();
        }
    }

    private synchronized boolean isClosed() {
        return state == State.CLOSED;
    }

    private synchronized void close() {
        if (state == State.CLOSED) {
            return;
        }
        state = State.CLOSED;
        cancelTimer();
        try {
            socket.close();
        } catch (IOException ignored) {
            // ya estaba cerrado
        }
    }

    private String who() {
        return playerName == null ? clientId : "'" + playerName + "' " + clientId;
    }
}
