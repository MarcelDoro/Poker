# Poker: Networked Five-cards.Card Draw

## 1. Project overview

The server owns the whole game: it shuffles the deck, deals cards, validates every move, decides the winner and settles the pot. Clients only send commands and render the events they receive. A client can never declare its own cards or learn another player's hand before the rules allow it.

## 2. Modules

| Module | Responsibility | Depends on |
|---|---|---|
| `poker-model` | Cards, deck, players, game state and engine, domain validation, hand evaluation, payout | – |
| `poker-common` | Types needed by both sides: protocol messages, parser, serializer | `poker-model` (only if really needed) |
| `poker-server` | Connections, sessions, player ↔ connection binding, command handling, event broadcast | `poker-model`, `poker-common` |
| `poker-client` | Text UI, sending commands, receiving server events | `poker-common` |

## 3. game.Game rules (contract)

Variant: **five-card draw**, 2–4 players, fixed-limit betting.
Sources: [Poker pięciokartowy dobierany (Wikipedia)](https://pl.wikipedia.org/wiki/Poker_pi%C4%99ciokartowy_dobierany).

### 3.1 cards.Deck and cards
- Standard 52-card deck, no jokers. Ranks 2–A, four suits.
- `Rank`, `Suit` and `Card` are immutable value objects. cards.Suit has **no** effect on hand strength.
- The deck is shuffled by the server only. In tests a fixed deck order or a seeded `Random` is injected.
- No card appears twice in the deck or across hands, the stock and the discard pile.

### 3.2 game.Hand ranking (high to low)
1. Straight flush (a royal flush is simply the highest straight flush)
2. Four of a kind
3. Full house
4. Flush
5. Straight
6. Three of a kind
7. Two pair
8. One pair
9. High card

**Ace:** high (A-K-Q-J-10) or low (A-2-3-4-5, the "wheel", the lowest straight). No wrap-around (Q-K-A-2-3 is **not** a straight).

**Comparison:** first by category, then by the tie-breaking values in that category, in order of importance (e.g. for one pair: pair rank, then the three kickers in descending order). Suits are never used to break ties. For the wheel the straight's top card is the 5.

**Tie:** hands with the same category and the same tie-breaking values are equal.

### 3.3 Chips, ante and betting
| Parameter | Default | Notes |
|---|---|---|
| Starting chips per player | 100 | Reset at the start of every game |
| Ante | 1 | Paid by every player into the pot before the deal |
| Bet size | 5 | Fixed-limit: every bet or raise is exactly this amount |
| Max raises per betting round | 2 | After one bet and two raises the round is capped |

- Two betting rounds: **BET1** (after the deal) and **BET2** (after the draw).
- The player in seat 0 acts first; order proceeds by seat. A fold removes the player from the rest of the hand.
- A betting round closes when every non-folded player has acted and all of them have put in equal amounts.
- **Insufficient chips [simplification]:** there is no all-in and there are no side pots. A player who cannot afford a call, bet or raise may only fold. The configuration is validated so this cannot happen with legal play:
  `startingChips ≥ ante + 2 × (1 + maxRaises) × betSize` (with defaults: `100 ≥ 1 + 2×3×5 = 31`). A `CREATE` that violates it is rejected.

Simplification was allowed by the teacher on the Microsoft Teams chat.

### 3.4 Draw
- Each active player, in seat order, discards **0–3** cards (0 = stand pat) and receives the same number from the stock.
- Discarded cards go to the discard pile and **do not return** to the stock during the hand.
- A draw with an out-of-range index, a duplicate index, or more than 3 cards is rejected **entirely**; the hand and the deck stay unchanged (no partial exchange).

### 3.5 End of a hand and settlement
- **Everyone else folds:** the last remaining player wins the pot immediately. No draw and no showdown happens.
- **Showdown:** after BET2 all non-folded players reveal their hands; the best hand wins the whole pot.
- **Tie:** the pot is split equally between the tied players. Indivisible remainder chips go one each to the tied players in seat order starting from seat 0. No chip is created or lost.
- **Chip invariant (checked after every payout):** `sum(player stacks) + pot == players × startingChips`.

### 3.6 game.Game flow

```
LOBBY -> ANTE -> DEAL -> BET1 -> DRAW -> BET2 -> SHOWDOWN -> PAYOUT -> END

Shortcut: in BET1 / DRAW / BET2, when only one player remains -> PAYOUT -> END
Disconnect: a player who disconnects is treated as a fold (see 3.8)
```

### 3.7 game.Action table (engine level)

| game.Action | game.Phase | Who | Conditions | Effect |
|---|---|---|---|---|
| JOIN | LOBBY | any new player | free seat, game not full | Seat assigned, player ID issued |
| CHECK | BET1 / BET2 | player to move | no pending bet | Turn passes |
| BET | BET1 / BET2 | player to move | no pending bet, enough chips | Pot += bet size, bet becomes pending |
| CALL | BET1 / BET2 | player to move | bet pending, enough chips | Pot += difference |
| RAISE | BET1 / BET2 | player to move | bet pending, raise cap not reached, enough chips | Pot += call + raise |
| FOLD | BET1 / BET2 | player to move | – | game.Player leaves the hand |
| DRAW | DRAW | player to move | ≤ 3 distinct valid indices | Cards replaced, turn passes |

Every action is validated **before** any state change. A rejected action leaves the hand, the pot and the turn exactly as they were.

### 3.8 Disconnects
- During **LOBBY:** the player's seat is freed.
- During a **hand:** the player is treated as having folded; others are notified; if one player remains, they win the pot.
- The server never hangs, closes the player's resources, and stays ready for the next game.
- Automatic reconnection, heartbeat and request throttling are out of scope.

### 3.9 Visibility
| Information | Visible to |
|---|---|
| Own hand | Owner only |
| Number of cards drawn by others | Everyone |
| Pot, stacks, phase, whose turn | Everyone |
| Hands at showdown | Everyone, only for players who did not fold |
| cards.Deck order, stock, discard pile | Nobody (server only) |

## 4. Protocol (summary)

Text, UTF-8, one message per line (`\n`). A message may arrive split across reads, or several may arrive in one read; the parser must not assume one read equals one message.

Every line is `GAME PLAYER ACTION [KEY=VALUE ...]`. Before a client has ids it writes `-` in their place (`- - HELLO VERSION=1`, `- - CREATE NAME=Alice PLAYERS=3`, `g1 - JOIN NAME=Bob`). In server messages `-` in the player field means a public message for everybody; private messages (`HAND`) and replies carry the id of one player.
The player ID sent by a client is checked against the connection it came from; it does not authorize a move for another player.

The full table (direction, parameters and types, allowed phase, success reply, errors) is in [`docs/protocol.md`](docs/protocol.md).
Syntax errors are reported by the parser; well-formed but illegal moves (wrong turn, wrong phase, invalid stake or draw) come back from the engine as separate domain errors.

### 4.1 Disconnect policy

One rule covers every case: **a connection that ends is treated as that player leaving the game.** The server decides the outcome itself and tells the others with public events; nobody has to wait for a timeout.

| Situation | What the server does | What the others see |
|---|---|---|
| **Lobby**, a player disconnects or sends `LEAVE` | The seat is freed. If it was the initiator, the next player becomes the initiator. A game with no players left is removed. | `PLAYER_LEFT` |
| **Hand in progress**, a player disconnects (on turn or not) | The player folds. | `PLAYER_LEFT`; if it was that player's turn (betting or draw), the next `TURN` follows |
| **Hand in progress**, only one player is left | The last player wins the pot (no showdown). | `PAYOUT`, then `END REASON=DISCONNECT` |
| **Hand in progress**, a player who is not on turn leaves | Nothing changes for the turn: nobody is asked to act again. | `PLAYER_LEFT` only |
| Any time, a client sends `QUIT` | Same as a disconnect, and the server closes the connection. | as above |
| Any time, a client sends a line that is too long or not valid UTF-8 | The server answers with `ERR` and closes the connection, because the next message can no longer be found. Then as a disconnect. | as above |
| Any time, a client stops reading (slow or dead) | Messages for each client wait in a queue of 256 lines. When it is full the connection is dropped, and the player is treated as disconnected. No other player is held up. | as above |

After a game ends (`END`), the game is removed from the server and its connections go back to the state after `HELLO`. They can `CREATE` or `JOIN` again on the same connection, so the next game (for example 3 players, then 4) needs no restart. A hand in which somebody disconnected always ends with `END REASON=DISCONNECT`, even if it finishes by another fold. After a normal end the reason is `NORMAL` (showdown) or `FOLDS` (everyone else folded).

Resources: when a connection ends, its socket is closed, its sender task stops, and the session is removed from the server. The server never waits for a dead client. The identity of a player is the connection, so a new connection can not take over a seat; automatic reconnection and heartbeat are out of scope.

Secrets: the deck is shuffled with `SecureRandom` on the server only. The server never sends or logs the stock, the discard pile or a seed. Fixed decks exist only in tests.

Tests: `ServerSessionTest` (`aDroppedConnectionInTheLobbyFreesTheSeat...`, `aPlayerWhoLeavesTheLobby...`, `whenThePlayerOnTurnDisconnects...`, `whenThePlayerNotOnTurnDisconnects...`, `aDisconnectDuringTheDraw...`, `quitLeavesTheGame...`), `ServerSlowClientTest` (a client that stops reading), `ServerMultiGameTest` (`aFinishedGameIsRemovedFromTheServer`, 3 then 4 players).

### 4.2 Concurrency model and transport

- **One task per connection.** The server accepts connections on a `ServerSocketChannel` and starts one virtual thread per client (`Session`). A second task per client (`Outbox`) does the writing.
- **One lock per game** (`GameTable`). A command is validated and applied, and all resulting events are built, while holding the lock of that game only. Two commands for the same game are therefore never validated against the same old state; different games never wait for each other.
- **Never write to a socket under the lock.** Events are immutable `Message` records. Under the lock they are only put into each recipient's queue (`Outbox`, 256 lines); a single writer task per connection sends them in order. A client that does not read cannot block the game: when its queue is full the connection is dropped and treated as a disconnect.
- **Connection = identity.** A session is bound to one game and one player when `WELCOME` is sent. The ids in later messages are only checked (`WRONG_IDENTITY`); they never select who acts.
- **Privacy.** `HAND` goes to its owner only; `STATUS` shows only the asker's cards; hands appear to everybody only in `SHOWDOWN`, for players who did not fold.
- **Transport: `java.nio` channels in blocking mode** (server: `ServerSocketChannel`/`SocketChannel`; client: `SocketChannel`). No `Selector` is used.
  - *Partial and merged reads, split UTF-8 characters:* `server.ChannelLines.read` (client: `ClientApp.Session.receive`) reads into a `ByteBuffer` and hands every chunk to `protocol.LineFramer`, which keeps the unfinished end of a line as bytes and decodes only complete lines (so a character cut between two reads is decoded correctly). A line longer than 200 bytes or invalid UTF-8 is a framing error: the server answers `ERR` and closes.
  - *Partial writes:* `server.Outbox.writeFully` (client: `ClientApp.Link.send`) repeats `write` until the buffer is empty.
  - *Closing:* closing a channel wakes up a thread blocked in `read` or `accept` with an exception; the session then runs the disconnect policy (4.1). A session never closes its channel before the queued lines are written (`closeAfterFlush`).

## 5. Building, running and testing

### Requirements
JDK 21 or 25, Maven 3.9+.

### Build (outside the IDE)
```
mvn clean verify
```
This runs unit and integration tests, generates the JaCoCo coverage report and builds the executable JARs.

### Executable JARs
```
poker-server/target/poker-server-1.0-SNAPSHOT-jar-with-dependencies.jar
poker-client/target/poker-client-1.0-SNAPSHOT-jar-with-dependencies.jar
```
They are built by the Maven Assembly plugin during `mvn clean verify` (the version part follows the POM version).

### Run
```
# server: default number of players per game (2-4), optional port (default 5555)
java -jar poker-server/target/poker-server-1.0-SNAPSHOT-jar-with-dependencies.jar 3 [port]

# client (one per player): optional host and port (default localhost 5555)
java -jar poker-client/target/poker-client-1.0-SNAPSHOT-jar-with-dependencies.jar [host [port]]
```
- **Default players per game:** the first server argument (2-4). It is the value used when `CREATE` does not give `PLAYERS`.
- **Changing the number for a new game:** `CREATE NAME=<name> PLAYERS=<2-4>` (in the client: `create <name> <players>`). The number is fixed once a game has started, so a 3-player game and then a 4-player game run in the same server process without a restart.
- **Client commands:** `create <name> [players]`, `join <game> <name>`, `start`, `check`, `bet`, `call`, `raise`, `fold`, `draw <card numbers 1-5>` or `draw none`, `status`, `leave`, `quit`, `help`. Server events appear on the screen at once, without pressing Enter.

### Example session

Two clients, server started with 2 default players. `>` is what the client sends, `<` what it receives (Alice's view; the HAND line is private):

```
> - - HELLO VERSION=1                       < - - OK ACTION=HELLO
> - - CREATE NAME=Alice                     < g1 p1 WELCOME GAME=g1 PLAYER=p1
                                            < g1 - PLAYER_JOINED PLAYER=p1 NAME=Alice
                                            < g1 - PLAYER_JOINED PLAYER=p2 NAME=Bob      (Bob did: g1 - JOIN NAME=Bob)
> g1 p1 START                               < g1 p1 OK ACTION=START
                                            < g1 - STARTED PLAYERS=p1:Alice,p2:Bob ANTE=1
                                            < g1 p1 HAND CARDS=AS,AH,7D,4C,2S
                                            < g1 - PHASE NAME=BET1
                                            < g1 - TURN PLAYER=p1 PHASE=BET1 TO_CALL=0
> g1 p1 BET                                 < g1 p1 OK ACTION=BET
                                            < g1 - MOVED PLAYER=p1 MOVE=BET POT=7
                                            < g1 - TURN PLAYER=p2 PHASE=BET1 TO_CALL=5
...                                         < g1 - SHOWDOWN PLAYER=p1 CARDS=... CATEGORY=...
                                            < g1 - PAYOUT WINNERS=p1:22 STACKS=p1:111,p2:89
                                            < g1 - END REASON=NORMAL
```

### Documentation and reports
```
mvn javadoc:javadoc          # generated API docs
```

## 6. Tests

| ID | Scope | Status |
|---|---|---|
| P-T1 | Deck and deal: 52 unique cards; 2, 3 and 4 players without duplicates; draw per the rules | ☑ `DealerTest`, card/deck tests |
| P-T2 | Hand evaluation: all categories, in-category comparison, kickers, ties, ace high/low, invalid straights | ☑ `HandTest` |
| P-T3 | Full hand: phases, ante, betting, end by folds or showdown, chip conservation | ☑ `GameTest`, `RoundTest`, `BettingRoundTest`, `TurnOrderTest`, `SettlementTest`, `GameStateTest` |
| P-T4 | Domain errors: out of turn/phase, bad stake, no chips, invalid or duplicate draw indices; state unchanged | ☑ `GameTest`, `RoundTest`, `GameConfigTest`, `PlayerTest` |
| P-T5 | Parser and replies: every message type, missing/invalid parameters, unknown action or ID | ☑ `MessageTest`, `RequestTest`, `ServerMessagesTest`, `LineFramerTest` |
| P-T6 | Permissions and privacy: impersonation rejected; others' cards hidden | ☑ `ServerGameTest`, `ServerSessionTest` |
| P-T7 | TCP integration: real server, at least 2 test clients | ☑ `ServerGameTest`, `ServerSessionTest`, `ClientAppTest` (real client, real server) |
| P-T8 | Consecutive games (3 then 4 players) in one server process, no leftover state | ☑ `ServerShowdownTest` (through draw and showdown), `ServerMultiGameTest` |
| P-T9 | Disconnect and cleanup: no hang, sockets and tasks closed | ☑ `ServerSessionTest`, `ServerSlowClientTest`, `OutboxTest` |
| P-T10 | Extensions: NIO split/batched messages; multi-game isolation | ☑ `ChannelLinesTest`, `OutboxTest` (partial writes), `LineFramerTest`, `ServerMultiGameTest` |

Test rules: no sockets or manual input in model tests (P-T1–P-T4); fixed deck order or seeded `Random` instead of "lucky" shuffles; network tests have timeouts and release sockets and threads even when an assertion fails.

**Coverage:** minimum 70% of lines of the assessed logic (model/rules, parser and protocol handling, validation, game control, and implemented extensions).

**Coverage exclusions:**
- `Main` classes of server and client (startup only)
- Pure output formatting
- Generated or logic-free code

## 7. Extensions

- **P6, java.nio: done.** Server and client use `ServerSocketChannel`/`SocketChannel` (blocking mode, no `Selector`). Partial reads, merged reads and split UTF-8 characters: `ChannelLines` + `LineFramer`; partial writes: `Outbox.writeFully` and `ClientApp.Link.send`. Tests: `ChannelLinesTest` (scripted byte chunks), `OutboxTest` (a channel that accepts 3 bytes per call, and one that sometimes accepts 0), `ServerSessionTest` (real TCP). Details in 4.2.
- **P7, multiple simultaneous games: done.** Every game is a separate `GameTable` with its own engine, players, deck, pot, turn and lock. `ServerMultiGameTest.twoGamesMakeProgressSideBySide...` stops one game in the middle, moves in the other and returns, and shows that a disconnect in one game leaves the other unchanged; `manyGamesAtTheSameTimeEachKeepTheirOwnState` runs 8 games at once.

## 8. Assumptions and limitations

- One game = one hand; chips reset for each new game.
- No all-in or side pots (see 3.3).
- No GUI, no database, no reconnection to an interrupted session.
- Test data (fixed decks) are available only in tests; they are not a way for a client to choose its cards or see the deck.
