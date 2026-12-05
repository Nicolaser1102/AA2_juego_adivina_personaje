package common.net;

import java.nio.charset.StandardCharsets;
import java.util.Iterator;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Conversion JSON <-> bytes (basado en JsonUtils del codigo base, activity1).
 * Siempre usa UTF-8 para que tildes y la letra n con tilde lleguen bien entre Windows y Linux.
 */
public final class JsonUtils {

    private JsonUtils() {
    }

    /** Convierte bytes UTF-8 a JSONObject. Lanza JSONException si no es un objeto JSON valido. */
    public static JSONObject fromByteArray(byte[] bytes) throws JSONException {
        return new JSONObject(new String(bytes, StandardCharsets.UTF_8));
    }

    public static byte[] toByteArray(JSONObject object) {
        return object.toString().getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Version "legible" de un mensaje para los logs: recorta los campos con
     * Base64 (imagenes) para no llenar la consola.
     */
    public static String preview(JSONObject msg) {
        try {
            JSONObject copy = new JSONObject(msg.toString());
            shorten(copy);
            return copy.toString();
        } catch (JSONException e) {
            return String.valueOf(msg);
        }
    }

    private static void shorten(JSONObject obj) {
        Iterator<String> keys = obj.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            Object value = obj.get(key);
            if (value instanceof String && ((String) value).length() > 120) {
                obj.put(key, "<" + ((String) value).length() + " caracteres Base64>");
            } else if (value instanceof JSONObject) {
                shorten((JSONObject) value);
            } else if (value instanceof JSONArray) {
                JSONArray arr = (JSONArray) value;
                for (int i = 0; i < arr.length(); i++) {
                    if (arr.get(i) instanceof JSONObject) {
                        shorten(arr.getJSONObject(i));
                    }
                }
            }
        }
    }
}
