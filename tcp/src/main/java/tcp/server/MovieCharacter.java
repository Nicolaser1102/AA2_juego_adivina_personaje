package tcp.server;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Un personaje de pelicula: nombre, pelicula, imagen asociada y exactamente 4 frases (pistas).
 */
public final class MovieCharacter {

    public static final int QUOTES_PER_CHARACTER = 4;

    private final String id;
    private final String name;
    private final String movie;
    private final String imagePath;
    private final List<String> quotes;
    private final List<String> acceptedAnswers; // nombre + alias, ya normalizados

    public MovieCharacter(String id, String name, String movie, String imagePath,
                          List<String> quotes, List<String> aliases) {
        if (quotes.size() != QUOTES_PER_CHARACTER) {
            throw new IllegalArgumentException("El personaje '" + name + "' tiene " + quotes.size()
                    + " frases; debe tener exactamente " + QUOTES_PER_CHARACTER);
        }
        this.id = id;
        this.name = name;
        this.movie = movie;
        this.imagePath = imagePath;
        this.quotes = Collections.unmodifiableList(new ArrayList<>(quotes));
        List<String> answers = new ArrayList<>();
        answers.add(normalize(name));
        for (String alias : aliases) {
            answers.add(normalize(alias));
        }
        this.acceptedAnswers = Collections.unmodifiableList(answers);
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getMovie() {
        return movie;
    }

    public String getImagePath() {
        return imagePath;
    }

    /** @param index 0..3 */
    public String getQuote(int index) {
        return quotes.get(index);
    }

    /** ¿La respuesta del jugador corresponde a este personaje? (ignora tildes, mayusculas y signos) */
    public boolean matches(String answer) {
        String normalized = normalize(answer);
        return !normalized.isEmpty() && acceptedAnswers.contains(normalized);
    }

    /** "  Dr. Ián  MALCOLM! " -> "dr ian malcolm" */
    public static String normalize(String text) {
        if (text == null) {
            return "";
        }
        String noAccents = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return noAccents.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9 ]", " ")
                .trim()
                .replaceAll("\\s+", " ");
    }
}
