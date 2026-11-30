package game;

import evaluation.HandEvaluator;
import evaluation.HandValue;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SettlementTest {

    private static HandValue value(String text) {
        return HandEvaluator.evaluate(TestCards.cards(text));
    }

    private static int sum(Map<Integer, Integer> payouts) {
        return payouts.values().stream().mapToInt(Integer::intValue).sum();
    }

    @Test
    void singleWinnerGetsTheWholePot() {
        assertEquals(Map.of(2, 17), Settlement.split(17, List.of(2)));
    }

    @Test
    void evenPotIsSplitEqually() {
        assertEquals(Map.of(0, 5, 1, 5), Settlement.split(10, List.of(0, 1)));
    }

    @Test
    void leftoverChipsGoOneEachToTheFirstWinnersInOrder() {
        Map<Integer, Integer> payouts = Settlement.split(7, List.of(3, 5, 8));

        assertEquals(Map.of(3, 3, 5, 2, 8, 2), payouts);
        assertEquals(7, sum(payouts));
    }

    @Test
    void invalidInputIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> Settlement.split(-1, List.of(0)));
        assertThrows(IllegalArgumentException.class, () -> Settlement.split(5, List.of()));
        assertThrows(IllegalArgumentException.class, () -> Settlement.split(5, List.of(1, 1)));
        assertThrows(IllegalArgumentException.class, () -> Settlement.payouts(5, Map.of()));
    }

    @Test
    void bestHandWinsTheWholePot() {
        Map<Integer, HandValue> hands = new LinkedHashMap<>();
        hands.put(0, value("KS KH 3D 4C 6S"));
        hands.put(1, value("QS QH AD JC TS"));

        assertEquals(Map.of(0, 22), Settlement.payouts(22, hands));
    }

    @Test
    void tiedHandsShareThePotWithoutLosingChips() {
        Map<Integer, HandValue> hands = new LinkedHashMap<>();
        hands.put(0, value("KS QD 9C 5H 2C"));
        hands.put(1, value("KH QC 9S 5D 2D"));

        Map<Integer, Integer> payouts = Settlement.payouts(3, hands);

        assertEquals(Map.of(0, 2, 1, 1), payouts);
        assertEquals(3, sum(payouts));
    }

    @Test
    void onlyTheTiedBestHandsShareWhenAWeakerHandIsPresent() {
        Map<Integer, HandValue> hands = new LinkedHashMap<>();
        hands.put(0, value("AS 7D 6C 4H 3D"));
        hands.put(1, value("KH KC 9S 5D 2D"));
        hands.put(2, value("KS KD 9C 5H 2C"));

        assertEquals(Map.of(1, 5, 2, 5), Settlement.payouts(10, hands));
    }
}
