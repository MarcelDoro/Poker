package game;

import java.util.List;

/**
 * A snapshot of the public state of a game as seen by one player.
 *
 * @param phase        current phase
 * @param pot          chips in the pot
 * @param currentBet   amount each player must have put in to stay in the current betting round (0 outside betting)
 * @param playerToAct  id of the player who must act, or -1 if nobody
 * @param viewerId     id of the player this view was made for
 * @param players      all players in seat order
 */
public record GameView(Phase phase, int pot, int currentBet, int playerToAct, int viewerId,
                       List<PlayerView> players) {
}
