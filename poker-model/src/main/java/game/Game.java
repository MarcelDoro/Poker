package game;

import cards.Card;
import cards.Deck;
import evaluation.HandValue;
import exceptions.InsufficientChipsException;
import exceptions.InvalidMoveException;
import exceptions.OutOfTurnException;
import exceptions.WrongPhaseException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The poker engine for one hand of five-card draw: the authoritative game.
 *
 * <p><strong>Responsibility:</strong> Runs the phases and decides what is allowed. It does the coordination and
 * leaves the details to small classes: {@link GameState} (data and chips), {@link Dealer} (cards),
 * {@link Round} and {@link TurnOrder} (betting and turns), {@link Settlement} and
 * {@link evaluation.HandEvaluator} (the result). It knows nothing about consoles, sockets or protocol text.</p>
 *
 * <p><strong>Moves are method calls:</strong> {@link #join}, {@link #start}, {@link #check}, {@link #bet},
 * {@link #call}, {@link #raise}, {@link #fold}, {@link #draw}, {@link #leave}. The protocol layer later turns text
 * commands into these calls.</p>
 *
 * <p><strong>Validation:</strong> A move is validated completely before any state changes. A rejected move throws a
 * subclass of {@link InvalidMoveException} and leaves phase, turn, pot, chips and hands as they were.</p>
 *
 * <p><strong>Chips:</strong> After the payout the game checks that the chips of all players add up to the starting
 * total.</p>
 *
 * <p><strong>Disconnects:</strong> {@link #leave} frees the seat in the lobby and counts as a fold during a hand.
 * When one player remains, they win the pot without a showdown.</p>
 *
 * <p><strong>Lifetime:</strong> One instance plays one hand; a new game is a new instance, so no state is left over.
 * Not thread-safe: the caller serializes access to one game.</p>
 */
public final class Game {

    private final GameConfig config;
    private final GameState state = new GameState();
    private final Dealer dealer;
    private Round round;
    private TurnOrder drawTurns;

    /**
     * Creates a game in the lobby.
     *
     * @param config the rules
     * @param deck   the deck to deal from; tests pass a fixed order, the server a securely shuffled deck
     */
    public Game(GameConfig config, Deck deck) {
        this.config = Objects.requireNonNull(config);
        this.dealer = new Dealer(deck);
    }

    // ----------------------------------------------------------------- Lobby

    /**
     * Adds a player to the lobby.
     *
     * @param name display name, not blank
     * @return the new player's id
     * @throws WrongPhaseException  if the game has already started
     * @throws InvalidMoveException if the game is full or the name is blank
     */
    public int join(String name) {
        if (state.phase() != Phase.LOBBY) {
            throw new WrongPhaseException("Players can only join in the lobby");
        }
        if (name == null || name.isBlank()) {
            throw new InvalidMoveException("Player name must not be blank");
        }
        if (state.playerCount() >= config.players()) {
            throw new InvalidMoveException("The game is full");
        }
        return state.addPlayer(name.trim(), config.startingChips()).id();
    }

    /**
     * Starts the hand: collects the ante, deals five cards to each player and opens the first betting round.
     *
     * @throws WrongPhaseException  if the game is not in the lobby
     * @throws InvalidMoveException if not all players have joined
     */
    public void start() {
        if (state.phase() != Phase.LOBBY) {
            throw new WrongPhaseException("The game has already started");
        }
        int missing = config.players() - state.playerCount();
        if (missing > 0) {
            throw new InvalidMoveException("Waiting for " + missing + " more player(s)");
        }
        if (!dealer.canDeal(state.playerCount())) {
            throw new IllegalStateException("The deck is too small to deal");
        }

        state.enter(Phase.ANTE);
        for (Player player : state.players()) {
            state.collect(player, config.ante());
        }

        state.enter(Phase.DEAL);
        List<Hand> hands = dealer.deal(state.playerCount());
        for (int seat = 0; seat < hands.size(); seat++) {
            state.player(seat).setHand(hands.get(seat));
        }

        startBetting(Phase.BET1);
    }

    /**
     * Handles a player leaving or disconnecting. In the lobby the seat is freed. During a hand the player folds;
     * if one player remains, they win the pot. After the hand it does nothing.
     *
     * @throws InvalidMoveException if the player is unknown
     */
    public void leave(int playerId) {
        int seat = state.seatOf(playerId);
        Player player = state.player(seat);
        switch (state.phase()) {
            case LOBBY -> state.removePlayer(seat);
            case BET1, BET2 -> {
                if (player.folded()) {
                    return;
                }
                round.dropOut(seat);
                player.fold();
                afterBetting();
            }
            case DRAW -> {
                if (player.folded()) {
                    return;
                }
                drawTurns.remove(seat);
                player.fold();
                afterDraw();
            }
            default -> {
            }
        }
    }

    // ----------------------------------------------------------------- Moves
    // Each throws WrongPhaseException (wrong phase), OutOfTurnException (not your turn),
    // InvalidBetException (illegal now) or InsufficientChipsException (cannot pay); the state is unchanged then.

    /** Pass without betting; only legal when no bet is pending. */
    public void check(int playerId) {
        move(playerId, Move.CHECK);
    }

    /** Open the betting with one fixed bet; only legal when no bet is pending. */
    public void bet(int playerId) {
        move(playerId, Move.BET);
    }

    /** Match the pending bet. */
    public void call(int playerId) {
        move(playerId, Move.CALL);
    }

    /** Match the pending bet and add one fixed bet; limited by the raise cap. */
    public void raise(int playerId) {
        move(playerId, Move.RAISE);
    }

    /** Give up the hand. */
    public void fold(int playerId) {
        move(playerId, Move.FOLD);
    }

    /**
     * Exchange cards in the draw phase.
     *
     * @param indices positions (0-4) of the cards to discard; empty means stand pat
     * @throws exceptions.IllegalDrawException if there are too many cards or an index is duplicated or out of range
     */
    public void draw(int playerId, List<Integer> indices) {
        int seat = state.seatOf(playerId);
        if (state.phase() != Phase.DRAW) {
            throw new WrongPhaseException("Drawing is only allowed in the draw phase");
        }
        if (seat != drawTurns.current()) {
            throw new OutOfTurnException("It is not your turn");
        }
        Player player = state.player(seat);
        dealer.exchange(player.hand(), List.copyOf(indices), config.maxDraw());
        player.setCardsDrawn(indices.size());
        drawTurns.finishTurn();
        afterDraw();
    }

    // --------------------------------------------------------------- Queries

    public GameConfig config() {
        return config;
    }

    public Phase phase() {
        return state.phase();
    }

    /** Every phase the game has been in, in order. */
    public List<Phase> phaseHistory() {
        return state.history();
    }

    public int pot() {
        return state.pot();
    }

    /** Chips of all players plus the pot; constant for the whole game once it has started. */
    public int totalChips() {
        return state.totalChips();
    }

    public int playerCount() {
        return state.playerCount();
    }

    /** Chips won per player id after the payout; empty before. */
    public Map<Integer, Integer> payouts() {
        return state.payouts();
    }

    public List<Card> discardPile() {
        return dealer.discardPile();
    }

    /** Id of the player who must act, or -1 if nobody. */
    public int playerToAct() {
        return switch (state.phase()) {
            case BET1, BET2 -> state.player(round.currentSeat()).id();
            case DRAW -> state.player(drawTurns.current()).id();
            default -> -1;
        };
    }

    /**
     * Chips the player must add to stay in the current betting round.
     *
     * @param playerId the player
     * @return the amount a call costs; 0 when nothing is pending or outside a betting phase
     * @throws InvalidMoveException if the player is unknown
     */
    public int toCall(int playerId) {
        int seat = state.seatOf(playerId);
        if (state.phase() != Phase.BET1 && state.phase() != Phase.BET2) {
            return 0;
        }
        return round.owed(seat);
    }

    /**
     * Builds what the given player may see: their own cards, and other players' cards only after a showdown and
     * only if those players did not fold.
     */
    public GameView viewFor(int viewerId) {
        state.seatOf(viewerId);
        List<PlayerView> views = new ArrayList<>();
        for (Player player : state.players()) {
            boolean visible = player.hand() != null
                    && (player.id() == viewerId || (state.showdownReached() && !player.folded()));
            List<Card> cards = visible ? player.hand().cards() : List.of();
            views.add(new PlayerView(player.id(), player.name(), player.chips(), player.folded(),
                    player.cardsDrawn(), cards));
        }
        boolean betting = state.phase() == Phase.BET1 || state.phase() == Phase.BET2;
        int currentBet = betting ? round.currentBet() : 0;
        return new GameView(state.phase(), state.pot(), currentBet, playerToAct(), viewerId, views);
    }

    /** Package-private: tests only. Clients get {@link #viewFor}. */
    Player player(int playerId) {
        return state.player(state.seatOf(playerId));
    }

    // -------------------------------------------------------------- Internals

    private void move(int playerId, Move move) {
        int seat = state.seatOf(playerId);
        if (state.phase() != Phase.BET1 && state.phase() != Phase.BET2) {
            throw new WrongPhaseException("Betting is not allowed in phase " + state.phase());
        }
        Player player = state.player(seat);
        int cost = round.cost(seat, move);
        if (cost > player.chips()) {
            throw new InsufficientChipsException(
                    "You need " + cost + " chips but have " + player.chips() + "; you can only fold");
        }
        round.apply(seat, move);
        state.collect(player, cost);
        if (move == Move.FOLD) {
            player.fold();
        }
        afterBetting();
    }

    private void startBetting(Phase bettingPhase) {
        state.enter(bettingPhase);
        round = new Round(state.seatsIn(), config.betSize(), config.maxRaises());
    }

    private void afterBetting() {
        if (state.activeCount() == 1) {
            finishByFolds();
        } else if (round.isClosed()) {
            if (state.phase() == Phase.BET1) {
                state.enter(Phase.DRAW);
                drawTurns = new TurnOrder(state.seatsIn());
            } else {
                showdown();
            }
        }
    }

    private void afterDraw() {
        if (state.activeCount() == 1) {
            finishByFolds();
        } else if (drawTurns.isFinished()) {
            startBetting(Phase.BET2);
        }
    }

    private void showdown() {
        state.enter(Phase.SHOWDOWN);
        state.markShowdown();
        Map<Integer, HandValue> values = new LinkedHashMap<>();
        for (Player player : state.players()) {
            if (!player.folded()) {
                values.put(player.id(), player.hand().value());
            }
        }
        payout(Settlement.payouts(state.pot(), values));
    }

    private void finishByFolds() {
        payout(Settlement.split(state.pot(), List.of(state.lastActive().id())));
    }

    private void payout(Map<Integer, Integer> winnings) {
        state.enter(Phase.PAYOUT);
        state.payOut(winnings);
        if (state.totalChips() != config.startingChips() * state.playerCount()) {
            throw new IllegalStateException("The chip total changed during the payout");
        }
        state.enter(Phase.END);
        round = null;
        drawTurns = null;
    }
}
