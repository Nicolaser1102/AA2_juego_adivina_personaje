package common.net;

import org.json.JSONObject;

/**
 * Definicion del protocolo JSON (compartida por cliente y servidor, TCP y UDP).
 *
 * Todo mensaje tiene SIEMPRE la misma forma (sobre / "envelope"):
 * <pre>
 *   { "type": "&lt;tipo de mensaje&gt;", "payload": { ...campos... } }
 * </pre>
 * La documentacion completa (campos y ejemplos) esta en README.md.
 */
public final class Protocol {

    public static final String VERSION = "1.0";

    private Protocol() {
    }

    // ---------------- Cliente -> Servidor (TCP) ----------------
    public static final String HELLO = "hello";             // {name}
    public static final String START = "start";             // {}
    public static final String GUESS = "guess";             // {answer}
    public static final String MORE = "more";               // {}
    public static final String NEXT = "next";               // {}
    public static final String LEADERBOARD = "leaderboard"; // {}  (tambien Servidor -> Cliente: {entries})
    public static final String CONTINUE = "continue";       // {answer: true/false}
    public static final String QUIT = "quit";               // {}

    // ---------------- Servidor -> Cliente (TCP) ----------------
    public static final String WELCOME = "welcome";           // {message, protocolVersion}
    public static final String GREETING = "greeting";         // {message, leaderboard}
    public static final String MENU = "menu";                 // {message, options}
    public static final String GAME_START = "game_start";     // {durationSeconds, goal, hintsPerCharacter, message}
    public static final String QUESTION = "question";         // {round, quote, hintNumber, totalHints, image, ...}
    public static final String HINT = "hint";                 // {quote, hintNumber, totalHints, remainingSeconds}
    public static final String RESULT = "result";             // {correct, message, pointsEarned, score, ...}
    public static final String SKIPPED = "skipped";           // {message, answer, remainingSeconds}
    public static final String GAME_OVER = "game_over";       // {result, message, image, score, ...}
    public static final String ASK_CONTINUE = "ask_continue"; // {message}
    public static final String BYE = "bye";                   // {message}
    public static final String ERROR = "error";               // {code, message, expected?}

    // ---------------- UDP ----------------
    public static final String IMAGE_CHUNK = "image_chunk";   // {requestId, seq, total, message, imageName, data}

    // ---------------- Codigos de error ----------------
    public static final String E_INVALID_JSON = "INVALID_JSON";     // el mensaje no es JSON valido
    public static final String E_MISSING_FIELD = "MISSING_FIELD";   // falta "type", "payload" o un campo obligatorio
    public static final String E_UNKNOWN_TYPE = "UNKNOWN_TYPE";     // tipo de mensaje no existe
    public static final String E_INVALID_STATE = "INVALID_STATE";   // comando valido pero no en este momento
    public static final String E_INVALID_VALUE = "INVALID_VALUE";   // valor de un campo no valido
    public static final String E_NO_MORE_HINTS = "NO_MORE_HINTS";   // ya se usaron las 4 frases
    public static final String E_TOO_LARGE = "MESSAGE_TOO_LARGE";   // mensaje demasiado grande
    public static final String E_IDLE_TIMEOUT = "IDLE_TIMEOUT";     // cliente inactivo demasiado tiempo
    public static final String E_SERVER_ERROR = "SERVER_ERROR";     // error interno inesperado

    /** Crea un mensaje con el sobre estandar. */
    public static JSONObject message(String type, JSONObject payload) {
        JSONObject msg = new JSONObject();
        msg.put("type", type);
        msg.put("payload", payload == null ? new JSONObject() : payload);
        return msg;
    }

    public static JSONObject message(String type) {
        return message(type, new JSONObject());
    }

    /** Crea un mensaje de error estandar. */
    public static JSONObject error(String code, String text) {
        return message(ERROR, new JSONObject().put("code", code).put("message", text));
    }
}
