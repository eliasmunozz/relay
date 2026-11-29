package cl.relay.support;

import java.util.concurrent.Executor;

/**
 * The assistant's executor in tests. Each reply runs on its own thread, as in production, but the caller waits for it:
 * when the request that posted the visitor's message returns, the reply is stored. Running it inline would run it
 * inside the transaction's after-commit callback, where a new transaction would join the committed one and lose its
 * writes. Tests of the conversations side {@link #hold()} it, so the assistant does not answer behind their back.
 */
public class TestAssistantExecutor implements Executor {

    private volatile boolean held;

    /** Drops the assistant's work until {@link #release()}. */
    public void hold() {
        held = true;
    }

    public void release() {
        held = false;
    }

    @Override
    public void execute(Runnable task) {
        if (held) {
            return;
        }
        Thread thread = Thread.ofVirtual().start(task);
        try {
            thread.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
