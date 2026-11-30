package game;

import exceptions.InvalidMoveException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Everything that changes while a game is played: the phase, the players, the pot and the result.
 *
 * <p><strong>Responsibility:</strong> Holds the data and moves chips. Chips only travel between a player and
 * the pot, through {@link #collect} and {@link #payOut}, so the total never changes. The rules (who may do what,
 * when) are not here; they are in {@link Game}, {@link Round} and {@link TurnOrder}.</p>
 *
 * <p><strong>Seats and ids:</strong> A player's seat is the position in the player list; the id is a number that
 * stays the same for the whole game, even if someone leaves the lobby.</p>
 */
final class GameState {

    private final List<Player> players = new ArrayList<>();
    private final List<Phase> history = new ArrayList<>();
    private Phase phase;
    private int pot;
    private int nextId;
    private boolean showdownReached;
    private Map<Integer, Integer> payouts = Map.of();

    GameState() {
        enter(Phase.LOBBY);
    }

    // -------------------------------------------------------------- Phase

    Phase phase() {
        return phase;
    }

    /** Every phase the game has been in, in order. */
    List<Phase> history() {
        return List.copyOf(history);
    }

    void enter(Phase next) {
        phase = next;
        history.add(next);
    }

    boolean showdownReached() {
        return showdownReached;
    }

    void markShowdown() {
        showdownReached = true;
    }

    // ------------------------------------------------------------ Players

    Player addPlayer(String name, int chips) {
        Player player = new Player(nextId++, name, chips);
        players.add(player);
        return player;
    }

    void removePlayer(int seat) {
        players.remove(seat);
    }

    int playerCount() {
        return players.size();
    }

    Player player(int seat) {
        return players.get(seat);
    }

    List<Player> players() {
        return Collections.unmodifiableList(players);
    }

    /**
     * @throws InvalidMoveException if no player has this id
     */
    int seatOf(int playerId) {
        for (int seat = 0; seat < players.size(); seat++) {
            if (players.get(seat).id() == playerId) {
                return seat;
            }
        }
        throw new InvalidMoveException("Unknown player " + playerId);
    }

    /** Players who have not folded. */
    int activeCount() {
        int count = 0;
        for (Player player : players) {
            if (!player.folded()) {
                count++;
            }
        }
        return count;
    }

    /** For each seat, whether the player is still in the hand. */
    boolean[] seatsIn() {
        boolean[] in = new boolean[players.size()];
        for (int seat = 0; seat < in.length; seat++) {
            in[seat] = !players.get(seat).folded();
        }
        return in;
    }

    /** The player who has not folded; only meaningful when exactly one is left. */
    Player lastActive() {
        Player last = null;
        for (Player player : players) {
            if (!player.folded()) {
                last = player;
            }
        }
        return last;
    }

    // -------------------------------------------------------------- Chips

    int pot() {
        return pot;
    }

    /** Chips of all players plus the pot. */
    int totalChips() {
        int total = pot;
        for (Player player : players) {
            total += player.chips();
        }
        return total;
    }

    /** Moves chips from a player into the pot. */
    void collect(Player player, int amount) {
        player.pay(amount);
        pot += amount;
    }

    /**
     * Pays the pot out and empties it.
     *
     * @param winnings chips per player id; must add up to exactly the pot
     * @throws IllegalStateException if the amounts do not add up to the pot; nothing is paid then
     */
    void payOut(Map<Integer, Integer> winnings) {
        int sum = 0;
        for (int amount : winnings.values()) {
            sum += amount;
        }
        if (sum != pot) {
            throw new IllegalStateException("Payouts (" + sum + ") do not match the pot (" + pot + ")");
        }
        for (Map.Entry<Integer, Integer> entry : winnings.entrySet()) {
            players.get(seatOf(entry.getKey())).receive(entry.getValue());
        }
        pot = 0;
        payouts = Collections.unmodifiableMap(new LinkedHashMap<>(winnings));
    }

    /** Chips won per player id after the payout; empty before. */
    Map<Integer, Integer> payouts() {
        return payouts;
    }
}
