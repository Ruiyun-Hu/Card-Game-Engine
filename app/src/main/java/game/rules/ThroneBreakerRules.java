package game.rules;
import ch.aplu.jcardgame.Card;
import game.Game;

import java.util.*;
public final class ThroneBreakerRules extends NormalRules {
    @Override public boolean wizard(Card card, Game.Suit trump, Game.Rank rank) {
        return rank != null && card.getRank() == rank && card.getSuit() != trump;
    }
    @Override public boolean revolution(List<Card> trick) {
        return trick.size() == 4 && trick.stream().map(Card::getSuit).distinct().count() == 4;
    }
}
