package game.ai;

import ch.aplu.jcardgame.Card;
import game.Game;

import java.util.List;
import java.util.Objects;

/** Immutable snapshot of the public state and current AI player's hand. */
public record AiTurnContext(
        int round,
        List<Card> hand,
        List<Card> playedCards,
        Game.Suit trump,
        Game.Suit lead,
        Game.Rank wizardRank,
        int[] scores,
        String mode,
        List<String> playedDescriptions,
        List<String> history
) {
    public AiTurnContext {
        if (round < 1) throw new IllegalArgumentException("round must be positive");
        hand = List.copyOf(Objects.requireNonNull(hand));
        playedCards = List.copyOf(Objects.requireNonNull(playedCards));
        trump = Objects.requireNonNull(trump);
        scores = Objects.requireNonNull(scores).clone();
        mode = Objects.requireNonNull(mode);
        playedDescriptions = List.copyOf(Objects.requireNonNull(playedDescriptions));
        history = List.copyOf(Objects.requireNonNull(history));
    }

    @Override
    public int[] scores() {
        return scores.clone();
    }
}
