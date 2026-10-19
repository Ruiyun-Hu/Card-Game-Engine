package game;
import ch.aplu.jcardgame.Card;
public class NormalRules implements GameRules {
    public boolean wizard(Card card, Game.Suit trump, Game.Rank rank) { return false; }
}
