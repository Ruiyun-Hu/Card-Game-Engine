package game.bot;
import ch.aplu.jcardgame.Card;
import game.Game;
import game.rules.GameRules;

import java.util.*;

/** Independent filtering and selection strategies, also reused by AI fallback. */
public final class HeuristicBot {
    public interface CardFilter {
        List<Card> filter(List<Card> legal, GameRules rules, Game.Suit trump, Game.Suit lead, Game.Rank rank);
    }
    public interface CardSelector {
        Card select(List<Card> candidates, List<Card> trick, GameRules rules,
                    Game.Suit trump, Game.Suit lead, Game.Rank rank);
    }
    public static final CardFilter NAIVE = (legal, rules, trump, lead, rank) -> legal;
    public static final CardFilter TRUMP_SAVING = (legal, rules, trump, lead, rank) -> {
        if (lead == null) return legal;
        List<Card> saved = legal.stream().filter(c -> c.getSuit() == lead || rules.wizard(c, trump, rank)).toList();
        return saved.isEmpty() ? legal : saved;
    };
    private static Comparator<Card> order(GameRules rules, Game.Suit trump, Game.Suit lead, Game.Rank rank) {
        return Comparator.<Card>comparingInt(c -> rules.strength(c, trump, lead, rank))
                .thenComparingInt(c -> -c.getRankId()).thenComparingInt(Card::getSuitId);
    }
    public static final CardSelector AGGRESSIVE = (cards, trick, rules, trump, lead, rank) ->
            Collections.max(cards, order(rules, trump, lead, rank));
    public static final CardSelector EFFICIENT = (cards, trick, rules, trump, lead, rank) -> {
        Comparator<Card> order = order(rules, trump, lead, rank);
        List<Card> winning = new ArrayList<>();
        if (!trick.isEmpty()) for (Card card : cards) {
            List<Card> proposed = new ArrayList<>(trick);
            proposed.add(card);
            if (rules.winner(proposed, trump, lead, rank) == proposed.size() - 1) winning.add(card);
        }
        return Collections.min(winning.isEmpty() ? cards : winning, order);
    };
    private final CardFilter filter;
    private final CardSelector selector;
    public HeuristicBot(String filter, String selection) {
        this.filter = "TRUMP_SAVING".equalsIgnoreCase(filter) ? TRUMP_SAVING : NAIVE;
        this.selector = "AGGRESSIVE".equalsIgnoreCase(selection) ? AGGRESSIVE : EFFICIENT;
    }
    public Card choose(List<Card> hand, List<Card> trick, GameRules rules,
                       Game.Suit trump, Game.Suit lead, Game.Rank rank) {
        return selector.select(filter.filter(rules.legal(hand, trump, lead, rank), rules, trump, lead, rank),
                trick, rules, trump, lead, rank);
    }
}
