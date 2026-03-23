package xyz.oogway.CooldownExample.data;

import lombok.Getter;
import lombok.Setter;
import org.jetbrains.annotations.NotNull;

import java.time.Duration;

@Getter
public class CooldownDataImpl implements ICooldownData {

    @NotNull
    private final String identifier;

    @NotNull private final String cooldownReason;

    //private final Consumer<ICooldownData> displayUserInterfaceCallback;

    private long cooldownDuration;

    @Setter private long cooldownStartTimeNanos;

    public CooldownDataImpl(@NotNull String cooldownIdentifier,
                                @NotNull String cooldownReason,
                                @NotNull Duration cooldownDuration) {

        this.identifier = cooldownIdentifier;
        this.cooldownReason = cooldownReason;
        this.cooldownDuration = cooldownDuration.toNanos();
        this.cooldownStartTimeNanos = System.nanoTime();
        // this.displayUserInterfaceCallback = displayCallback != null ? displayCallback : cL -> {};
    }

    @Override
    @NotNull public Duration getCooldownDuration() {
        return Duration.ofNanos(cooldownDuration);
    }

    @Override
    public void setCooldownDuration(@NotNull Duration duration) {
        this.cooldownDuration = duration.toNanos();
    }

    @Override
    public boolean isDone() {
        return this.getElapsedTimeNanos() >= cooldownDuration;
    }

    @Override
    public long getElapsedTimeNanos() {
        return System.nanoTime() - cooldownStartTimeNanos;
    }
}
