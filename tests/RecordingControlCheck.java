package com.kongye.floatball;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public final class RecordingControlCheck {
    private static void require(boolean ok) {
        if (!ok) throw new AssertionError("recording control");
    }

    private static void wake(boolean stop) throws Exception {
        RecordingControl c = new RecordingControl();
        c.setPaused(true);
        require(c.takePause());
        CountDownLatch entered = new CountDownLatch(1);
        AtomicBoolean resumed = new AtomicBoolean(stop);
        Thread worker = new Thread(() -> {
            try {
                entered.countDown();
                resumed.set(c.awaitResume());
            } catch (InterruptedException e) { throw new AssertionError(e); }
        });
        worker.setDaemon(true);
        worker.start();
        require(entered.await(2, TimeUnit.SECONDS));
        long until = System.nanoTime() + 2_000_000_000L;
        while (worker.getState() != Thread.State.WAITING && System.nanoTime() < until) Thread.sleep(1);
        require(worker.getState() == Thread.State.WAITING);
        if (stop) c.requestStop(); else c.setPaused(false);
        worker.join(1500);
        require(!worker.isAlive() && resumed.get() != stop);
    }

    public static void main(String[] args) throws Exception {
        wake(false);
        wake(true);
        RecordingControl c = new RecordingControl();
        for (int i = 0; i < 100; i++) {
            c.setPaused(true);
            require(!c.canCapture() && c.discardAudio());
            c.setPaused(false);
            require(!c.canCapture() && c.discardAudio());
            require(c.takePause() && c.awaitResume() && !c.takePause());
            require(c.canCapture() && !c.discardAudio());
        }
        c.setPaused(true);
        c.requestStop();
        c.setPaused(false);
        require(c.isStopping() && !c.takePause() && !c.awaitResume());
        require(!c.canCapture() && c.discardAudio());
        RecordingControl.Timeline t = new RecordingControl.Timeline();
        t.resume(10);
        t.freeze(510);
        require(t.position(1_000_000_000L) == 500);
        t.freeze(1_000_000_000L);
        t.resume(1_000_000_100L);
        require(t.position(1_000_000_300L) == 700);
        t.freeze(1_000_000_500L);
        require(t.position(1_000_001_000L) == 900);
        System.out.println("Pause, wake, stop, rapid toggles and active timeline passed");
    }
}
