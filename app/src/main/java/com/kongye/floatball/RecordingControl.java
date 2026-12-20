package com.kongye.floatball;

/** UI requests are non-blocking. Only the recording worker touches capture devices. */
final class RecordingControl {
    private volatile boolean paused, stopping;
    private boolean pausePending;

    boolean isPaused() { return paused; }
    boolean isStopping() { return stopping; }
    synchronized boolean canCapture() { return !stopping && !paused && !pausePending; }
    synchronized boolean discardAudio() { return paused || pausePending; }

    synchronized void setPaused(boolean value) {
        if (stopping || paused == value) return;
        paused = value;
        // Even a rapid pause/resume must discard the old input buffers.
        if (value) pausePending = true;
        notifyAll();
    }

    synchronized void requestStop() {
        stopping = true;
        notifyAll();
    }

    synchronized boolean takePause() {
        if (stopping || !pausePending) return false;
        pausePending = false;
        return true;
    }

    /** Called after the projection surface and audio inputs have stopped. */
    synchronized boolean awaitResume() throws InterruptedException {
        while (paused && !stopping) wait();
        pausePending = false;
        return !stopping;
    }

    synchronized void waitForWork(long millis) throws InterruptedException {
        if (!stopping && !pausePending) wait(Math.max(1L, millis));
    }

    static final class Timeline {
        private long since, elapsed;
        private boolean active;

        void resume(long nowUs) {
            if (active) return;
            since = nowUs;
            active = true;
        }
        long position(long nowUs) {
            return active ? elapsed + Math.max(0, nowUs - since) : elapsed;
        }
        void freeze(long nowUs) {
            elapsed = position(nowUs);
            active = false;
        }
    }
}
