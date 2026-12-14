package com.carddemo.common;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.util.Objects;

/**
 * Port of {@code COBSWAIT.cbl} and {@code MVSWAIT.asm}.
 * <p>
 * In CardDemo JCL, {@code COBSWAIT} reads an 8-character numeric parameter from
 * {@code SYSIN} specifying the wait interval in centiseconds (1/100th of a second)
 * and delegates to {@code MVSWAIT}. This implementation injects {@link Sleeper} and
 * {@link Clock} abstractions so tests verify wait behavior deterministically without
 * sleeping in real time.
 */
@Component
public class WaitUtility {

    @FunctionalInterface
    public interface Sleeper {
        void sleep(Duration duration) throws InterruptedException;
    }

    public static final Sleeper THREAD_SLEEPER = duration -> Thread.sleep(duration.toMillis());
    public static final Sleeper NOOP_SLEEPER = duration -> {
    };

    private final Clock clock;
    private final Sleeper sleeper;

    @Autowired
    public WaitUtility(CardDemoClock cardDemoClock) {
        this(cardDemoClock.clock(), THREAD_SLEEPER);
    }

    public WaitUtility(Clock clock, Sleeper sleeper) {
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.sleeper = Objects.requireNonNull(sleeper, "sleeper must not be null");
    }

    public static WaitUtility noOp(Clock clock) {
        return new WaitUtility(clock, NOOP_SLEEPER);
    }

    /**
     * Port of {@code COBSWAIT.cbl}: parses {@code PARM-VALUE PIC X(8)} (centiseconds)
     * and waits for the corresponding duration.
     *
     * @param parmValue numeric string in centiseconds (leading/trailing spaces allowed)
     * @return the {@link Duration} waited
     */
    public Duration waitFromParm(String parmValue) {
        if (parmValue == null || parmValue.isBlank()) {
            throw new IllegalArgumentException("Wait parameter must be a non-blank numeric centisecond value");
        }
        String trimmed = parmValue.trim();
        long centiseconds;
        try {
            centiseconds = Long.parseLong(trimmed);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Invalid centisecond wait parameter: '" + parmValue + "'", ex);
        }
        return waitCentiseconds(centiseconds);
    }

    /**
     * Port of {@code MVSWAIT.asm}: waits for {@code centiseconds * 10} milliseconds.
     *
     * @param centiseconds wait time in centiseconds (1/100 s); must be &gt;= 0
     * @return the {@link Duration} waited
     */
    public Duration waitCentiseconds(long centiseconds) {
        if (centiseconds < 0) {
            throw new IllegalArgumentException("Wait centiseconds must be non-negative: " + centiseconds);
        }
        Duration duration = Duration.ofMillis(Math.multiplyExact(centiseconds, 10L));
        return waitDuration(duration);
    }

    public Duration waitDuration(Duration duration) {
        Objects.requireNonNull(duration, "duration must not be null");
        if (duration.isNegative()) {
            throw new IllegalArgumentException("Wait duration must be non-negative: " + duration);
        }
        if (duration.isZero()) {
            return Duration.ZERO;
        }
        try {
            sleeper.sleep(duration);
            return duration;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Wait interrupted after request for " + duration, ex);
        }
    }

    public Clock getClock() {
        return clock;
    }
}
