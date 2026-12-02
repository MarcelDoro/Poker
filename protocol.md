# Protocol: Five-Card Draw Poker

Text protocol over TCP. The server is authoritative: clients only send requests, the server checks them with the game engine and answers. The protocol layer turns text into engine calls (`game.bet(id)`, `game.draw(id, indices)`, ...) and contains no game rules. The parser only checks syntax; it does not know the phase or whose turn it is.

## 1. Framing and line format

One message is one line of UTF-8 text ending with LF (`\n`). TCP delivers a stream, so a read may contain part of a line or several lines. The receiver collects bytes until LF and only then decodes the complete line, which also keeps a UTF-8 character that was split between two reads intact. A line is at most 200 bytes (without the LF); a longer line is rejected with `ERR CODE=LINE_TOO_LONG` and the server closes the connection, because the start of the next line can no longer be found. The same happens with a line that is not valid UTF-8 (`ERR CODE=BAD_SYNTAX`). A CR directly before the LF is ignored, so `telnet` works; the server always sends LF only.

```
line      = game, " ", player, " ", action, { " ", key, "=", value }, LF ;
game      = "-" | "g", digits ;
player    = "-" | "p", digits ;
action    = upper-case letters and "_" ;
key       = upper-case letters and "_" ;
value     = one or more characters without whitespace ;
```

Actions and keys are case-sensitive and upper case. Values contain no spaces; lists are separated by commas. Player names are 1-20 characters made of letters (any UTF-8 letter), digits, `_` and `-`; they contain no spaces.

### Where `-` is used

| Place | Meaning |
|---|---|
| GAME or PLAYER in a **client message** | "no id yet". Allowed only for `HELLO` and `CREATE` (`- - ...`) and, for `JOIN`, as PLAYER (`g1 - JOIN ...`). After `WELCOME` every client message carries both ids. |
| GAME in a **server message** | The message was sent before a game id existed (the reply to `HELLO`, an early `ERR`). |
| PLAYER in a **server message** | **A public message for every player in the game.** Examples: `g1 - TURN ...`, `g1 - END ...`. |
| PLAYER = `p2` in a server message | A **private message for player p2 only**: the reply to their command or their cards. |
| Value `CARDS=-` | "no cards", that is, keep the whole hand in `DRAW`. |

### Data types

| Type | Format | Example |
|---|---|---|
| id | `g` or `p` plus a number | `g1`, `p2` |
| `card` | rank + suit; ranks `2-9 T J Q K A`, suits `C D H S` | `AS`, `TD`, `7C` |
| card list | cards separated by commas | `AS,TD,7H,7C,2S` |
| index list | numbers 0-4 separated by commas | `0,2`, or `-` for none |
| phase | `LOBBY ANTE DEAL BET1 DRAW BET2 SHOWDOWN PAYOUT END` | `BET1` |
| `PLAYERS` | integer 2-4 | `3` |

Ids are only for routing and for checking that the message matches the connection. The server ties each connection to exactly one player in one game when it sends `WELCOME`. A message with a different game or player id than the connection's is rejected with `ERR CODE=WRONG_IDENTITY`; a player cannot move for someone else. The engine uses numeric ids internally (`p1` is player 0 or any other fixed mapping; the mapping is the server's business).

## 2. Stage before ids are assigned

A new connection has no game and no player. In this stage only `HELLO`, `CREATE`, `JOIN` and `QUIT` are accepted, and `HELLO` must come first.

1. `- - HELLO VERSION=1` : the server answers `- - OK ACTION=HELLO`, or `- - ERR CODE=UNSUPPORTED_VERSION`.
2. `- - CREATE ...` or `g1 - JOIN ...` : the server answers `g1 p1 WELCOME GAME=g1 PLAYER=p1`. From now on the connection belongs to that player.

Any other command in this stage gets `- - ERR CODE=HELLO_REQUIRED` (before HELLO) or `- - ERR CODE=NOT_JOINED` (after HELLO). Errors in this stage use the prefix `- -`.

## 3. Messages from client to server

| Action | Parameters | Allowed when | Success | Typical errors |
|---|---|---|---|---|
| `HELLO` | `VERSION` (integer; now `1`) | first message of a connection | `- - OK ACTION=HELLO` | `UNSUPPORTED_VERSION`, `MISSING_PARAMETER`, `BAD_VALUE`, `ALREADY_GREETED` |
| `CREATE` | `NAME`; optional `PLAYERS` (2-4, default = server's default) | after HELLO, no game yet | `WELCOME` to the creator, who becomes the **initiator** | `BAD_VALUE`, `MISSING_PARAMETER`, `ALREADY_JOINED`, `SERVER_FULL` |
| `JOIN` | game id in the GAME field; `NAME` | after HELLO, no game yet; game in `LOBBY` | `WELCOME` to the new player; public `PLAYER_JOINED` | `GAME_NOT_FOUND`, `GAME_FULL`, `WRONG_PHASE` (game already started), `BAD_VALUE`, `ALREADY_JOINED` |
| `START` | none | `LOBBY`; only the initiator; all `PLAYERS` seats taken | `OK ACTION=START`, then the events of section 5 | `NOT_AUTHORIZED`, `NOT_ENOUGH_PLAYERS`, `WRONG_PHASE` |
| `CHECK` | none | `BET1`/`BET2`, your turn, nothing to match | `OK` | `WRONG_PHASE`, `OUT_OF_TURN`, `INVALID_BET` |
| `BET` | none | `BET1`/`BET2`, your turn, no bet pending | `OK` | `WRONG_PHASE`, `OUT_OF_TURN`, `INVALID_BET`, `INSUFFICIENT_CHIPS` |
| `CALL` | none | `BET1`/`BET2`, your turn, a bet is pending | `OK` | same as `BET` |
| `RAISE` | none | `BET1`/`BET2`, your turn, a bet is pending, raise limit not reached | `OK` | same as `BET` |
| `FOLD` | none | `BET1`/`BET2`, your turn | `OK` | `WRONG_PHASE`, `OUT_OF_TURN` |
| `DRAW` | `CARDS` = index list, or `-` for no exchange | `DRAW`, your turn | `OK`, then a private `HAND` | `WRONG_PHASE`, `OUT_OF_TURN`, `ILLEGAL_DRAW`, `BAD_VALUE` |
| `STATUS` | none | after `WELCOME` | private `STATUS` (section 5) | `NOT_JOINED` |
| `LEAVE` | none | after `WELCOME` | `OK ACTION=LEAVE` | `NOT_JOINED` |
| `QUIT` | none | any time | server closes the connection | none |

Notes:
- **Fixed-limit betting.** `BET` and `RAISE` take no amount: every bet and raise is exactly `betSize`, and the server works out what a move costs (a raise costs the difference to the current bet plus one bet). A parameter named `TO` would only add a second meaning, so it is not used.
- **`START` and the initiator.** The creator of the game starts it, and only when all `PLAYERS` seats are taken. If the initiator leaves the lobby, the initiator role passes to the player who joined next.
- **`CHECK`, `CALL` and `FOLD` take no parameters.** Any parameter on a command that takes none is `UNKNOWN_PARAMETER`.
- **Syntax versus rules.** A badly written line (unknown action, missing, unknown or duplicated parameter, bad number or id) is rejected by the parser. A well-written command at the wrong moment (not your turn, wrong phase) is rejected by the server and the engine. Both get a controlled `ERR` reply and the game is unchanged.

## 4. Replies and errors

Every client message gets exactly one reply, sent only to the sender (PLAYER = the sender's id).

| Reply | Meaning |
|---|---|
| `g1 p1 OK ACTION=BET` | The command was accepted. |
| `g1 p1 WELCOME GAME=g1 PLAYER=p1` | You are seated in game g1. |
| `g1 p1 ERR CODE=OUT_OF_TURN` | The command was rejected. State unchanged, nobody else is told. |

Before ids exist the prefix is `- -`, for example `- - ERR CODE=UNKNOWN_ACTION`.

| Code | Raised when | Source |
|---|---|---|
| `UNKNOWN_ACTION` | action not in the dictionary | parser |
| `MISSING_PARAMETER` | a required key is absent | parser |
| `UNKNOWN_PARAMETER` | a key the action does not accept | parser |
| `DUPLICATE_PARAMETER` | the same key twice | parser |
| `BAD_SYNTAX` | the line is not `GAME PLAYER ACTION [KEY=VALUE ...]` (empty or missing fields, a parameter without `=`, control characters, invalid UTF-8) | parser / framing |
| `BAD_VALUE` | wrong type or range (not a number, `PLAYERS=7`, `VERSION=0`, a malformed index list such as `1,,2`, a name with forbidden characters) | parser |
| `BAD_ID` | game or player id is not `-` or `g`/`p` plus digits | parser |
| `LINE_TOO_LONG` | more than 200 bytes before LF | framing |
| `HELLO_REQUIRED` / `ALREADY_GREETED` / `UNSUPPORTED_VERSION` | handshake problems | server |
| `NOT_JOINED` / `ALREADY_JOINED` | command needs a seat and you have none / you already have one | server |
| `WRONG_IDENTITY` | game or player id does not match this connection | server |
| `GAME_NOT_FOUND` / `GAME_FULL` / `SERVER_FULL` | lobby problems | server |
| `NOT_AUTHORIZED` | `START` by someone other than the initiator | server |
| `NOT_ENOUGH_PLAYERS` | `START` before all seats are taken | server |
| `WRONG_PHASE` | not allowed in this phase | `WrongPhaseException` |
| `OUT_OF_TURN` | not your turn | `OutOfTurnException` |
| `INVALID_BET` | the betting move is not legal now | `InvalidBetException` |
| `INSUFFICIENT_CHIPS` | you cannot pay for the move; only `FOLD` is possible | `InsufficientChipsException` |
| `ILLEGAL_DRAW` | too many cards, duplicate or out-of-range index | `IllegalDrawException` |
| `INVALID_MOVE` | any other rejected request | `InvalidMoveException` |

## 5. Messages from server to clients

Public events (PLAYER = `-`) go to every player in the game, in the order the changes happened. Private messages (PLAYER = `pN`) go to that player only. Events are never rebuilt from the whole model: each message is made from the data its recipients may see.

| Message | Recipients | Fields |
|---|---|---|
| `g1 pN WELCOME` | the new player | `GAME`, `PLAYER` |
| `g1 - PLAYER_JOINED` | everybody | `PLAYER`, `NAME` |
| `g1 - PLAYER_LEFT` | everybody | `PLAYER` |
| `g1 - STARTED` | everybody | `PLAYERS` (`id:name` pairs in seat order, so everybody learns the names), `ANTE` |
| `g1 pN HAND` | only the owner | `CARDS` (five cards); sent after the deal and again after each of your own draws |
| `g1 - PHASE` | everybody | `NAME` (a phase) |
| `g1 - TURN` | everybody | `PLAYER` (who must act), `PHASE`, `TO_CALL` (chips the player must add to stay in; 0 in the draw phase) |
| `g1 - MOVED` | everybody | `PLAYER`, `MOVE` (`CHECK BET CALL RAISE FOLD`), `POT` |
| `g1 - DREW` | everybody | `PLAYER`, `COUNT` (number of cards exchanged; never which ones) |
| `g1 - SHOWDOWN` | everybody; only if a showdown happens | `PLAYER`, `CARDS`, `CATEGORY`; one line per player who did not fold |
| `g1 - PAYOUT` | everybody | `WINNERS` (`id:chips` list), `STACKS` (`id:chips` for all players) |
| `g1 - END` | everybody | `REASON` = `NORMAL`, `FOLDS` or `DISCONNECT` |
| `g1 pN STATUS` | the player who asked | `PHASE`, `POT`, `TURN` (player id or `-`), `STACKS`, `FOLDED` (ids), and `CARDS` (only the asker's own hand) |

If everybody else folded, `PAYOUT` and `END REASON=FOLDS` are sent and there is no `SHOWDOWN`: the winner does not have to show their cards. `STATUS` is for a client that lost track; normal play needs only events.

### Privacy rules

- A hand is sent only to its owner (`HAND`, own part of `STATUS`).
- Other players' cards appear only in `SHOWDOWN`, and only for players who did not fold.
- `DREW` gives the count, never the cards. The discard pile is not published.
- The deck, its order and any seed stay on the server and are never sent or logged to clients.
- `ERR` replies and `STATUS` never contain another player's cards.

## 6. Example session (server started with default 2 players)

```
Alice -> - - HELLO VERSION=1
         - - OK ACTION=HELLO
Alice -> - - CREATE NAME=Alice
         g1 p1 WELCOME GAME=g1 PLAYER=p1
Bob   -> - - HELLO VERSION=1
         - - OK ACTION=HELLO
Bob   -> g1 - JOIN NAME=Bob
         g1 p2 WELCOME GAME=g1 PLAYER=p2
         g1 - PLAYER_JOINED PLAYER=p2 NAME=Bob                 (to Alice and Bob)
Alice -> g1 p1 START
         g1 p1 OK ACTION=START
         g1 - STARTED PLAYERS=p1:Alice,p2:Bob ANTE=1           (to everybody)
         g1 p1 HAND CARDS=AS,AH,7D,4C,2S                       (only Alice)
         g1 p2 HAND CARDS=KS,KH,9D,5C,3S                       (only Bob)
         g1 - PHASE NAME=BET1
         g1 - TURN PLAYER=p1 PHASE=BET1 TO_CALL=0
Alice -> g1 p1 BET
         g1 p1 OK ACTION=BET
         g1 - MOVED PLAYER=p1 MOVE=BET POT=7
         g1 - TURN PLAYER=p2 PHASE=BET1 TO_CALL=5
Bob   -> g1 p2 CALL
         g1 p2 OK ACTION=CALL
         g1 - MOVED PLAYER=p2 MOVE=CALL POT=12
         g1 - PHASE NAME=DRAW
         g1 - TURN PLAYER=p1 PHASE=DRAW TO_CALL=0
Alice -> g1 p1 DRAW CARDS=2,3,4
         g1 p1 OK ACTION=DRAW
         g1 p1 HAND CARDS=AS,AH,AC,QD,JC                       (only Alice)
         g1 - DREW PLAYER=p1 COUNT=3
         g1 - TURN PLAYER=p2 PHASE=DRAW TO_CALL=0
Bob   -> g1 p2 DRAW CARDS=-
         g1 p2 OK ACTION=DRAW
         g1 - DREW PLAYER=p2 COUNT=0
         ...                                                   (second betting round)
         g1 - PHASE NAME=SHOWDOWN
         g1 - SHOWDOWN PLAYER=p1 CARDS=AS,AH,AC,QD,JC CATEGORY=THREE_OF_A_KIND
         g1 - SHOWDOWN PLAYER=p2 CARDS=KS,KH,9D,KD,2H CATEGORY=THREE_OF_A_KIND
         g1 - PAYOUT WINNERS=p1:22 STACKS=p1:111,p2:89
         g1 - END REASON=NORMAL
```

Rejected commands:

```
Bob -> g1 p2 CHECK                     (it is Alice's turn)
       g1 p2 ERR CODE=OUT_OF_TURN
Bob -> g1 p1 FOLD                      (Bob tries to move for Alice)
       g1 p2 ERR CODE=WRONG_IDENTITY
Bob -> g1 p2 DRAW CARDS=1,1
       g1 p2 ERR CODE=ILLEGAL_DRAW     (duplicate index, rejected by the engine)
Bob -> g1 p2 BET AMOUNT=10
       g1 p2 ERR CODE=UNKNOWN_PARAMETER
```

## 7. Disconnects

| Moment | What happens | Message to the others |
|---|---|---|
| Lobby (`LEAVE` or closed connection) | The seat is freed; the game stays open for new players. If the initiator left, the next player becomes initiator. If nobody is left, the game is removed. | `PLAYER_LEFT` |
| During a hand | The player folds. If it was their turn, the turn passes on. If one player is left, they win the pot without a showdown. | `PLAYER_LEFT`, then `PAYOUT`, `END REASON=DISCONNECT` or the normal next events |
| After the hand (`END`) | Nothing changes. | none |

After `END` the game is removed and every connection that was in it goes back to the stage after `HELLO`: it can `CREATE` or `JOIN` another game on the same connection, without a new `HELLO`.

The server keeps running after any disconnect. A client whose write fails or times out is treated as disconnected, so one slow client cannot block the others.

## 8. Server parameters

```
java -jar poker-server/target/<server-jar>.jar <defaultPlayers> [port]
```

`<defaultPlayers>` (2-4) is the player count used when `CREATE` has no `PLAYERS`. Another number can be given per game with `CREATE PLAYERS=4 NAME=...`, so a game for 3 players and then one for 4 can be played without restarting the server.
