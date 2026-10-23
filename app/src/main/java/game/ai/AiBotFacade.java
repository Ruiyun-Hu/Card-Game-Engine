package game.ai;

import ch.aplu.jcardgame.Card;
import game.rules.GameRules;
import game.bot.HeuristicBot;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * GoF Facade for the AI decision subsystem. The game asks for a card once;
 * this class coordinates LLM advice, legality checks and heuristic fallback.
 */
public final class AiBotFacade {
    private final LlmCardAdvisor advisor;
    private final GameRules rules;
    private final HeuristicBot fallback;

    // The assignment allows one LLM request per round, shared by all AI players.
    // A failed or invalid request also consumes the round's request allowance.
    private int lastRequestedRound = -1;

    public AiBotFacade(LlmCardAdvisor advisor, GameRules rules, HeuristicBot fallback) {
        this.advisor = Objects.requireNonNull(advisor);
        this.rules = Objects.requireNonNull(rules);
        this.fallback = Objects.requireNonNull(fallback);
    }

    public AiDecision chooseCard(AiTurnContext turn) {
        Objects.requireNonNull(turn);
        List<Card> legal = rules.legal(turn.hand(), turn.trump(), turn.lead(), turn.wizardRank());
        if (legal.isEmpty()) {
            throw new IllegalStateException("AI player has no legal cards");
        }

        // Preserve the teammate implementation's round-wide request limit.
        if (lastRequestedRound != turn.round()) {
            lastRequestedRound = turn.round();
            try {
                Optional<String> suggestion = advisor.suggestCard(
                        turn.hand().stream().map(Card::toString).toList(),
                        turn.trump().name(),
                        turn.lead() == null ? null : turn.lead().name(),
                        turn.playedDescriptions(),
                        turn.scores(),
                        turn.mode(),
                        turn.wizardRank() == null ? null : turn.wizardRank().name(),
                        legal.stream().map(Card::toString).toList(),
                        turn.history());

                if (suggestion != null && suggestion.isPresent()) {
                    Card proposed = findCard(turn.hand(), suggestion.get());
                    if (proposed != null && legal.contains(proposed)) {
                        return new AiDecision(proposed, "AI");
                    }
                }
            } catch (RuntimeException ignored) {
                // A failed advisor cannot prevent the game from continuing.
                // Avoid logging exception text that may contain provider data.
            }
        }

        Card card = fallback.choose(turn.hand(), turn.playedCards(), rules,
                turn.trump(), turn.lead(), turn.wizardRank());
        if (card == null || !legal.contains(card)) {
            throw new IllegalStateException("Heuristic fallback selected an illegal card");
        }
        return new AiDecision(card, "AI_FALLBACK");
    }

    private static Card findCard(List<Card> hand, String code) {
        if (code == null) return null;
        String[] parts = code.trim().split("-", -1);
        if (parts.length != 2) return null;
        for (Card card : hand) {
            if (card.getSuit().toString().equalsIgnoreCase(parts[0].trim())
                    && card.getRank().toString().equalsIgnoreCase(parts[1].trim())) {
                return card;
            }
        }
        return null;
    }
}
