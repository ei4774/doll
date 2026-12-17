package dev.tiningdoll;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;

public final class DollAudioRequestQueue {
    private static final class Pending {
        private final BlockPos pos;
        private final int offset;
        private final long requestedAt;
        private boolean writing;

        private Pending(BlockPos pos, int offset, long requestedAt) {
            this.pos = pos.immutable();
            this.offset = offset;
            this.requestedAt = requestedAt;
        }
    }

    private final long retryNanos;
    private final Map<String, Pending> pending = new HashMap<>();

    public DollAudioRequestQueue(long retryNanos) {
        if (retryNanos < 0) throw new IllegalArgumentException("Negative audio request retry interval");
        this.retryNanos = retryNanos;
    }

    public synchronized boolean canRequest(String hash, long now) {
        Pending current = pending.get(hash);
        return current == null || (!current.writing && now - current.requestedAt >= retryNanos);
    }

    public synchronized boolean begin(String hash, BlockPos pos, int offset, long now) {
        if (offset < 0 || !canRequest(hash, now)) return false;
        pending.put(hash, new Pending(pos, offset, now));
        return true;
    }

    public synchronized boolean accept(String hash, BlockPos pos, int offset) {
        Pending current = pending.get(hash);
        if (current == null || current.writing || !current.pos.equals(pos)
                || (offset >= 0 && current.offset != offset)) return false;
        current.writing = true;
        return true;
    }

    public synchronized void finish(String hash) {
        // Only unanswered requests are throttled; a completed chunk can continue immediately.
        pending.remove(hash);
    }
}
