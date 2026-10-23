package game.rules;
import ch.aplu.jcardgame.Card;
import game.Game;

public class NormalRules implements GameRules {
    public boolean wizard(Card card, Game.Suit trump, Game.Rank rank) { return false; }
}
