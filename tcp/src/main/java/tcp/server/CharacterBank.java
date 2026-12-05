package tcp.server;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Conjunto de personajes que mantiene el servidor. Se carga desde data/characters.json
 * y se valida al arrancar (4 frases por personaje, imagen existente, etc.).
 */
public final class CharacterBank {

    private final List<MovieCharacter> characters;

    private CharacterBank(List<MovieCharacter> characters) {
        this.characters = Collections.unmodifiableList(characters);
    }

    public static CharacterBank load(Path file) throws IOException {
        if (!Files.exists(file)) {
            throw new IOException("No se encontro el archivo de personajes: " + file.toAbsolutePath());
        }
        String text = Files.readString(file, StandardCharsets.UTF_8);
        List<MovieCharacter> list = new ArrayList<>();
        try {
            JSONArray array = new JSONObject(text).getJSONArray("characters");
            for (int i = 0; i < array.length(); i++) {
                JSONObject c = array.getJSONObject(i);
                List<String> quotes = toList(c.getJSONArray("quotes"));
                List<String> aliases = c.has("aliases") ? toList(c.getJSONArray("aliases")) : List.of();
                String image = c.getString("image");
                if (!Files.exists(Path.of(image))) {
                    throw new IOException("No existe la imagen del personaje '" + c.getString("name") + "': " + image);
                }
                list.add(new MovieCharacter(c.getString("id"), c.getString("name"), c.optString("movie", ""),
                        image, quotes, aliases));
            }
        } catch (JSONException | IllegalArgumentException e) {
            throw new IOException("Formato invalido en " + file + ": " + e.getMessage(), e);
        }
        if (list.size() < GameSession.GOAL) {
            throw new IOException("Se necesitan al menos " + GameSession.GOAL + " personajes; hay " + list.size());
        }
        return new CharacterBank(list);
    }

    private static List<String> toList(JSONArray array) {
        List<String> list = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            list.add(array.getString(i));
        }
        return list;
    }

    public List<MovieCharacter> all() {
        return characters;
    }

    public int size() {
        return characters.size();
    }
}
