package client;

import protocol.ClientAction;
import protocol.ProtocolException;
import protocol.Request;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Turns what the user types into protocol lines.
 *
 * <p><strong>Responsibility:</strong> No network and no console here, so it is easy to test. The user writes
 * short words ({@code bet}, {@code draw 1 3}); the client adds the game and player ids and builds the line with
 * {@link Request}, which also checks the syntax. Rules of the game are not checked here: the server decides.</p>
 *
 * <p><strong>Card numbers:</strong> the screen numbers the cards 1 to 5; the protocol counts from 0. The
 * conversion is made here and nowhere else.</p>
 */
final class Commands {

    /** What to do with one input line. */
    static final class Outcome {

        /** The kinds of result. */
        enum Kind { SEND, SHOW, QUIT, NOTHING }

        private final Kind kind;
        private final String text;

        private Outcome(Kind kind, String text) {
            this.kind = kind;
            this.text = text;
        }

        /** Returns what to do. */
        Kind kind() {
            return kind;
        }

        /** Returns the protocol line (for SEND) or the text for the user (for SHOW). */
        String text() {
            return text;
        }

        static Outcome send(String line) {
            return new Outcome(Kind.SEND, line);
        }

        static Outcome show(String message) {
            return new Outcome(Kind.SHOW, message);
        }

        static Outcome quit(String line) {
            return new Outcome(Kind.QUIT, line);
        }

        static Outcome nothing() {
            return new Outcome(Kind.NOTHING, "");
        }
    }

    /** The help text. */
    static final String HELP = String.join("\n",
            "Commands:",
            "  create <name> [players]   open a new game (2-4 players)",
            "  join <game> <name>        join a game, for example: join g1 Bob",
            "  start                     start the game (only the player who created it)",
            "  check | bet | call | raise | fold",
            "  draw <numbers>            exchange cards by their numbers 1-5, for example: draw 2 4",
            "  draw none                 keep all cards",
            "  status                    show the state of the game",
            "  leave                     leave the game, the connection stays open",
            "  quit                      leave and close the connection",
            "  help                      show this text");

    private Commands() {
    }

    /**
     * Translates one line typed by the user.
     *
     * @param input  the line, without line end
     * @param state  the seat of the client (ids for the commands)
     * @return what to do with it
     */
    static Outcome translate(String input, ClientState state) {
        String trimmed = input.trim();
        if (trimmed.isEmpty()) {
            return Outcome.nothing();
        }
        String[] words = trimmed.split("\\s+");
        String word = words[0].toLowerCase(Locale.ROOT);
        try {
            return switch (word) {
                case "help", "?" -> Outcome.show(HELP);
                case "quit", "exit" -> Outcome.quit(Request.command(ClientAction.QUIT, "-", "-").encode());
                case "create" -> create(words);
                case "join" -> join(words);
                case "draw" -> draw(words, state);
                case "start" -> seated(ClientAction.START, words, state);
                case "check" -> seated(ClientAction.CHECK, words, state);
                case "bet" -> seated(ClientAction.BET, words, state);
                case "call" -> seated(ClientAction.CALL, words, state);
                case "raise" -> seated(ClientAction.RAISE, words, state);
                case "fold" -> seated(ClientAction.FOLD, words, state);
                case "status" -> seated(ClientAction.STATUS, words, state);
                case "leave" -> seated(ClientAction.LEAVE, words, state);
                default -> Outcome.show("Unknown command '" + words[0] + "'. Type help.");
            };
        } catch (ProtocolException e) {
            return Outcome.show("Not sent: " + e.getMessage());
        }
    }

    private static Outcome create(String[] words) {
        if (words.length < 2 || words.length > 3) {
            return Outcome.show("Usage: create <name> [players]");
        }
        Integer players = null;
        if (words.length == 3) {
            players = number(words[2]);
            if (players == null) {
                return Outcome.show("The number of players must be a number: " + words[2]);
            }
        }
        return Outcome.send(Request.create(words[1], players).encode());
    }

    private static Outcome join(String[] words) {
        if (words.length != 3) {
            return Outcome.show("Usage: join <game> <name>   (for example: join g1 Bob)");
        }
        String game = words[1].matches("[0-9]+") ? "g" + words[1] : words[1];
        return Outcome.send(Request.join(game, words[2]).encode());
    }

    private static Outcome draw(String[] words, ClientState state) {
        if (!state.isSeated()) {
            return notSeated();
        }
        if (words.length < 2) {
            return Outcome.show("Usage: draw <card numbers 1-5>, for example: draw 2 4   or   draw none");
        }
        List<Integer> indices = new ArrayList<>();
        if (!(words.length == 2 && (words[1].equals("none") || words[1].equals("-")))) {
            for (int i = 1; i < words.length; i++) {
                Integer number = number(words[i]);
                if (number == null || number < 1 || number > 5) {
                    return Outcome.show("Card numbers are 1 to 5, not '" + words[i] + "'.");
                }
                indices.add(number - 1);
            }
        }
        return Outcome.send(Request.draw(state.game(), state.player(), indices).encode());
    }

    private static Outcome seated(ClientAction action, String[] words, ClientState state) {
        if (words.length != 1) {
            return Outcome.show("'" + words[0] + "' takes no arguments.");
        }
        if (!state.isSeated()) {
            return notSeated();
        }
        return Outcome.send(Request.command(action, state.game(), state.player()).encode());
    }

    private static Outcome notSeated() {
        return Outcome.show("You are not in a game yet. Use create <name> or join <game> <name>.");
    }

    private static Integer number(String text) {
        try {
            return Integer.valueOf(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
