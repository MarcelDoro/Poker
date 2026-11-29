package game;

import cards.Card;
import cards.Deck;
import evaluation.HandValue;
import exceptions.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The poker engine for one hand of five-card draw: the authoritative game state.
 *
 * <p><strong>Responsibility:</strong> Owns all state of one game (phase, pot, players, deck, discard
 * pile, betting round) and changes it only through legal transitions: {@link #join}, {@link #start},
 * {@link #act} and {@link #leave}. It knows nothing about consoles, sockets or protocol text.</p>
 *
 * <p><strong>Validation:</strong> Every move is validated completely before any state changes. A rejected
 * move throws a subclass of {@link InvalidMoveException} and leaves phase, turn, pot, chips and hands as
 * they were.</p>
 *
 * <p><strong>Chips:</strong> Chips move only from a player to the pot (ante, bets) and from the pot to
 * players (payout). After the payout the engine checks that the chips of all players add up to the
 * starting total.</p>
 *
 * <p><strong>Disconnects:</strong> {@link #leave} frees the seat in the lobby, and counts as a fold during a
 * hand. When only one player remains, they win the pot without a showdown.</p>
 *
 * <p><strong>Cards:</strong> The deck is passed in, so tests can give a fixed order and the server a
 * securely shuffled deck. Discarded cards go to a pile and never return to the deck. One instance plays
 * one hand; a new game is a new instance, so no state is left over.</p>
 *
 * <p><strong>Threading:</strong> Not thread-safe; the caller serializes access to one game.</p>
 */
public final class Game {

    private final GameConfig config;
    private final Deck deck;
    private final List<Player> players = new ArrayList<>();
    private final List<Card> discardPile = new ArrayList<>();
    private final List<Phase> history = new ArrayList<>();
    private Phase phase;
    private int pot;
    private int nextId;
    private BettingRound round;
    private int drawSeat = -1;
    private boolean showdownReached;
    private Map<Integer, Integer> payouts = Map.of();

    /**
     * Creates a game in the lobby.
     *
     * @param config the rules
     * @param deck   the deck to deal from; must hold enough cards for the hand
     */
    public Game(GameConfig config, Deck deck) {
        this.config = Objects.requireNonNull(config);
        this.deck = Objects.requireNonNull(deck);
        enter(Phase.LOBBY);
    }

    // ----------------------------------------------------------------- Queries

    public GameConfig config() {
        return config;
    }

    public Phase phase() {
        return phase;
    }

    /** Every phase the game has been in, in order. */
    public List<Phase> phaseHistory() {
        return List.copyOf(history);
    }

    public int pot() {
        return pot;
    }

    /** Chips of all players plus the pot; constant for the whole game once it has started. */
    public int totalChips() {
        int total = pot;
        for (Player player : players) {
            total += player.chips();
        }
        return total;
    }

    /** Id of the player who must act, or -1 if nobody. */
    public int playerToAct() {
        return switch (phase) {
            case BET1, BET2 -> players.get(round.toAct()).id();
            case DRAW -> players.get(drawSeat).id();
            default -> -1;
        };
    }

    /** Chips won per player id after the payout; empty before. */
    public Map<Integer, Integer> payouts() {
        return payouts;
    }

    public List<Card> discardPile() {
        return List.copyOf(discardPile);
    }

    public int playerCount() {
        return players.size();
    }

    /** Package-private: tests and the engine only. Clients get {@link #viewFor}. */
    Player player(int playerId) {
        return players.get(seatOf(playerId));
    }

    /**
     * Builds what the given player may see: their own cards, and other players' cards only after a
     * showdown and only if those players did not fold.
     */
    public GameView viewFor(int viewerId) {
        seatOf(viewerId);
        List<PlayerView> views = new ArrayList<>();
        for (Player player : players) {
            boolean visible = player.hand() != null
                    && (player.id() == viewerId || (showdownReached && !player.folded()));
            List<Card> cards = visible ? player.hand().cards() : List.of();
            views.add(new PlayerView(player.id(), player.name(), player.chips(), player.folded(),
                    player.cardsDrawn(), cards));
        }
        int currentBet = round != null && phase != Phase.END ? round.currentBet() : 0;
        return new GameView(phase, pot, currentBet, playerToAct(), viewerId, views);
    }

    // ------------------------------------------------------------------ Lobby

    /**
     * Adds a player to the lobby.
     *
     * @param name display name, not blank
     * @return the new player's id
     * @throws WrongPhaseException  if the game has already started
     * @throws InvalidMoveException if the game is full or the name is blank
     */
    public int join(String name) {
        if (phase != Phase.LOBBY) {
            throw new WrongPhaseException("Players can only join in the lobby");
        }
        if (name == null || name.isBlank()) {
            throw new InvalidMoveException("game.Player name must not be blank");
        }
        if (players.size() >= config.players()) {
            throw new InvalidMoveException("The game is full");
        }
        Player player = new Player(nextId++, name.trim(), config.startingChips());
        players.add(player);
        return player.id();
    }

    /**
     * Starts the hand: collects the ante, deals five cards to each player and opens the first betting round.
     *
     * @throws WrongPhaseException  if the game is not in the lobby
     * @throws InvalidMoveException if not all players have joined
     */
    public void start() {
        if (phase != Phase.LOBBY) {
            throw new WrongPhaseException("The game has already started");
        }
        if (players.size() != config.players()) {
            throw new InvalidMoveException(
                    "Waiting for " + (config.players() - players.size()) + " more player(s)");
        }
        if (deck.size() < Hand.SIZE * players.size()) {
            throw new IllegalStateException("The deck is too small to deal");
        }

        enter(Phase.ANTE);
        for (Player player : players) {
            player.pay(config.ante());
            pot += config.ante();
        }

        enter(Phase.DEAL);
        List<List<Card>> dealt = new ArrayList<>();
        for (int i = 0; i < players.size(); i++) {
            dealt.add(new ArrayList<>());
        }
        for (int card = 0; card < Hand.SIZE; card++) {
            for (List<Card> cards : dealt) {
                cards.add(deck.draw());
            }
        }
        for (int i = 0; i < players.size(); i++) {
            players.get(i).setHand(new Hand(dealt.get(i)));
        }

        startBetting(Phase.BET1);
    }

    // ------------------------------------------------------------------ Moves

    /**
     * Applies a move of the player whose turn it is.
     *
     * @param playerId who acts
     * @param action   the move
     * @throws InvalidMoveException        if the player is unknown
     * @throws WrongPhaseException         if the action does not belong to the current phase
     * @throws OutOfTurnException          if it is not the player's turn
     * @throws InvalidBetException         if the betting action is not legal now
     * @throws IllegalDrawException        if the exchange is illegal
     * @throws InsufficientChipsException  if the player cannot pay for the action
     */
    public void act(int playerId, Action action) {
        Objects.requireNonNull(action);
        int seat = seatOf(playerId);
        switch (phase) {
            case BET1, BET2 -> bet(seat, action);
            case DRAW -> draw(seat, action);
            default -> throw new WrongPhaseException("No moves are accepted in phase " + phase);
        }
    }

    /**
     * Handles a player leaving or disconnecting. In the lobby the seat is freed. During a hand the
     * player folds; if one player remains, they win the pot. After the hand it does nothing.
     *
     * @throws InvalidMoveException if the player is unknown
     */
    public void leave(int playerId) {
        int seat = seatOf(playerId);
        switch (phase) {
            case LOBBY -> players.remove(seat);
            case BET1, BET2 -> {
                if (players.get(seat).folded()) {
                    return;
                }
                round.dropOut(seat);
                players.get(seat).fold();
                afterBetting();
            }
            case DRAW -> {
                if (players.get(seat).folded()) {
                    return;
                }
                players.get(seat).fold();
                if (activePlayers() == 1) {
                    finishByFolds();
                } else if (drawSeat == seat) {
                    advanceDraw(seat);
                }
            }
            default -> {
            }
        }
    }

    // --------------------------------------------------------------- Internals

    private void bet(int seat, Action action) {
        if (action instanceof Action.Draw) {
            throw new WrongPhaseException("Drawing is not allowed during betting");
        }
        Player player = players.get(seat);
        int cost = round.cost(seat, action);
        if (cost > player.chips()) {
            throw new InsufficientChipsException(
                    "You need " + cost + " chips but have " + player.chips() + "; you can only fold");
        }
        round.apply(seat, action);
        player.pay(cost);
        pot += cost;
        if (action instanceof Action.Fold) {
            player.fold();
        }
        afterBetting();
    }

    private void draw(int seat, Action action) {
        if (!(action instanceof Action.Draw draw)) {
            throw new WrongPhaseException("Only DRAW is allowed in the draw phase");
        }
        if (seat != drawSeat) {
            throw new OutOfTurnException("It is not your turn");
        }
        Player player = players.get(seat);
        List<Card> discarded = player.hand().exchange(draw.indices(), config.maxDraw(), deck);
        discardPile.addAll(discarded);
        player.setCardsDrawn(draw.indices().size());
        advanceDraw(seat);
    }

    private void afterBetting() {
        if (activePlayers() == 1) {
            finishByFolds();
        } else if (round.isClosed()) {
            if (phase == Phase.BET1) {
                enter(Phase.DRAW);
                drawSeat = nextActiveSeat(-1);
            } else {
                showdown();
            }
        }
    }

    private void advanceDraw(int from) {
        drawSeat = nextActiveSeat(from);
        if (drawSeat == -1) {
            startBetting(Phase.BET2);
        }
    }

    private void startBetting(Phase bettingPhase) {
        enter(bettingPhase);
        boolean[] active = new boolean[players.size()];
        for (int i = 0; i < active.length; i++) {
            active[i] = !players.get(i).folded();
        }
        round = new BettingRound(active, config.betSize(), config.maxRaises());
        drawSeat = -1;
    }

    private void showdown() {
        enter(Phase.SHOWDOWN);
        showdownReached = true;
        Map<Integer, HandValue> values = new LinkedHashMap<>();
        for (Player player : players) {
            if (!player.folded()) {
                values.put(player.id(), player.hand().value());
            }
        }
        payout(Settlement.payouts(pot, values));
    }

    private void finishByFolds() {
        Player winner = null;
        for (Player player : players) {
            if (!player.folded()) {
                winner = player;
            }
        }
        payout(Settlement.split(pot, List.of(winner.id())));
    }

    private void payout(Map<Integer, Integer> result) {
        enter(Phase.PAYOUT);
        for (Map.Entry<Integer, Integer> entry : result.entrySet()) {
            player(entry.getKey()).receive(entry.getValue());
        }
        pot = 0;
        payouts = Collections.unmodifiableMap(new LinkedHashMap<>(result));
        if (totalChips() != config.startingChips() * players.size()) {
            throw new IllegalStateException("The chip total changed during the payout");
        }
        enter(Phase.END);
        round = null;
        drawSeat = -1;
    }

    private int activePlayers() {
        int count = 0;
        for (Player player : players) {
            if (!player.folded()) {
                count++;
            }
        }
        return count;
    }

    private int nextActiveSeat(int from) {
        for (int seat = from + 1; seat < players.size(); seat++) {
            if (!players.get(seat).folded()) {
                return seat;
            }
        }
        return -1;
    }

    private int seatOf(int playerId) {
        for (int seat = 0; seat < players.size(); seat++) {
            if (players.get(seat).id() == playerId) {
                return seat;
            }
        }
        throw new InvalidMoveException("Unknown player " + playerId);
    }

    private void enter(Phase next) {
        phase = next;
        history.add(next);
    }
}
