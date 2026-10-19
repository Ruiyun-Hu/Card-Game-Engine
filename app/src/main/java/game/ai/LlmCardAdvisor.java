package game.ai;
import java.util.*;

/** Application-facing port; implementations adapt external LLM protocols. */
public interface LlmCardAdvisor {
    Optional<String> suggestCard(List<String> hand, String trump, String lead,
            List<String> played, int[] scores, String mode, String wizardRank,
            List<String> legal, List<String> history);
}
