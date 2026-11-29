package game;

import cards.Card;

import java.util.List;

/**
 * What a viewer is allowed to know about one player.
 *
 * @param id         player id
 * @param name       player name
 * @param chips      chips left
 * @param folded     whether the player has folded
 * @param cardsDrawn cards exchanged in the draw phase, or -1 if not drawn yet
 * @param cards      the cards the viewer may see: own cards always; others only after a showdown and only
 *                   for players who did not fold; otherwise empty
 */
public record PlayerView(int id, String name, int chips, boolean folded, int cardsDrawn, List<Card> cards) {
}
