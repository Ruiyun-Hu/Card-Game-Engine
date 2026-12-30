# Card Game Engine

A four-player Whist game built in Java 21. Play against random opponents, rule-based bots, or an optional language model. The engine checks each model suggestion against the cards in hand and the rules of the current trick. **You can play without an API key.**

[Quick start](#quick-start) · [Game modes](#game-modes) · [OpenRouter setup](#optional-openrouter-setup) · [Design](#design) · [Tests](#tests)

## My contributions

I worked on three parts of this team project:

- **Core game rules.** I implemented the logic for determining which cards a player can play and which card wins a trick under the standard rules.
- **LLM integration.** I worked on the card selection flow, from preparing the game state for OpenRouter to checking the suggested card and falling back to a local strategy when needed.
- **Project report.** I wrote sections of the team's report.

## Quick start

Install **JDK 21** and open a terminal in the repository root. The game opens a desktop window. The included Gradle wrapper downloads Gradle and dependencies on the first run, so you will need an internet connection for setup.

**Windows PowerShell**

```powershell
.\gradlew.bat :app:run
```

**macOS or Linux**

```bash
sh gradlew :app:run
```

You are **Player 0**. Wait for your turn, then **double-click a legal card**. Each player plays one card per trick. The winner earns one point and leads the next trick. The default game lasts three tricks.

If you see `[AI] MISSING_KEY` on a fresh install, keep playing. The AI seat uses a local strategy for that turn.

## Game modes

| Configuration | Rules | Opponents |
| --- | --- | --- |
| [game1.properties](app/src/main/resources/properties/game1.properties) (default) | Normal Whist with a random trump suit | One AI seat and two random players |
| [game2.properties](app/src/main/resources/properties/game2.properties) | Throne Breaker with fixed hands and hearts as trump | Two heuristic bots and one AI seat |

To try **Throne Breaker**, run this command in PowerShell. On macOS or Linux, replace `.\gradlew.bat` with `sh gradlew`.

```powershell
.\gradlew.bat :app:run --args="properties/game2.properties"
```

The first card sets the lead suit. You may play a card of that suit, a trump, or an eligible wizard. If you have none of those, you can play any card. In normal play, a trump beats the lead suit, and aces rank high.

Throne Breaker adds two rules that can change the winner of a trick.

- **Wizard.** A non-trump card of the round's wizard rank beats trump. If several wizards appear, the last one wins.
- **Revolution.** If all four suits appear, rank alone decides the trick. The last card wins a tie.

For example, in the first trick of the second configuration, sevens are wizards. With ♣K, ♣A, ♥A and ♠7 on the table, ♠7 wins. Replace ♣K with ♦K and all four suits appear. Revolution cancels the wizard advantage, so ♥A wins as the later ace.

## Optional OpenRouter setup

1. Create an [OpenRouter API key](https://openrouter.ai/keys). Set the environment variable `AI.apiKeyEnv` in the process that launches the game, using that exact spelling. In IntelliJ IDEA, add it to the run configuration for `game.Driver`.
2. Open the properties file for your chosen mode. Replace `AI.model=@preset/assignment` with a model ID available to your account unless you have a preset named `assignment`.
3. Restart the game. Look for `source=AI` in the game log to confirm that a model suggestion was accepted.

The [configuration example](app/src/main/resources/.env.example) shows the key name. The loader also reads a classpath `.env` file. Prefer the environment variable because files under `src/main/resources` can be bundled into a JAR. Keep credentials out of commits and shared builds.

With live requests enabled, OpenRouter receives the acting player's hand, legal moves, public plays, scores and rule context. Other players' hidden hands are excluded. Requests may incur charges. Set `WHIST_AI_DISABLED=true` to prevent requests even when a key is configured.

### How a bot chooses a card

All AI seats share **one advice attempt per trick**. The first eligible seat consumes it, even if the request fails. The game asks the model for a single card such as `SPADES-TEN`. It parses the reply, matches the card to the hand and checks legality before playing it.

When advice is unavailable, invalid or already used, the local bot tries every legal move against the current table. It plays the weakest card that would put it ahead. If it leads or cannot win, it spends the weakest legal card.

The game writes `Log.txt` in its working directory (`app/` with the Gradle run task). Each run replaces the previous log. For example, with diamonds as trump and ♠J on the table, the local bot might play ♠Q:

```text
[Round 1][Player 1] Plays: SPADES-QUEEN source=AI_FALLBACK
```

`AI_FALLBACK` means the local bot chose the card for an AI seat. `HEURISTIC` identifies a seat configured to use local rules from the start.

## Design

| Component | Responsibility |
| --- | --- |
| [Game](app/src/main/java/game/Game.java) | Runs turns, updates the table, scores tricks and records public history. |
| [GameRules](app/src/main/java/game/rules/GameRules.java) | Defines legal moves and resolves winners for both rule sets. |
| [HeuristicBot](app/src/main/java/game/bot/HeuristicBot.java) | Combines a card filter with a selection strategy. A bot can save trumps, play aggressively or conserve strong cards. |
| [AiBotFacade](app/src/main/java/game/ai/AiBotFacade.java) | Coordinates the request limit, validation and fallback behind a single decision method. |
| [OpenRouterClient](app/src/main/java/game/ai/OpenRouterClient.java) | Implements [LlmCardAdvisor](app/src/main/java/game/ai/LlmCardAdvisor.java) using OkHttp for HTTP and Gson for JSON. |

See the [static design model](documentation/StaticDesignModel.pdf) and [dynamic design model](documentation/DynamicDesignModel.pdf) for the team's design diagrams.

## Tests

Run the five JUnit scenarios in a desktop session with external requests disabled. They cover scoring, wizards, revolutions, heuristic choices and AI fallback.

**Windows PowerShell**

```powershell
$env:WHIST_AI_DISABLED = "true"
.\gradlew.bat :app:test
```

**macOS or Linux**

```bash
WHIST_AI_DISABLED=true sh gradlew :app:test
```

Open `app/build/reports/tests/test/index.html` for the report. In PowerShell, use `Remove-Item Env:WHIST_AI_DISABLED` to re-enable live requests in the same terminal.

## Credits

Developed by Team 06 for SWEN30006 Software Modelling and Design at the University of Melbourne. The desktop game uses JGameGrid and JCardGame.
