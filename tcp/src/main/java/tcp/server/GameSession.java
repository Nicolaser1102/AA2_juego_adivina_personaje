package tcp.server;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Logica de UNA partida (sin nada de red, para que sea facil de entender y probar).
 *
 * Reglas:
 *  - El jugador tiene DURATION_SECONDS (60 s) para acertar GOAL (3) frases distintas.
 *  - Cada personaje tiene 4 frases. La primera se muestra al empezar la ronda;
 *    "more" revela la siguiente (maximo 4).
 *  - "next" salta el personaje actual (no da puntos) y pasa a otro.
 *  - Puntos por acierto: max(MIN_POINTS, 100 - 20 x intentos fallidos - 15 x pistas extra).
 *    => mas intentos (o mas pistas) = menos puntos.
 *  - Si gana, bonificacion de 2 puntos por cada segundo que le sobro.
 */
public final class GameSession {

    public static final int DURATION_SECONDS = 60;
    public static final int GOAL = 3;
    public static final int BASE_POINTS = 100;
    public static final int PENALTY_PER_WRONG_GUESS = 20;
    public static final int PENALTY_PER_EXTRA_HINT = 15;
    public static final int MIN_POINTS = 10;
    public static final int BONUS_PER_SECOND_LEFT = 2;

    /** Resultado de un intento de adivinar. */
    public static final class GuessOutcome {
        public final boolean correct;
        public final int points;
        public final String characterName;

        GuessOutcome(boolean correct, int points, String characterName) {
            this.correct = correct;
            this.points = points;
            this.characterName = characterName;
        }
    }

    private final String playerName;
    private final List<MovieCharacter> allCharacters;
    private final Deque<MovieCharacter> queue = new ArrayDeque<>();
    private final Set<String> guessed = new HashSet<>();
    private final long startMillis;
    private final long deadlineMillis;

    private MovieCharacter current;
    private int round = 0;          // numero de personaje mostrado (1, 2, 3...)
    private int hintIndex = 0;      // 0..3 = frase actual del personaje
    private int wrongAttempts = 0;  // intentos fallidos con el personaje actual
    private int totalAttempts = 0;
    private int correctCount = 0;
    private int score = 0;
    private int timeBonus = 0;
    private boolean finished = false;
    private boolean won = false;

    public GameSession(String playerName, List<MovieCharacter> characters) {
        this.playerName = playerName;
        this.allCharacters = new ArrayList<>(characters);
        this.startMillis = System.currentTimeMillis();
        this.deadlineMillis = startMillis + DURATION_SECONDS * 1000L;
        nextCharacter();
    }

    /** Pasa a un personaje nuevo (no adivinado aun y distinto del actual si es posible). */
    private void nextCharacter() {
        if (queue.isEmpty()) {
            List<MovieCharacter> pool = new ArrayList<>();
            for (MovieCharacter c : allCharacters) {
                if (!guessed.contains(c.getId()) && c != current) {
                    pool.add(c);
                }
            }
            if (pool.isEmpty()) { // caso extremo: solo queda el actual
                pool.add(current);
            }
            Collections.shuffle(pool);
            queue.addAll(pool);
        }
        current = queue.poll();
        round++;
        hintIndex = 0;
        wrongAttempts = 0;
    }

    public synchronized GuessOutcome guess(String answer) {
        totalAttempts++;
        MovieCharacter answered = current;
        if (current.matches(answer)) {
            int points = pointsForCurrent();
            score += points;
            correctCount++;
            guessed.add(current.getId());
            if (correctCount >= GOAL) {
                finish(true);
            } else {
                nextCharacter();
            }
            return new GuessOutcome(true, points, answered.getName());
        }
        wrongAttempts++;
        return new GuessOutcome(false, 0, null);
    }

    /** @return false si ya no quedan frases para este personaje. */
    public synchronized boolean moreHint() {
        if (hintIndex >= MovieCharacter.QUOTES_PER_CHARACTER - 1) {
            return false;
        }
        hintIndex++;
        return true;
    }

    /** Salta el personaje actual. @return el nombre del personaje saltado (para revelarlo). */
    public synchronized String skip() {
        String skipped = current.getName();
        nextCharacter();
        return skipped;
    }

    /** Puntos que se ganarian si se acierta ahora mismo. */
    public synchronized int pointsForCurrent() {
        int points = BASE_POINTS - PENALTY_PER_WRONG_GUESS * wrongAttempts - PENALTY_PER_EXTRA_HINT * hintIndex;
        return Math.max(MIN_POINTS, points);
    }

    public synchronized void finish(boolean victory) {
        if (finished) {
            return;
        }
        finished = true;
        won = victory;
        if (victory) {
            timeBonus = remainingSeconds() * BONUS_PER_SECOND_LEFT;
            score += timeBonus;
        }
    }

    public synchronized boolean isTimeUp() {
        return System.currentTimeMillis() >= deadlineMillis;
    }

    public synchronized int remainingSeconds() {
        long ms = deadlineMillis - System.currentTimeMillis();
        return (int) Math.max(0, (ms + 999) / 1000);
    }

    public synchronized int elapsedSeconds() {
        return (int) Math.min(DURATION_SECONDS, (System.currentTimeMillis() - startMillis) / 1000);
    }

    public long getDeadlineMillis() {
        return deadlineMillis;
    }

    public synchronized MovieCharacter getCurrent() {
        return current;
    }

    public synchronized String currentQuote() {
        return current.getQuote(hintIndex);
    }

    public synchronized int getHintNumber() {
        return hintIndex + 1;
    }

    public synchronized int getRound() {
        return round;
    }

    public synchronized int getWrongAttempts() {
        return wrongAttempts;
    }

    public synchronized int getTotalAttempts() {
        return totalAttempts;
    }

    public synchronized int getCorrectCount() {
        return correctCount;
    }

    public synchronized int getScore() {
        return score;
    }

    public synchronized int getTimeBonus() {
        return timeBonus;
    }

    public synchronized boolean isFinished() {
        return finished;
    }

    public synchronized boolean isWon() {
        return won;
    }

    public String getPlayerName() {
        return playerName;
    }
}
