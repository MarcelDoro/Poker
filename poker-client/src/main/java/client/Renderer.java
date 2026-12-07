package client;

import protocol.Message;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Turns server messages into text for the player and keeps {@link ClientState} up to date.
 *
 * <p><strong>Responsibility:</strong> Pure text work, no network: a message goes in, the lines to show come out.
 * It only presents what the server says; it never decides anything about the game.</p>
 */
final class Renderer {

    private final ClientState state;

    Renderer(ClientState state) {
        this.state = state;
    }

    /**
     * Describes one message from the server.
     *
     * @param message a parsed server message
     * @return the lines to show (possibly none)
     */
    List<String> render(Message message) {
        String player = message.player();
        return switch (message.action()) {
            case "OK" -> ok(message);
            case "ERR" -> List.of("Refused: " + explain(message.param("CODE")));
            case "WELCOME" -> welcome(message);
            case "PLAYER_JOINED" -> joined(message);
            case "PLAYER_LEFT" -> List.of(state.nameOf(message.param("PLAYER")) + " left the game.");
            case "STARTED" -> started(message);
            case "HAND" -> List.of("Your hand: " + numbered(message.param("CARDS")));
            case "PHASE" -> List.of("--- " + phaseName(message.param("NAME")) + " ---");
            case "TURN" -> turn(message);
            case "MOVED" -> List.of(state.nameOf(message.param("PLAYER")) + " "
                    + verb(message.param("MOVE")) + ". Pot: " + message.param("POT"));
            case "DREW" -> List.of(state.nameOf(message.param("PLAYER")) + " exchanged "
                    + message.param("COUNT") + " card(s).");
            case "SHOWDOWN" -> List.of(state.nameOf(message.param("PLAYER")) + " shows "
                    + message.param("CARDS").replace(',', ' ') + " (" + category(message.param("CATEGORY")) + ")");
            case "PAYOUT" -> payout(message);
            case "END" -> end(message);
            case "STATUS" -> status(message);
            default -> List.of("[" + player + "] " + message.encode());
        };
    }

    // ------------------------------------------------------------ Replies

    private List<String> ok(Message message) {
        String action = message.param("ACTION");
        if ("LEAVE".equals(action)) {
            state.left();
            return List.of("You left the game. You can create or join another one.");
        }
        return List.of();                       // accepted commands show their effect as events
    }

    private static String explain(String code) {
        if (code == null) {
            return "unknown error";
        }
        return switch (code) {
            case "OUT_OF_TURN" -> "it is not your turn";
            case "WRONG_PHASE" -> "that is not possible in this phase";
            case "INVALID_BET" -> "that bet is not allowed now";
            case "INSUFFICIENT_CHIPS" -> "you do not have enough chips";
            case "ILLEGAL_DRAW" -> "you cannot exchange these cards";
            case "NOT_AUTHORIZED" -> "only the player who created the game can do that";
            case "NOT_ENOUGH_PLAYERS" -> "the game is not full yet";
            case "GAME_NOT_FOUND" -> "there is no such game";
            case "GAME_FULL" -> "the game is full";
            case "ALREADY_JOINED" -> "you are already in a game";
            case "NOT_JOINED" -> "you are not in a game";
            case "SERVER_FULL" -> "the server has too many games";
            case "WRONG_IDENTITY" -> "the ids do not match your seat";
            case "UNSUPPORTED_VERSION" -> "the server speaks another protocol version";
            default -> code;
        };
    }

    // ------------------------------------------------------------- Lobby

    private List<String> welcome(Message message) {
        state.seated(message.param("GAME"), message.param("PLAYER"));
        return List.of("You are in game " + message.param("GAME") + " as " + message.param("PLAYER")
                + ". Waiting for the players; the creator types start.");
    }

    private List<String> joined(Message message) {
        String id = message.param("PLAYER");
        state.name(id, message.param("NAME"));
        String who = state.isMe(id) ? message.param("NAME") + " (you)" : message.param("NAME");
        return List.of(who + " joined as " + id + ".");
    }

    private List<String> started(Message message) {
        List<String> names = new ArrayList<>();
        for (String pair : message.param("PLAYERS").split(",")) {
            String[] parts = pair.split(":", 2);
            if (parts.length == 2) {
                state.name(parts[0], parts[1]);
                names.add(parts[1]);
            }
        }
        return List.of("The game has started. Players: " + String.join(", ", names)
                + ". Ante: " + message.param("ANTE") + ".");
    }

    // -------------------------------------------------------------- Play

    private List<String> turn(Message message) {
        String who = message.param("PLAYER");
        String phase = message.param("PHASE");
        String toCall = message.param("TO_CALL");
        if (!state.isMe(who)) {
            return List.of("Waiting for " + state.nameOf(who) + " (" + phaseName(phase).toLowerCase(Locale.ROOT) + ")...");
        }
        if ("DRAW".equals(phase)) {
            return List.of(">>> Your turn to exchange cards: draw <numbers 1-5>, or draw none.");
        }
        if (toCall == null || "0".equals(toCall)) {
            return List.of(">>> Your turn (" + phaseName(phase).toLowerCase(Locale.ROOT) + "): check, bet or fold.");
        }
        return List.of(">>> Your turn (" + phaseName(phase).toLowerCase(Locale.ROOT) + "). To stay in add "
                + toCall + " chips: call, raise or fold.");
    }

    private List<String> payout(Message message) {
        List<String> winners = new ArrayList<>();
        for (String pair : message.param("WINNERS").split(",")) {
            String[] parts = pair.split(":", 2);
            winners.add(state.nameOf(parts[0]) + " +" + (parts.length == 2 ? parts[1] : "?"));
        }
        return List.of("Winner: " + String.join(", ", winners) + ". Chips: " + chips(message.param("STACKS")));
    }

    private List<String> end(Message message) {
        String reason = message.param("REASON");
        state.left();
        String why = switch (reason == null ? "" : reason) {
            case "DISCONNECT" -> " (a player disconnected)";
            case "FOLDS" -> " (everybody else folded)";
            default -> "";
        };
        return List.of("Game over" + why + ". You can create or join another game.");
    }

    private List<String> status(Message message) {
        List<String> lines = new ArrayList<>();
        String turn = message.param("TURN");
        lines.add("Status: " + phaseName(message.param("PHASE")).toLowerCase(Locale.ROOT)
                + ", pot " + message.param("POT")
                + ", turn: " + ("-".equals(turn) ? "nobody" : state.nameOf(turn)));
        lines.add("Chips: " + chips(message.param("STACKS")));
        String folded = message.param("FOLDED");
        if (folded != null && !"-".equals(folded)) {
            List<String> names = new ArrayList<>();
            for (String id : folded.split(",")) {
                names.add(state.nameOf(id));
            }
            lines.add("Folded: " + String.join(", ", names));
        }
        if (message.has("CARDS")) {
            lines.add("Your hand: " + numbered(message.param("CARDS")));
        }
        return lines;
    }

    // ----------------------------------------------------------- Helpers

    private String chips(String stacks) {
        List<String> parts = new ArrayList<>();
        for (String pair : stacks.split(",")) {
            String[] fields = pair.split(":", 2);
            parts.add(state.nameOf(fields[0]) + " " + (fields.length == 2 ? fields[1] : "?"));
        }
        return String.join(", ", parts);
    }

    private static String numbered(String cards) {
        StringBuilder text = new StringBuilder();
        String[] list = cards.split(",");
        for (int i = 0; i < list.length; i++) {
            if (i > 0) {
                text.append("  ");
            }
            text.append('[').append(i + 1).append("] ").append(list[i]);
        }
        return text.toString();
    }

    private static String verb(String move) {
        return switch (move == null ? "" : move) {
            case "CHECK" -> "checked";
            case "BET" -> "bet";
            case "CALL" -> "called";
            case "RAISE" -> "raised";
            case "FOLD" -> "folded";
            default -> String.valueOf(move);
        };
    }

    private static String phaseName(String phase) {
        return switch (phase == null ? "" : phase) {
            case "BET1" -> "Betting round 1";
            case "DRAW" -> "Draw";
            case "BET2" -> "Betting round 2";
            case "SHOWDOWN" -> "Showdown";
            default -> String.valueOf(phase);
        };
    }

    private static String category(String category) {
        return category == null ? "?" : category.toLowerCase(Locale.ROOT).replace('_', ' ');
    }
}
