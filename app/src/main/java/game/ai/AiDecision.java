package game.ai;

import ch.aplu.jcardgame.Card;

import java.util.Objects;

/** Chosen card and its source, formatted for the existing game log. */
public record AiDecision(Card card, String source) {
    public AiDecision {
        Objects.requireNonNull(card);
        if (!"AI".equals(source) && !"AI_FALLBACK".equals(source)) {
            throw new IllegalArgumentException("Unexpected AI decision source: " + source);
        }
    }
}
