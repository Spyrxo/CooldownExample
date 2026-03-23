package xyz.oogway.CooldownExample;

import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import org.bukkit.entity.Entity;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import xyz.oogway.CooldownExample.data.CooldownDataImpl;

import java.time.Duration;

@Builder(access = AccessLevel.PUBLIC)
@Getter
public class CooldownContext {

    @NotNull private final String cooldownIdentifier;

    @NotNull private final String cooldownReason;

    @Builder.Default @NotNull private String cooldownType = "default";

    @Builder.Default @NotNull private Duration cooldownDuration = Duration.ofMillis(1000L);

    @Builder.Default private boolean showCooldownDisplayElements = false;

    @ApiStatus.Internal
    private CooldownContext(@NotNull final String cooldownIdentifier,
                            @NotNull final String cooldownReason,
                            @NotNull final String cooldownType) {

        this.cooldownIdentifier = cooldownIdentifier;
        this.cooldownReason = cooldownReason;
        this.cooldownType = cooldownType;
    }

    @NotNull public static CooldownContextBuilder of(@NotNull final String cooldownIdentifier,
                                                     @NotNull final String cooldownReason) {

        return CooldownContext.builder()
                .cooldownIdentifier(cooldownIdentifier)
                .cooldownReason(cooldownReason);
    }

    @NotNull public static CooldownContextBuilder of(@NotNull final Entity cooldownIdentifier,
                                                     @NotNull final String cooldownReason) {

        return CooldownContext.builder()
                .cooldownIdentifier(cooldownIdentifier.getUniqueId().toString())
                .cooldownReason(cooldownReason);
    }

    @NotNull public CooldownDataImpl toCooldownData() {
        return new CooldownDataImpl(cooldownIdentifier, cooldownReason, cooldownDuration);
    }
}
