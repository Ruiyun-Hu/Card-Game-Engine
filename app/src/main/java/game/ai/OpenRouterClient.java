package game.ai;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Calls OpenRouter for an AI suggestion; the game validates and selects the card. */
public final class OpenRouterClient implements LlmCardAdvisor {
    private static final String API_URL = "https://openrouter.ai/api/v1/chat/completions";
    private static final MediaType JSON = MediaType.parse("application/json");
    private static final Pattern CARD_PATTERN = Pattern.compile(
            "\\b(SPADES|HEARTS|DIAMONDS|CLUBS)-"
                    + "(ACE|KING|QUEEN|JACK|TEN|NINE|EIGHT|SEVEN|SIX|FIVE|FOUR|THREE|TWO)\\b",
            Pattern.CASE_INSENSITIVE);

    private final String apiKey;
    private final String model;
    private final OkHttpClient client;
    private volatile String lastStatus = "NOT_REQUESTED";

    /** Safe diagnostics: never includes credentials, request bodies, or provider response text. */
    public String getLastStatus() { return lastStatus; }

    private Optional<String> unavailable(String status) {
        lastStatus = status;
        System.err.println("[AI] " + status + "; using heuristic fallback.");
        return Optional.empty();
    }

    public OpenRouterClient(String apiKey, String model, int timeoutMs) {
        this.apiKey = apiKey;
        this.model = model;
        this.client = new OkHttpClient.Builder()
                .callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .build();
    }

    public Optional<String> suggestCard(List<String> hand, String trump, String lead,
                                        List<String> played, int[] scores) {
        return suggestCard(hand, trump, lead, played, scores, "NORMAL", null, hand, List.of());
    }

    public Optional<String> suggestCard(List<String> hand, String trump, String lead,
            List<String> played, int[] scores, String mode, String wizardRank,
            List<String> legal, List<String> history) {
        if (Boolean.parseBoolean(System.getenv("WHIST_AI_DISABLED"))) return unavailable("DISABLED");
        if (apiKey == null || apiKey.isBlank()) return unavailable("MISSING_KEY");
        try {
            JsonObject body = new JsonObject();
            body.addProperty("model", model);
            body.addProperty("temperature", 0.0);
            // Reasoning models count hidden thinking against this budget. A very small
            // budget can finish with content=null before the model emits the card.
            body.addProperty("max_tokens", 1024);
            JsonArray messages = new JsonArray();
            JsonObject system = new JsonObject();
            system.addProperty("role", "system");
            system.addProperty("content", "Choose one card from the supplied Whist hand. "
                    + "Do not explain your choice. Reply with only SUIT-RANK.");
            messages.add(system);
            JsonObject user = new JsonObject();
            user.addProperty("role", "user");
            user.addProperty("content", "mode=" + mode + ";trump=" + trump + ";lead=" + lead + ";wizardRank=" + wizardRank
                    + ";hand=" + hand + ";legal=" + legal + ";currentTrick=" + played
                    + ";history=" + history + ";scores=" + java.util.Arrays.toString(scores)
                    + ". Choose only from legal. Ranks descend A,K,Q,J,10,9,8,7,6,5,4,3,2. Trump beats lead; lead beats other suits."
                    + " In THRONE_BREAKER only, non-trump wizard-rank cards beat trump; last wizard wins."
                    + " In THRONE_BREAKER only, four suits in a completed trick cancel all effects: highest rank wins, last on ties."
                    + " Prefer the weakest card that beats the current trick; if none wins, discard the weakest legal card."
                    + " When leading, prefer the weakest card. Conserve stronger cards using the public history."
                    + " Card strength: wizard > trump > lead > other, then rank; equal strength ties prefer the earlier suit in SPADES,HEARTS,DIAMONDS,CLUBS.");
            messages.add(user);
            body.add("messages", messages);

            Request request = new Request.Builder()
                    .url(API_URL)
                    .addHeader("Authorization", "Bearer " + apiKey)
                    .addHeader("Content-Type", "application/json")
                    .post(RequestBody.create(body.toString(), JSON))
                    .build();
            try (Response response = client.newCall(request).execute()) {
                if (!response.isSuccessful()) {
                    String error = response.body() == null ? "" : response.body().string();
                    // Inspect locally, but never log provider text (which may contain request data).
                    boolean policyBlocked = error.contains("ZDR violation")
                            || error.contains("guardrail restrictions and data policy");
                    return unavailable("HTTP_" + response.code() + (policyBlocked ? "_ACCOUNT_DATA_POLICY" : ""));
                }
                if (response.body() == null) return unavailable("EMPTY_BODY");
                Optional<String> suggestion = parseSuggestedCard(response.body().string());
                if (suggestion.isEmpty()) return unavailable("NO_CARD_IN_RESPONSE");
                if (!legal.contains(suggestion.get()) || !hand.contains(suggestion.get()))
                    return unavailable("ILLEGAL_SUGGESTION");
                lastStatus = "SUCCESS";
                return suggestion;
            }
        } catch (Exception exception) {
            return unavailable("REQUEST_FAILED_" + exception.getClass().getSimpleName());
        }
    }

    /** Extracts a card without assuming that every provider returns the same content shape. */
    static Optional<String> parseSuggestedCard(String responseBody) {
        if (responseBody == null || responseBody.isBlank()) return Optional.empty();

        try {
            JsonElement rootElement = JsonParser.parseString(responseBody);
            if (!rootElement.isJsonObject()) return Optional.empty();

            JsonArray choices = arrayMember(rootElement.getAsJsonObject(), "choices");
            if (choices == null || choices.isEmpty() || !choices.get(0).isJsonObject()) {
                return Optional.empty();
            }

            JsonObject message = objectMember(choices.get(0).getAsJsonObject(), "message");
            if (message == null) return Optional.empty();

            String content = contentText(message.get("content"));
            Matcher matcher = CARD_PATTERN.matcher(content);
            return matcher.find()
                    ? Optional.of(matcher.group().toUpperCase())
                    : Optional.empty();
        } catch (RuntimeException ignored) {
            return Optional.empty();
        }
    }

    private static JsonArray arrayMember(JsonObject object, String name) {
        JsonElement value = object.get(name);
        return value != null && value.isJsonArray() ? value.getAsJsonArray() : null;
    }

    private static JsonObject objectMember(JsonObject object, String name) {
        JsonElement value = object.get(name);
        return value != null && value.isJsonObject() ? value.getAsJsonObject() : null;
    }

    private static String contentText(JsonElement content) {
        if (content == null || content.isJsonNull()) return "";
        if (content.isJsonPrimitive() && content.getAsJsonPrimitive().isString()) {
            return content.getAsString();
        }
        if (!content.isJsonArray()) return "";

        StringBuilder text = new StringBuilder();
        for (JsonElement part : content.getAsJsonArray()) {
            if (!part.isJsonObject()) continue;
            JsonElement partText = part.getAsJsonObject().get("text");
            if (partText != null && partText.isJsonPrimitive()
                    && partText.getAsJsonPrimitive().isString()) {
                text.append(partText.getAsString()).append(' ');
            }
        }
        return text.toString();
    }
}
