package game;

import cards.Card;
import cards.Deck;
import exceptions.IllegalDrawException;
import exceptions.InvalidBetException;
import exceptions.InvalidMoveException;
import exceptions.OutOfTurnException;
import exceptions.WrongPhaseException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Drives whole hands of the engine with fixed decks, with no sockets or console (P-T3, P-T4).
 * Moves are plain method calls: bet(id), call(id), draw(id, indices), and so on.
 * Default rules: ante 1, bet 5, two raises, 100 chips, draw up to 3.
 */
class GameTest {

    private static List<Integer> draw(Integer... indices) {
        return List.of(indices);
    }

    /** Game with players 0..n-1 joined, still in the lobby. */
    private static Game lobby(int players, Deck deck) {
        Game game = new Game(GameConfig.defaults(players), deck);
        for (int i = 0; i < players; i++) {
            assertEquals(i, game.join("Player" + i));
        }
        return game;
    }

    /** Two players: Alice (0) ends up with trips of aces, Bob (1) with trips of kings after the draw. */
    private static Game twoPlayerShowdownGame() {
        return lobby(2, TestCards.deck("AC QD JC KD 2H", "AS AH 7D 4C 2S", "KS KH 9D 5C 3S"));
    }

    private static String snapshot(Game game, int... viewers) {
        StringBuilder text = new StringBuilder();
        text.append(game.phase()).append('|').append(game.pot()).append('|').append(game.playerToAct())
                .append('|').append(game.totalChips()).append('|').append(game.discardPile());
        for (int viewer : viewers) {
            text.append('|').append(game.viewFor(viewer));
        }
        return text.toString();
    }

    private static void allCheck(Game game, int... ids) {
        for (int id : ids) {
            game.check(id);
        }
    }

    // ------------------------------------------------------------ Full hands

    @Test
    void fullHandFromLobbyToShowdownAndPayout() {
        Game game = twoPlayerShowdownGame();
        assertEquals(Phase.LOBBY, game.phase());
        assertEquals(-1, game.playerToAct());

        game.start();
        assertEquals(Phase.BET1, game.phase());
        assertEquals(0, game.playerToAct());
        assertEquals(2, game.pot());                                   // two antes
        assertEquals(99, game.player(0).chips());
        assertEquals(99, game.player(1).chips());
        assertEquals(TestCards.cards("AS AH 7D 4C 2S"), game.player(0).hand().cards());
        assertEquals(TestCards.cards("KS KH 9D 5C 3S"), game.player(1).hand().cards());
        assertEquals(200, game.totalChips());

        game.bet(0);
        assertEquals(7, game.pot());
        assertEquals(94, game.player(0).chips());
        assertEquals(1, game.playerToAct());
        game.call(1);
        assertEquals(12, game.pot());
        assertEquals(94, game.player(1).chips());

        assertEquals(Phase.DRAW, game.phase());
        assertEquals(0, game.playerToAct());
        game.draw(0, draw(2, 3, 4));
        assertEquals(1, game.playerToAct());
        assertEquals(TestCards.cards("AS AH AC QD JC"), game.player(0).hand().cards());
        game.draw(1, draw(3, 4));
        assertEquals(TestCards.cards("KS KH 9D KD 2H"), game.player(1).hand().cards());
        assertEquals(TestCards.cards("7D 4C 2S 5C 3S"), game.discardPile());

        assertEquals(Phase.BET2, game.phase());
        assertEquals(0, game.playerToAct());
        game.check(0);
        game.bet(1);
        assertEquals(17, game.pot());
        game.call(0);

        assertEquals(Phase.END, game.phase());
        assertEquals(0, game.pot());
        assertEquals(Map.of(0, 22), game.payouts());
        assertEquals(111, game.player(0).chips());
        assertEquals(89, game.player(1).chips());
        assertEquals(200, game.totalChips());
        assertEquals(List.of(Phase.LOBBY, Phase.ANTE, Phase.DEAL, Phase.BET1, Phase.DRAW, Phase.BET2,
                Phase.SHOWDOWN, Phase.PAYOUT, Phase.END), game.phaseHistory());
    }

    @Test
    void toCallIsWhatAPlayerMustAddToStayIn() {
        Game game = twoPlayerShowdownGame();
        assertEquals(0, game.toCall(0));                 // lobby
        game.start();
        assertEquals(0, game.toCall(0));
        assertEquals(0, game.toCall(1));

        game.bet(0);
        assertEquals(0, game.toCall(0));
        assertEquals(5, game.toCall(1));
        game.raise(1);
        assertEquals(5, game.toCall(0));
        assertEquals(0, game.toCall(1));
        game.call(0);

        assertEquals(Phase.DRAW, game.phase());
        assertEquals(0, game.toCall(0));                 // not a betting phase
        assertThrows(InvalidMoveException.class, () -> game.toCall(99));
    }

    @Test
    void handEndingWithAFoldSkipsDrawAndShowdown() {
        Game game = twoPlayerShowdownGame();
        game.start();

        game.bet(0);
        game.fold(1);

        assertEquals(Phase.END, game.phase());
        assertEquals(Map.of(0, 7), game.payouts());
        assertEquals(101, game.player(0).chips());
        assertEquals(99, game.player(1).chips());
        assertEquals(200, game.totalChips());
        assertEquals(List.of(Phase.LOBBY, Phase.ANTE, Phase.DEAL, Phase.BET1, Phase.PAYOUT, Phase.END),
                game.phaseHistory());
    }

    @Test
    void tiedHandsSplitThePotEqually() {
        Game game = lobby(2, TestCards.deck("", "KS QD 9C 5H 2C", "KH QC 9S 5D 2D"));
        game.start();

        allCheck(game, 0, 1);
        game.draw(0, draw());
        game.draw(1, draw());
        allCheck(game, 0, 1);

        assertEquals(Phase.END, game.phase());
        assertEquals(Map.of(0, 1, 1, 1), game.payouts());
        assertEquals(100, game.player(0).chips());
        assertEquals(100, game.player(1).chips());
        assertEquals(200, game.totalChips());
    }

    @Test
    void oddPotRemainderGoesToTheEarliestTiedSeat() {
        Game game = lobby(3, TestCards.deck("", "KS QD 9C 5H 2C", "KH QC 9S 5D 2D", "AS 7D 6C 4H 3D"));
        game.start();
        assertEquals(3, game.pot());

        game.check(0);
        game.check(1);
        game.fold(2);
        assertEquals(Phase.DRAW, game.phase());
        game.draw(0, draw());
        game.draw(1, draw());
        assertEquals(Phase.BET2, game.phase());
        game.check(0);
        game.check(1);

        assertEquals(Map.of(0, 2, 1, 1), game.payouts());
        assertEquals(101, game.player(0).chips());
        assertEquals(100, game.player(1).chips());
        assertEquals(99, game.player(2).chips());
        assertEquals(300, game.totalChips());
    }

    @Test
    void raisesAreCostedAndCappedAndChipsAreConserved() {
        Game game = lobby(3, TestCards.deck("", "KS QD 9C 5H 2C", "KH QC 9S 5D 2D", "AS 7D 6C 4H 3D"));
        game.start();

        game.bet(0);
        game.raise(1);
        game.raise(2);
        assertEquals(3 + 5 + 10 + 15, game.pot());
        assertThrows(InvalidBetException.class, () -> game.raise(0));
        game.call(0);
        game.call(1);

        assertEquals(Phase.DRAW, game.phase());
        assertEquals(3 + 15 * 3, game.pot());
        assertEquals(300, game.totalChips());
    }

    // ------------------------------------------------------------ Lobby

    @Test
    void cannotJoinAFullGameOrAfterTheStartAndCannotStartEarly() {
        Game game = new Game(GameConfig.defaults(2), Deck.shuffled(new Random(1)));
        game.join("Alice");

        assertThrows(InvalidMoveException.class, game::start);        // waiting for a second player
        assertThrows(InvalidMoveException.class, () -> game.join(" ")); // blank name
        game.join("Bob");
        assertThrows(InvalidMoveException.class, () -> game.join("Carol"));   // full

        game.start();
        assertThrows(WrongPhaseException.class, () -> game.join("Carol"));
        assertThrows(WrongPhaseException.class, game::start);
    }

    @Test
    void leavingTheLobbyFreesTheSeat() {
        Game game = new Game(GameConfig.defaults(2), Deck.shuffled(new Random(1)));
        int alice = game.join("Alice");
        int bob = game.join("Bob");

        game.leave(alice);
        assertEquals(1, game.playerCount());
        int carol = game.join("Carol");

        assertTrue(carol != alice && carol != bob);
        game.start();
        assertEquals(Phase.BET1, game.phase());
    }

    // -------------------------------------------------- Rejected moves (P-T4)

    @Test
    void rejectedBettingMovesLeaveTheStateUnchanged() {
        Game game = twoPlayerShowdownGame();
        game.start();
        String before = snapshot(game, 0, 1);

        assertThrows(OutOfTurnException.class, () -> game.bet(1));
        assertThrows(WrongPhaseException.class, () -> game.draw(0, draw()));
        assertThrows(InvalidBetException.class, () -> game.call(0));
        assertThrows(InvalidBetException.class, () -> game.raise(0));
        assertThrows(InvalidMoveException.class, () -> game.check(99));
        assertEquals(before, snapshot(game, 0, 1));

        game.bet(0);
        String afterBet = snapshot(game, 0, 1);
        assertThrows(InvalidBetException.class, () -> game.check(1));
        assertThrows(InvalidBetException.class, () -> game.bet(1));
        assertThrows(OutOfTurnException.class, () -> game.call(0));
        assertEquals(afterBet, snapshot(game, 0, 1));
    }

    @Test
    void illegalDrawsAreRejectedAndChangeNothing() {
        Game game = twoPlayerShowdownGame();
        game.start();
        game.bet(0);
        game.call(1);
        assertEquals(Phase.DRAW, game.phase());
        String before = snapshot(game, 0, 1);

        assertThrows(IllegalDrawException.class, () -> game.draw(0, draw(0, 1, 2, 3)));   // over the limit
        assertThrows(IllegalDrawException.class, () -> game.draw(0, draw(1, 1)));         // duplicate
        assertThrows(IllegalDrawException.class, () -> game.draw(0, draw(5)));            // out of range
        assertThrows(IllegalDrawException.class, () -> game.draw(0, draw(-1)));           // out of range
        assertThrows(OutOfTurnException.class, () -> game.draw(1, draw(0)));              // not Bob's turn yet
        assertThrows(WrongPhaseException.class, () -> game.check(0));               // betting during draw

        assertEquals(before, snapshot(game, 0, 1));
        assertEquals(TestCards.cards("AS AH 7D 4C 2S"), game.player(0).hand().cards());
        assertTrue(game.discardPile().isEmpty());

        game.draw(0, draw(2, 3, 4));                                                      // a legal draw still works
        assertThrows(OutOfTurnException.class, () -> game.draw(0, draw(0)));              // cannot draw twice
    }

    @Test
    void nothingIsAcceptedBeforeTheStartOrAfterTheEnd() {
        Game game = twoPlayerShowdownGame();
        assertThrows(WrongPhaseException.class, () -> game.check(0));

        game.start();
        game.bet(0);
        game.fold(1);

        assertThrows(WrongPhaseException.class, () -> game.check(0));
    }

    // --------------------------------------------------------- Privacy (P-T6)

    @Test
    void playersSeeTheirOwnCardsButNotOthersBeforeTheShowdown() {
        Game game = twoPlayerShowdownGame();
        game.start();

        GameView alice = game.viewFor(0);
        assertEquals(TestCards.cards("AS AH 7D 4C 2S"), alice.players().get(0).cards());
        assertTrue(alice.players().get(1).cards().isEmpty());
        GameView bob = game.viewFor(1);
        assertTrue(bob.players().get(0).cards().isEmpty());
        assertEquals(TestCards.cards("KS KH 9D 5C 3S"), bob.players().get(1).cards());
        assertEquals(-1, alice.players().get(1).cardsDrawn());

        game.bet(0);
        game.call(1);
        game.draw(0, draw(2, 3, 4));

        GameView afterDraw = game.viewFor(1);
        assertEquals(3, afterDraw.players().get(0).cardsDrawn());   // the number is public...
        assertTrue(afterDraw.players().get(0).cards().isEmpty());   // ...the cards are not
        assertEquals(Phase.DRAW, afterDraw.phase());
        assertEquals(1, afterDraw.playerToAct());
        assertEquals(12, afterDraw.pot());
    }

    @Test
    void handsAreRevealedAtShowdownOnlyForPlayersWhoDidNotFold() {
        Game game = lobby(3, TestCards.deck("", "KS QD 9C 5H 2C", "KH QC 9S 5D 2D", "AS 7D 6C 4H 3D"));
        game.start();
        game.check(0);
        game.check(1);
        game.fold(2);
        game.draw(0, draw());
        game.draw(1, draw());
        game.check(0);
        game.check(1);

        GameView view = game.viewFor(1);

        assertEquals(TestCards.cards("KS QD 9C 5H 2C"), view.players().get(0).cards());
        assertEquals(TestCards.cards("KH QC 9S 5D 2D"), view.players().get(1).cards());
        assertTrue(view.players().get(2).cards().isEmpty());      // folded: never shown
        assertTrue(game.viewFor(2).players().get(2).cards().size() == 5);   // but it is still their own hand
    }

    @Test
    void winnerByFoldsDoesNotHaveToShowTheirCards() {
        Game game = twoPlayerShowdownGame();
        game.start();
        game.bet(0);
        game.fold(1);

        assertTrue(game.viewFor(1).players().get(0).cards().isEmpty());
        assertEquals(5, game.viewFor(0).players().get(0).cards().size());
    }

    // ------------------------------------------------------------ Disconnects

    @Test
    void leavingDuringTheHandFoldsThePlayerAndTheRemainingPlayerWins() {
        Game game = twoPlayerShowdownGame();
        game.start();

        game.leave(1);   // not Bob's turn

        assertEquals(Phase.END, game.phase());
        assertEquals(Map.of(0, 2), game.payouts());
        assertEquals(101, game.player(0).chips());
        assertEquals(99, game.player(1).chips());
        assertEquals(200, game.totalChips());
        game.leave(1);   // leaving twice changes nothing
        assertEquals(200, game.totalChips());
    }

    @Test
    void leavingOnYourTurnPassesTheTurnOn() {
        Game game = lobby(3, Deck.shuffled(new Random(1)));
        game.start();
        assertEquals(0, game.playerToAct());

        game.leave(0);

        assertEquals(Phase.BET1, game.phase());
        assertEquals(1, game.playerToAct());
        assertTrue(game.player(0).folded());
        assertEquals(300, game.totalChips());
    }

    @Test
    void leavingBeforeTheRoundIsDecidedCanCloseTheBetting() {
        Game game = lobby(3, Deck.shuffled(new Random(1)));
        game.start();
        game.check(0);
        game.check(1);

        game.leave(2);   // the only player who had not acted yet

        assertEquals(Phase.DRAW, game.phase());
        assertEquals(0, game.playerToAct());
    }

    @Test
    void leavingDuringTheDrawPassesTheTurnOn() {
        Game game = lobby(3, Deck.shuffled(new Random(1)));
        game.start();
        allCheck(game, 0, 1, 2);
        assertEquals(Phase.DRAW, game.phase());
        assertEquals(0, game.playerToAct());

        game.leave(0);

        assertEquals(Phase.DRAW, game.phase());
        assertEquals(1, game.playerToAct());
    }

    @Test
    void secondBettingRoundSkipsPlayersWhoFolded() {
        Game game = lobby(3, Deck.shuffled(new Random(1)));
        game.start();
        game.check(0);
        game.check(1);
        game.fold(2);
        game.draw(0, draw());
        game.draw(1, draw());

        assertEquals(Phase.BET2, game.phase());
        assertEquals(0, game.playerToAct());
        game.check(0);
        assertEquals(1, game.playerToAct());   // seat 2 folded and is skipped
    }

    @Test
    void discardedCardsNeverGoBackIntoPlay() {
        Game game = twoPlayerShowdownGame();
        game.start();
        game.bet(0);
        game.call(1);
        game.draw(0, draw(2, 3, 4));
        game.draw(1, draw(3, 4));

        List<Card> discarded = game.discardPile();

        assertEquals(5, discarded.size());
        for (int id = 0; id < 2; id++) {
            for (Card card : game.player(id).hand().cards()) {
                assertFalse(discarded.contains(card), "discarded card is in a hand again: " + card);
            }
        }
    }
}
