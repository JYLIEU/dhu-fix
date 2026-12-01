package com.dhu.fix.modules.stub;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 可精确控制和推进的测试时钟，供实验与确定性测试使用。
 */
public final class MutableTestClock extends Clock {

    private final AtomicReference<Instant> current;

    public MutableTestClock(Instant initial) {
        this.current = new AtomicReference<>(initial);
    }

    public void advance(Duration d) {
        current.updateAndGet(t -> t.plus(d));
    }

    public void setInstant(Instant t) {
        current.set(t);
    }

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return this;
    }

    @Override
    public Instant instant() {
        return current.get();
    }
}
