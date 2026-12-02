package protocol;

import java.util.regex.Pattern;

/** Character-level rules shared by the message classes. */
final class Syntax {

    private static final Pattern GAME = Pattern.compile("g[0-9]{1,9}");
    private static final Pattern PLAYER = Pattern.compile("p[0-9]{1,9}");
    private static final Pattern WORD = Pattern.compile("[A-Z_]+");

    private Syntax() {
    }

    /** {@code "-"} or {@code g} and digits. */
    static boolean isGameField(String field) {
        return "-".equals(field) || GAME.matcher(field).matches();
    }

    /** {@code "-"} or {@code p} and digits. */
    static boolean isPlayerField(String field) {
        return "-".equals(field) || PLAYER.matcher(field).matches();
    }

    /** Upper-case letters and underscores: actions and keys. */
    static boolean isWord(String text) {
        return WORD.matcher(text).matches();
    }

    /** A control character or any whitespace other than the plain space that separates fields. */
    static boolean isOddCharacter(char c) {
        return c != ' ' && (Character.isISOControl(c) || Character.isWhitespace(c) || Character.isSpaceChar(c));
    }

    /** A parameter value: not empty, no whitespace, no control characters, no {@code =}. */
    static boolean isValue(String text) {
        if (text.isEmpty()) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == ' ' || c == '=' || isOddCharacter(c)) {
                return false;
            }
        }
        return true;
    }
}
