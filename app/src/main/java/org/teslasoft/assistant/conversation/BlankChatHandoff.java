package org.teslasoft.assistant.conversation;

import java.util.ArrayDeque;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;

/**
 * Only for new, unlisted blank chats. The capture worker already owns the
 * storage monitor and can initialize a fresh UUID between records. Never
 * delegate a first send, saved-chat change, restore or arbitrary UI work.
 */
public final class BlankChatHandoff<T> {
    private final Object storage;
    private final ArrayDeque<FutureTask<T>> blanks = new ArrayDeque<>();
    private volatile boolean capturing;

    public BlankChatHandoff(Object storage) {
        this.storage = storage;
    }

    FutureTask<T> submit(Callable<T> initialize) {
        FutureTask<T> blank = new FutureTask<>(initialize);
        synchronized (blanks) {
            if (capturing && !Thread.holdsLock(storage)) {
                blanks.addLast(blank);
                return blank;
            }
        }
        // Never take storage or wait for completion while holding the queue.
        synchronized (storage) {
            blank.run();
        }
        return blank;
    }

    public <R> R capture(Callable<R> write) throws Exception {
        synchronized (storage) {
            if (capturing) return write.call(); // Reentrant call on this thread.
            capturing = true;
            try {
                return write.call();
            } finally {
                synchronized (blanks) {
                    capturing = false;
                }
                // Close admission before draining, including on early failure.
                while (runOne()) { }
            }
        }
    }

    public void checkpoint() {
        if (capturing && Thread.holdsLock(storage)) runOne();
    }

    private boolean runOne() {
        FutureTask<T> blank;
        synchronized (blanks) {
            blank = blanks.pollFirst();
        }
        if (blank == null) return false;
        blank.run(); // Initialization errors belong to the requesting caller.
        return true;
    }
}
