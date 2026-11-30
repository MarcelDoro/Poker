package game;

/**
 * The betting moves a player can make. Drawing is not listed here: it is not a betting move and has
 * its own method, {@link Game#draw}.
 */
enum Move {
    CHECK, BET, CALL, RAISE, FOLD
}
