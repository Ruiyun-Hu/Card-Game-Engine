package game;

import ch.aplu.jcardgame.*;
import ch.aplu.jgamegrid.*;
import game.ai.EnvironmentFile;
import game.ai.OpenRouterClient;
import game.ai.LlmCardAdvisor;

import java.awt.Color;
import java.awt.Font;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

@SuppressWarnings("serial")
public class Game extends CardGame {
	
  public enum Suit
  {
    SPADES, HEARTS, DIAMONDS, CLUBS
  }

  public enum Rank
  {
    // Reverse order of rank importance (see rankGreater() below)
	// Order of cards is tied to card images
	ACE, KING, QUEEN, JACK, TEN, NINE, EIGHT, SEVEN, SIX, FIVE, FOUR, THREE, TWO
  }
  
  final String trumpImage[] = {"bigspade.gif","bigheart.gif","bigdiamond.gif","bigclub.gif"};

  static final Random random = ThreadLocalRandom.current();
  
  // return random Enum value
  public static <T extends Enum<?>> T randomEnum(Class<T> clazz){
      int x = random.nextInt(clazz.getEnumConstants().length);
      return clazz.getEnumConstants()[x];
  }
  
  // return random Card from Hand
  public static Card randomCard(Hand hand){
      int x = random.nextInt(hand.getNumberOfCards());
      return hand.get(x);
  }
 
  // return random Card from ArrayList
  public static Card randomCard(ArrayList<Card> list){
      int x = random.nextInt(list.size());
      return list.get(x);
  }
  
  public boolean rankGreater(Card card1, Card card2) {
	  return card1.getRankId() < card2.getRankId(); // Warning: Reverse rank order of cards (see comment on enum)
  }
	 
  private final String version = "1.0";
  public final int nbPlayers = 4;
  public final int nbStartCards;
  public final int numberOfRounds;
  public final int winningScore;
  private final int handWidth = 400;
  private final int trickWidth = 40;
  private final Deck deck = new Deck(Suit.values(), Rank.values(), "cover");
  private final Location[] handLocations = {
			  new Location(350, 625),
			  new Location(75, 350),
			  new Location(350, 75),
			  new Location(625, 350)
	  };
  private final Location[] scoreLocations = {
			  new Location(575, 675),
			  new Location(25, 575),
			  new Location(575, 25),
			  new Location(650, 575)
	  };
  private Actor[] scoreActors = {null, null, null, null };
  private final Location trickLocation = new Location(350, 350);
  private final Location textLocation = new Location(350, 450);
  private final int gameOverDelay;
  private final Suit configuredTrump;
  private final int configuredLeadPlayer;
  private final String dealCardsSpec;
  private final Map<Integer, Rank> wizardRanks = new HashMap<>();
  private final String[] playerTypes = new String[nbPlayers];
  private final LlmCardAdvisor openRouterClient;
  private int aiRequestedRound = -1;
  private final List<String> currentPlayedCards = new ArrayList<>();
  private Hand[] hands;
  private boolean handsInitialised;
  private boolean cardListenerInstalled;
  private Location hideLocation = new Location(-500, - 500);
  private Location trumpsActorLocation = new Location(50, 80);
  private boolean enforceRules=false;
  private final GameCallback gameCallback;
  private final boolean autoPlayer0;
  private final int simulationPeriod;
  private final int trickDelay;
  private final Location[] playerLabelLocations = {
      new Location(350, 540), new Location(165, 350),
      new Location(350, 195), new Location(525, 350)
  };
  private final Actor[] playerLabelActors = {null, null, null, null};
  private Actor wizardLabelActor;
  private final Map<Integer, Deque<String>> scriptedMoves = new HashMap<>();

  public void setStatus(String string) { setStatusText(string); }
  
private int[] scores = new int[nbPlayers];

Font bigFont = new Font("Serif", Font.BOLD, 36);

private void initScore() {
	 for (int i = 0; i < nbPlayers; i++) {
		 scores[i] = 0;
		 scoreActors[i] = new TextActor("0", Color.WHITE, bgColor, bigFont);
		 addActor(scoreActors[i], scoreLocations[i]);
	 }
  }

private void updateScore(int player) {
	removeActor(scoreActors[player]);
	scoreActors[player] = new TextActor(String.valueOf(scores[player]), Color.WHITE, bgColor, bigFont);
	addActor(scoreActors[player], scoreLocations[player]);
}

private volatile Card selected;
private volatile List<Card> humanLegal = List.of();
private final GameRules rules;
private final HeuristicBot[] bots = new HeuristicBot[4];
private final HeuristicBot fallback = new HeuristicBot("NAIVE", "EFFICIENT");
private final List<Card> trickCards = new ArrayList<>();
private final List<String> history = new ArrayList<>();
private Rank activeWizard;
private Actor trumpActor;

private void initRound() {
         boolean firstDeal = !handsInitialised;
         if (!handsInitialised) {
             hands = dealInitialHands();
             handsInitialised = true;
         }
		 // The live hands already have their views after the initial deal. Redrawing
		 // every remaining card at the start of each round makes the UI replay the
		 // full hand animation and overwhelms the configured simulation period.
		 if (firstDeal) {
			 for (int i = 0; i < nbPlayers; i++) {
			   hands[i].sort(Hand.SortType.SUITPRIORITY, true);
			 }
		 }
		 // Set up human player for interaction
		if (!cardListenerInstalled) {
		CardListener cardListener = new CardAdapter()  // Human Player plays card
			    {
			      public void leftDoubleClicked(Card card) {
                  if (!humanLegal.contains(card)) {
                      setStatus("Illegal card. Play a lead, trump or wizard card if available.");
                      return;
                  }
                  for (Hand hand : hands) hand.setTouchEnabled(false);
                  humanLegal = List.of();
                  selected = card;
              }
			    };
		 for (Hand hand : hands) { hand.addCardListener(cardListener); hand.setTouchEnabled(false); }
		 cardListenerInstalled = true;
		}
		 // graphics
		 if (!firstDeal) return;
	    RowLayout[] layouts = new RowLayout[nbPlayers];
	    for (int i = 0; i < nbPlayers; i++) {
	      layouts[i] = new RowLayout(handLocations[i], handWidth);
	      layouts[i].setRotationAngle(90 * i);
	      // layouts[i].setStepDelay(10);
	      hands[i].setView(this, layouts[i]);
		      TargetArea cardMoveTarget = new TargetArea(trickLocation);
		      // Keep the travel time short when the simulation tick is large.
		      // Otherwise the default small slide step makes a move take many
		      // simulation ticks and appear frozen.
		      cardMoveTarget.setSlideStep(Math.max(1, simulationPeriod));
		      hands[i].setTargetArea(cardMoveTarget);
		      hands[i].draw();
		    }
		    showPlayerLabels();
	    
//	    for (int i = 1; i < nbPlayers; i++)  // This code can be used to visually hide the cards in a hand (make them face down)
//	      hands[i].setVerso(true);
	    // End graphics
 }

private Hand[] dealInitialHands() {
    if (dealCardsSpec == null || dealCardsSpec.isBlank()) {
        return deck.dealingOut(nbPlayers, nbStartCards);
    }

    Hand[] dealt = new Hand[nbPlayers];
    for (int player = 0; player < nbPlayers; player++) {
        dealt[player] = new Hand(deck);
    }
    for (String playerSpec : dealCardsSpec.split(";")) {
        String[] parts = playerSpec.trim().split(":", 2);
        if (parts.length != 2) {
            throw new IllegalArgumentException("Invalid Deal.cards entry: " + playerSpec);
        }
        int player = Integer.parseInt(parts[0].trim());
        if (player < 0 || player >= nbPlayers) {
            throw new IllegalArgumentException("Deal.cards player out of range: " + player);
        }
        for (String cardCode : parts[1].split(",")) {
            String[] cardParts = cardCode.trim().split("-", 2);
            if (cardParts.length != 2) {
                throw new IllegalArgumentException("Invalid card in Deal.cards: " + cardCode);
            }
            Suit suit = Suit.valueOf(cardParts[0].trim().toUpperCase());
            Rank rank = Rank.valueOf(cardParts[1].trim().toUpperCase());
            dealt[player].insert(new Card(deck, suit, rank), false);
        }
    }
    return dealt;
}

private void showPlayerLabels() {
    for (int i = 0; i < nbPlayers; i++) {
        if (playerLabelActors[i] != null) removeActor(playerLabelActors[i]);
        playerLabelActors[i] = new TextActor("P" + i, Color.WHITE, bgColor,
                new Font("SansSerif", Font.BOLD, 20));
        addActor(playerLabelActors[i], playerLabelLocations[i]);
    }
}

private void updateWizardLabel(int round) {
    if (wizardLabelActor != null) {
        removeActor(wizardLabelActor);
        wizardLabelActor = null;
    }
    Rank wizardRank = wizardRanks.get(round);
    if (!(rules instanceof ThroneBreakerRules) || wizardRank == null) return;
    wizardLabelActor = new TextActor("WIZARD: " + wizardRank,
            Color.WHITE, bgColor, new Font("SansSerif", Font.BOLD, 18));
    addActor(wizardLabelActor, new Location(530, 80));
}

private void loadScriptedMoves(Properties properties) {
    for (int i = 0; i < nbPlayers; i++) {
        String moves = properties.getProperty("Player" + i + ".moves");
        if (moves != null && !moves.isBlank()) {
            scriptedMoves.put(i, new ArrayDeque<>(Arrays.asList(moves.split(","))));
        }
    }
}

private Card nextScriptedCard(int player, Hand hand) {
    Deque<String> queue = scriptedMoves.get(player);
    if (queue == null || queue.isEmpty()) {
        return null;
    }
    String code = queue.pollFirst();
    return findCardByCode(hand, code);
}

private static Card findCardByCode(Hand hand, String code) {
    if (code == null) return null; String[] parts = code.trim().split("-"); if (parts.length != 2) return null;
    for (Card card : hand.getCardList()) {
        if (card.getSuit().toString().equalsIgnoreCase(parts[0]) && card.getRank().toString().equalsIgnoreCase(parts[1])) {
            return card;
        }
    }
    return null;
}

private boolean isAiPlayer(int player) {
    return "AI".equalsIgnoreCase(playerTypes[player]);
}

private Card chooseAiCard(int player, int round, Hand hand, Suit trump, Suit lead) {
    if (aiRequestedRound == round) return null;
    aiRequestedRound = round; // Shared game budget: even failed attempts consume this round's request.
    Optional<String> suggestion = openRouterClient.suggestCard(
            hand.getCardList().stream().map(Card::toString).toList(), trump.name(),
            lead == null ? null : lead.name(), new ArrayList<>(currentPlayedCards), scores.clone(),
            rules instanceof ThroneBreakerRules ? "THRONE_BREAKER" : "NORMAL",
            activeWizard == null ? null : activeWizard.name(),
            legalCards(hand, trump, lead).stream().map(Card::toString).toList(),
            new ArrayList<>(history));
    Card proposed = suggestion.isEmpty() ? null : findCardByCode(hand, suggestion.get());
    return proposed != null && legalCards(hand, trump, lead).contains(proposed) ? proposed : null;
}

private List<Card> legalCards(Hand hand, Suit trump, Suit lead) {
    return rules.legal(hand.getCardList(), trump, lead, activeWizard);
}

private Optional<Integer> playRound(int round, Suit trump, int leadPlayer) {
    if (trumpActor != null) removeActor(trumpActor);
    trumpActor = new Actor("sprites/" + trumpImage[trump.ordinal()]);
    addActor(trumpActor, trumpsActorLocation);
    activeWizard = rules instanceof ThroneBreakerRules
            ? wizardRanks.computeIfAbsent(round, key -> randomEnum(Rank.class)) : null;
    updateWizardLabel(round);
    gameCallback.roundStarted(round, trump);
    if (activeWizard != null) gameCallback.writeString("[Round " + round + "] WizardRank: " + activeWizard);
    currentPlayedCards.clear();
    trickCards.clear();
    Hand trick = new Hand(deck);
    Suit lead = null;
    for (int turn = 0; turn < nbPlayers; turn++) {
        int player = (leadPlayer + turn) % nbPlayers;
        Hand hand = hands[player];
        if (hand.isEmpty()) throw new IllegalStateException("Not enough cards for NumberOfRounds");
        String source = "RANDOM";
        Card choice = nextScriptedCard(player, hand);
        // Scripted replay is authoritative for the supplied deterministic marking scenarios.
        if (choice == null) {
            if (isAiPlayer(player)) {
                setStatus("Player " + player + " requesting AI advice...");
                choice = chooseAiCard(player, round, hand, trump, lead);
                source = choice == null ? "AI_FALLBACK" : "AI";
                if (choice == null) choice = fallback.choose(hand.getCardList(), trickCards, rules, trump, lead, activeWizard);
            } else if ("HEURISTIC".equalsIgnoreCase(playerTypes[player])) {
                source = "HEURISTIC";
                choice = bots[player].choose(hand.getCardList(), trickCards, rules, trump, lead, activeWizard);
            } else if ("HUMAN".equalsIgnoreCase(playerTypes[player]) && !(player == 0 && autoPlayer0)) {
                source = "HUMAN";
                selected = null;
                humanLegal = List.copyOf(legalCards(hand, trump, lead));
                hand.setTouchEnabled(true);
                setStatus("Player " + player + ": double-click a legal card.");
                while (selected == null) delay(30);
                choice = selected;
            } else {
                delay(simulationPeriod);
                List<Card> legal = legalCards(hand, trump, lead);
                choice = legal.get(random.nextInt(legal.size()));
            }
        }
        gameCallback.cardPlayed(round, player, choice, source);
        if (lead == null) lead = (Suit) choice.getSuit();
        trickCards.add(choice);
        currentPlayedCards.add("P" + player + ":" + choice);
        trick.setView(this, new RowLayout(trickLocation, (trick.getNumberOfCards() + 2) * trickWidth));
        trick.draw();
        choice.setVerso(false);
        choice.transfer(trick, true);
    }
    int winner = (leadPlayer + rules.winner(trickCards, trump, lead, activeWizard)) % nbPlayers;
    boolean revolution = rules.revolution(trickCards);
    gameCallback.writeString("[Round " + round + "] Winner: Player " + winner + (revolution ? " Revolution" : ""));
    scores[winner]++;
    updateScore(winner);
    gameCallback.roundScores(round, scores);
    history.add("Round " + round + ": " + String.join(",", currentPlayedCards));
    setStatus("Player " + winner + " wins trick" + (revolution ? " (Revolution)." : "."));
    delay(trickDelay);
    trick.setView(this, new RowLayout(hideLocation, 0));
    trick.draw();
    return Optional.of(winner);
}
  public Game(GameCallback gameCallback, Properties properties)
  {
    super(700, 700, 30);
    this.gameCallback = gameCallback;
    String mode = properties.getProperty("Mode", "NORMAL");
    this.rules = "THRONE_BREAKER".equalsIgnoreCase(mode) ? new ThroneBreakerRules() : new NormalRules();
    for (int i = 0; i < nbPlayers; i++) {
        bots[i] = new HeuristicBot(properties.getProperty("Player" + i + ".filter", "NAIVE"),
                properties.getProperty("Player" + i + ".selection", "EFFICIENT"));
    }
    this.nbStartCards = Integer.parseInt(properties.getProperty("StartCards", "13"));
    this.numberOfRounds = Integer.parseInt(properties.getProperty("NumberOfRounds", "3"));
    this.winningScore = Integer.parseInt(properties.getProperty("WinningScore", "24"));
    this.autoPlayer0 = Boolean.parseBoolean(properties.getProperty("Player0.isAuto", "false"));
    for (int player = 0; player < nbPlayers; player++) {
        playerTypes[player] = properties.getProperty("Player" + player + ".type", "RANDOM");
    }

    String apiKey = EnvironmentFile.get("AI.apiKeyEnv");
    String model = properties.getProperty("AI.model", "@preset/assignment");
    int aiTimeout = Integer.parseInt(properties.getProperty("AI.timeoutMs", "120000"));
    this.openRouterClient = new OpenRouterClient(apiKey, model, aiTimeout);
    this.simulationPeriod = resolvePositivePeriod(properties, "Simulation.period", 300);
    this.trickDelay = resolveNonNegativePeriod(properties, "Trick.delay", 600);
    this.gameOverDelay = resolveNonNegativePeriod(properties, "GameOver.delay", 1000);
    this.configuredTrump = resolveTrump(properties);
    this.configuredLeadPlayer = resolveLeadPlayer(properties);
    this.dealCardsSpec = properties.getProperty("Deal.cards");
    for (int round = 1; round <= numberOfRounds; round++) {
        String wizardRank = properties.getProperty("WizardRank.round" + round);
        if (wizardRank != null && !wizardRank.isBlank()) {
            wizardRanks.put(round, Rank.valueOf(wizardRank.trim().toUpperCase()));
        }
    }
    setSimulationPeriod(simulationPeriod);
    loadScriptedMoves(properties);
    setTitle("Whist (V" + version + ") Constructed for UofM SWEN30006 with JGameGrid (www.aplu.ch)");
    setStatusText("Initializing...");
    initScore();
  }

  private static Suit resolveTrump(Properties properties) {
    String trump = properties.getProperty("Trump");
    return trump == null || trump.isBlank() ? null : Suit.valueOf(trump.trim().toUpperCase());
  }

  private static int resolveLeadPlayer(Properties properties) {
    String lead = properties.getProperty("Deal.leadPlayer");
    if (lead == null || lead.isBlank()) return -1;
    int player = Integer.parseInt(lead.trim());
    if (player < 0 || player >= 4) throw new IllegalArgumentException("Deal.leadPlayer must be 0-3");
    return player;
  }

  private static int resolvePositivePeriod(Properties properties, String key, int defaultValue) {
    int value = Integer.parseInt(properties.getProperty(key, String.valueOf(defaultValue)).trim());
    if (value <= 0) throw new IllegalArgumentException(key + " must be positive");
    return value;
  }

  private static int resolveNonNegativePeriod(Properties properties, String key, int defaultValue) {
    int value = Integer.parseInt(properties.getProperty(key, String.valueOf(defaultValue)).trim());
    if (value < 0) throw new IllegalArgumentException(key + " must not be negative");
    return value;
  }

  public String runApp() {
    initRound();
    Suit trump = configuredTrump == null ? randomEnum(Suit.class) : configuredTrump;
    int leadPlayer = configuredLeadPlayer < 0 ? random.nextInt(nbPlayers) : configuredLeadPlayer;
    Optional<Integer> winner = Optional.empty();
    for (int round = 1; round <= numberOfRounds; round++) {
      winner = playRound(round, trump, leadPlayer);
      leadPlayer = winner.get();
      if (round < numberOfRounds) initRound();
    }
    delay(gameOverDelay);
    addActor(new Actor("sprites/gameover.gif"), textLocation);
    int maximum = Arrays.stream(scores).max().orElse(0);
    StringJoiner winners = new StringJoiner(",");
    for (int player = 0; player < nbPlayers; player++) if (scores[player] == maximum) winners.add(String.valueOf(player));
    String result = "GameOver Winner: Player " + winners;
    setStatusText(result);
    gameCallback.endOfGame(result);
    refresh();
    return gameCallback.getAllLog();
  }

}
