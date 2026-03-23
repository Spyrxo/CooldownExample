package xyz.oogway.CooldownExample.data;

import org.jetbrains.annotations.NotNull;

import java.time.Duration;

/**
 * Represents a single cooldown entry. Implementations store identifier, reason, duration, and
 * optional UI/notification behavior.
 */
public interface ICooldownData {

    @NotNull String getIdentifier();

    @NotNull String getCooldownReason();

    /**
     * Total cooldown duration (stored in nanos internally for precision).
     */
    @NotNull Duration getCooldownDuration();

    void setCooldownDuration(@NotNull Duration duration);

    long getCooldownStartTimeNanos();

    void setCooldownStartTimeNanos(long cooldownStartTimeNanos);

    boolean isDone();

    /**
     * Elapsed time since start in nanoseconds.
     */
    long getElapsedTimeNanos();


    // void cooldownUserInterfaceForObject();

}
