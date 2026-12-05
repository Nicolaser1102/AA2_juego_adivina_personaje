package tcp.server;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Marcador (leaderboard) PERSISTENTE.
 *
 * - Se guarda en un archivo JSON (por defecto data/leaderboard.json) despues de cada partida.
 * - Se escribe primero a un archivo temporal y luego se reemplaza (escritura atomica),
 *   para no corromper el marcador si el servidor se cae a mitad de la escritura.
 * - Es thread-safe (synchronized) porque varios clientes pueden terminar partidas a la vez.
 * - Si el archivo esta corrupto, se respalda como .bak y se empieza con un marcador vacio.
 */
public final class Leaderboard {

    public static final int TOP_SIZE = 10;
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    /** Una fila del marcador. */
    public static final class Entry {
        final String name;
        final int score;
        final boolean won;
        final int correct;
        final String date;

        Entry(String name, int score, boolean won, int correct, String date) {
            this.name = name;
            this.score = score;
            this.won = won;
            this.correct = correct;
            this.date = date;
        }

        JSONObject toJson() {
            return new JSONObject()
                    .put("name", name)
                    .put("score", score)
                    .put("result", won ? "win" : "lose")
                    .put("correct", correct)
                    .put("date", date);
        }
    }

    private final Path file;
    private final List<Entry> entries = new ArrayList<>();

    public Leaderboard(Path file) {
        this.file = file;
        load();
    }

    private synchronized void load() {
        if (!Files.exists(file)) {
            return;
        }
        try {
            JSONArray array = new JSONArray(Files.readString(file, StandardCharsets.UTF_8));
            for (int i = 0; i < array.length(); i++) {
                JSONObject o = array.getJSONObject(i);
                entries.add(new Entry(o.getString("name"), o.getInt("score"),
                        "win".equals(o.optString("result")), o.optInt("correct"), o.optString("date")));
            }
            sort();
            log("Marcador cargado desde " + file + " (" + entries.size() + " registros)");
        } catch (IOException | JSONException e) {
            log("AVISO: marcador ilegible (" + e.getMessage() + "). Se respalda y se empieza vacio.");
            try {
                Files.move(file, file.resolveSibling(file.getFileName() + ".bak"), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) {
                // si no se puede respaldar, se sobrescribira en el proximo guardado
            }
            entries.clear();
        }
    }

    /** Registra una partida terminada y guarda el archivo. */
    public synchronized void record(String name, int score, boolean won, int correct) {
        entries.add(new Entry(name, score, won, correct, LocalDateTime.now().format(FMT)));
        sort();
        save();
    }

    private void sort() {
        entries.sort(Comparator.comparingInt((Entry e) -> e.score).reversed()
                .thenComparing(e -> e.date));
    }

    private void save() {
        try {
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            JSONArray array = new JSONArray();
            for (Entry e : entries) {
                array.put(e.toJson());
            }
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, array.toString(2), StandardCharsets.UTF_8);
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING); // p.ej. algunas carpetas sincronizadas
            }
        } catch (IOException e) {
            log("ERROR guardando el marcador: " + e.getMessage() + " (se mantiene en memoria)");
        }
    }

    /** Top N como arreglo JSON: [{rank, name, score, result, correct, date}, ...] */
    public synchronized JSONArray topAsJson() {
        JSONArray array = new JSONArray();
        for (int i = 0; i < Math.min(TOP_SIZE, entries.size()); i++) {
            array.put(entries.get(i).toJson().put("rank", i + 1));
        }
        return array;
    }

    private static void log(String msg) {
        GameServer.log(msg);
    }
}
