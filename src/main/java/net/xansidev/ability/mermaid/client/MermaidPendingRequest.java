package net.xansidev.ability.mermaid.client;

import java.util.concurrent.TimeUnit;
import net.xansidev.ability.mermaid.MermaidStylePreference;

/**
 * Tracks a single in-flight Mermaid appearance mutation request with a bounded monotonic timeout.
 * Stale replies (mismatched requestId, already-timed-out requests, or cleared state) never resolve
 * a newer request or overwrite a newer draft.
 */
public final class MermaidPendingRequest {
    public static final long DEFAULT_TIMEOUT_NANOS = TimeUnit.SECONDS.toNanos(5);

    private final long timeoutNanos;
    private int requestId;
    private int operation;
    private long deadlineNanos;
    private MermaidStylePreference submittedDraft;

    public MermaidPendingRequest() {
        this(DEFAULT_TIMEOUT_NANOS);
    }

    public MermaidPendingRequest(long timeoutNanos) {
        if (timeoutNanos <= 0L) {
            throw new IllegalArgumentException("timeoutNanos must be positive");
        }
        this.timeoutNanos = timeoutNanos;
    }

    public void begin(int requestId, int operation, MermaidStylePreference submittedDraft, long nowNanos) {
        if (requestId == 0) {
            throw new IllegalArgumentException("requestId must be non-zero");
        }
        this.requestId = requestId;
        this.operation = operation;
        this.submittedDraft = submittedDraft;
        this.deadlineNanos = nowNanos + timeoutNanos;
    }

    public boolean isPending() {
        return requestId != 0;
    }

    public int requestId() {
        return requestId;
    }

    public int operation() {
        return operation;
    }

    public long timeoutNanos() {
        return timeoutNanos;
    }

    public MermaidStylePreference submittedDraft() {
        return submittedDraft;
    }

    /**
     * Clears the pending request and returns true exactly once when its deadline has elapsed.
     */
    public boolean expireIfTimedOut(long nowNanos) {
        if (requestId == 0) {
            return false;
        }
        if (nowNanos - deadlineNanos >= 0L) {
            clear();
            return true;
        }
        return false;
    }

    /**
     * Consumes a reply if and only if it matches the currently active pending request.
     * Returns null for stale, unknown, or already-timed-out replies.
     */
    public Match consumeIfMatches(int replyRequestId) {
        if (requestId == 0 || replyRequestId != requestId) {
            return null;
        }
        Match match = new Match(requestId, operation, submittedDraft);
        clear();
        return match;
    }

    public void clear() {
        requestId = 0;
        operation = 0;
        deadlineNanos = 0L;
        submittedDraft = null;
    }

    public record Match(int requestId, int operation, MermaidStylePreference submittedDraft) {
    }
}
