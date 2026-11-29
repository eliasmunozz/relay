package cl.relay.support;

import cl.relay.ai.AiClient;
import cl.relay.ai.AiRequest;
import cl.relay.ai.AiResult;
import cl.relay.ai.AiUnavailableException;
import cl.relay.ai.AiUnavailableException.Reason;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/**
 * Stands in for the Claude API in every test context: answers with what a test queued (or "ok"), and keeps what was
 * sent. The context is shared, so tests that use it call {@link #reset()} first.
 */
public class FakeAiClient implements AiClient {

    public record Sent(String model, AiRequest request) {}

    private final Queue<Function<AiRequest, AiResult>> answers = new ConcurrentLinkedQueue<>();
    private final List<Sent> sent = new CopyOnWriteArrayList<>();
    private volatile boolean configured = true;

    public void reset() {
        answers.clear();
        sent.clear();
        configured = true;
    }

    public void setConfigured(boolean configured) {
        this.configured = configured;
    }

    public void answerText(String text) {
        answers.add(request -> new AiResult(text, null, "fake-model", 100, 20, "end_turn"));
    }

    public void answerTool(String name, Map<String, Object> input) {
        answers.add(request -> new AiResult("", new AiResult.ToolCall(name, input), "fake-model", 100, 20, "tool_use"));
    }

    public void fail() {
        answers.add(request -> {
            throw new AiUnavailableException(Reason.API_ERROR, "fake failure");
        });
    }

    public List<Sent> sent() {
        return List.copyOf(sent);
    }

    @Override
    public boolean configured() {
        return configured;
    }

    @Override
    public AiResult send(String model, AiRequest request) {
        sent.add(new Sent(model, request));
        Function<AiRequest, AiResult> answer = answers.poll();
        return answer != null ? answer.apply(request) : new AiResult("ok", null, "fake-model", 10, 5, "end_turn");
    }
}
