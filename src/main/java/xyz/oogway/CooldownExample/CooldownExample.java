package xyz.oogway.CooldownExample;

import org.bukkit.entity.Entity;
import org.jetbrains.annotations.NotNull;

import java.time.Duration;

public class CooldownExample {

    /*
     * who knows the ways of the universe? accident? or destiny? that is the secret
     */

    public static void obtainTheDragonScroll() {

        final CooldownManager cooldownManager = new CooldownManager();

        cooldownManager.isOnCooldown(
                CooldownContext.of("masterOogway", "mmmm-monkey")
                        .cooldownDuration(Duration.ofMillis(5000L)).showCooldownDisplayElements(true).build());
    }

    public static void obtainTheNoodles(@NotNull final Entity idkSomeRandomDood) {

        final CooldownManager cooldownManager = new CooldownManager();

        cooldownManager.setCooldown(
                CooldownContext.of(idkSomeRandomDood, "mrPeng-noodles")
                        .cooldownDuration(Duration.ofMillis(10_000L)).build());
    }
}
