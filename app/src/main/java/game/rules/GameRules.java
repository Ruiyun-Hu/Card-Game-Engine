package game.rules;

import ch.aplu.jcardgame.Card;
import game.Game;

import java.util.*;

/** Strategy for legality and ordered trick resolution. */
public interface GameRules {
    boolean wizard(Card card, Game.Suit trump, Game.Rank rank);
    default List<Card> legal(List<Card> hand, Game.Suit trump, Game.Suit lead, Game.Rank rank) {
        if (lead == null) return new ArrayList<>(hand);
        List<Card> legal = new ArrayList<>();
        for (Card card : hand)
            if (card.getSuit() == lead || card.getSuit() == trump || wizard(card, trump, rank)) legal.add(card);
        return legal.isEmpty() ? new ArrayList<>(hand) : legal;
    }
    default boolean revolution(List<Card> trick) { return false; }
    default int strength(Card card, Game.Suit trump, Game.Suit lead, Game.Rank rank) {
        return wizard(card, trump, rank) ? 3 : card.getSuit() == trump ? 2 : card.getSuit() == lead ? 1 : 0;
    }
    default int winner(List<Card> trick, Game.Suit trump, Game.Suit lead, Game.Rank rank) {
        boolean revolution = revolution(trick);
        int winner = 0;
        for (int i = 1; i < trick.size(); i++) {
            Card candidate = trick.get(i), best = trick.get(winner);
            if (revolution) {
                if (candidate.getRankId() <= best.getRankId()) winner = i;
            } else {
                int a = strength(candidate, trump, lead, rank), b = strength(best, trump, lead, rank);
                if (a > b || (a == b && (a == 3 || candidate.getRankId() < best.getRankId()))) winner = i;
            }
        }
        return winner;
    }
}
