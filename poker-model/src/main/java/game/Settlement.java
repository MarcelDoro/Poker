package game;

import evaluation.HandValue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Splits the pot between the winners.
 *
 * <p><strong>Responsibility:</strong> Pure functions with no game state. The total paid out always
 * equals the pot, so settling never creates or loses a chip.</p>
 *
 * <p><strong>Remainder rule:</strong> If the pot does not divide evenly, the leftover chips go one
 * each to the first winners in the given order (seat order).</p>
 */
public final class Settlement {

    private Settlement() {
    }

    /**
     * Splits the pot equally between the winners.
     *
     * @param pot     chips to distribute, not negative
     * @param winners distinct winner ids in seat order, not empty
     * @return chips per winner, in the same order
     */
    public static Map<Integer, Integer> split(int pot, List<Integer> winners) {
        if (pot < 0) {
            throw new IllegalArgumentException("Pot must not be negative");
        }
        if (winners.isEmpty()) {
            throw new IllegalArgumentException("There must be at least one winner");
        }
        if (new HashSet<>(winners).size() != winners.size()) {
            throw new IllegalArgumentException("Winners must be distinct");
        }
        int share = pot / winners.size();
        int remainder = pot % winners.size();
        Map<Integer, Integer> result = new LinkedHashMap<>();
        for (int i = 0; i < winners.size(); i++) {
            result.put(winners.get(i), share + (i < remainder ? 1 : 0));
        }
        return result;
    }

    /**
     * Finds the best hand(s) at a showdown and splits the pot between their owners.
     *
     * @param pot   chips to distribute
     * @param hands hand value per player id, iterated in seat order
     * @return chips per winner; a tie gives several winners
     */
    public static Map<Integer, Integer> payouts(int pot, Map<Integer, HandValue> hands) {
        if (hands.isEmpty()) {
            throw new IllegalArgumentException("There must be at least one hand");
        }
        HandValue best = null;
        for (HandValue value : hands.values()) {
            if (best == null || value.compareTo(best) > 0) {
                best = value;
            }
        }
        List<Integer> winners = new ArrayList<>();
        for (Map.Entry<Integer, HandValue> entry : hands.entrySet()) {
            if (entry.getValue().compareTo(best) == 0) {
                winners.add(entry.getKey());
            }
        }
        return split(pot, winners);
    }
}
