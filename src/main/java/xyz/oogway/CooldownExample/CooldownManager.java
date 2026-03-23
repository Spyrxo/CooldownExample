package xyz.oogway.CooldownExample;

import lombok.NoArgsConstructor;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import xyz.oogway.CooldownExample.data.CooldownDataImpl;
import xyz.oogway.CooldownExample.data.ICooldownData;

import java.time.Duration;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Central registry for active cooldowns, grouped by a string identifier (e.g. a UUID string) and
 * further partitioned by string category key.
 *
 * <h2>Concepts</h2>
 * <ul>
 *   <li><b>Identifier</b>: A stable string key that represents "who/what" the cooldown belongs to
 *       (player UUID string, account id, UI panel name, etc.).</li>
 *   <li><b>Reason</b>: A human-readable or semantic key that represents "what action is cooling down"
 *       (e.g. {@code "fireball"}, {@code "dash"}, {@code "menu_open"}).</li>
 *   <li><b>Type</b>: A category namespace for cooldowns using a string key, so that
 *       multiple systems can re-use the same reason without colliding (abilities vs UI vs mechanics).</li>
 * </ul>
 *
 * <h2>Threading</h2>
 * <p>
 * This manager stores cooldowns in a {@link ConcurrentHashMap}. You can call its public methods from
 * either synchronous or asynchronous contexts, provided that any external callbacks/UI operations
 * (if you later enable them) follow your platform's thread rules.
 * </p>
 *
 * <h2>Ticking / Expiration</h2>
 * <p>
 * Cooldowns are considered expired when {@link ICooldownData#isDone()} returns true. The manager
 * expects an external scheduler to call {@link #internalTickCooldowns()} periodically (typically
 * every server tick). During ticking, expired cooldowns are removed and empty buckets are cleaned up.
 * </p>
 */
@NoArgsConstructor
public class CooldownManager {

    /**
     * Active cooldowns keyed by cooldown identifier.
     *
     * <p>Map is lazily initialized upon first insertion. It may be set to {@code null} when there are
     * no cooldowns remaining to reduce memory overhead.</p>
     */
    private Map<String, CooldownBucket> activeCooldowns;

    // todo task (scheduler) registration field & teardown stuff
    //  (only 1 scheduler should be live for this class instance when running cooldowns, and should automatically teardown when no cooldowns are being handled)

    /**
     * Creates (or overwrites by adding another entry) a cooldown for the given identifier/reason/type.
     *
     * <p>Intended usage is a fluent builder setup, then pass it into the manager to avoid a long
     * parameter list at call sites.</p>
     *
     * @param cooldownContext builder containing identifier, reason, type and duration
     */
    public void setCooldown(@NotNull CooldownContext cooldownContext) {
        this.internalSetCooldown(cooldownContext.getCooldownIdentifier(), cooldownContext.getCooldownReason(), cooldownContext.getCooldownType(), cooldownContext.getCooldownDuration());
    }

    /**
     * Checks whether a cooldown is currently active for the given identifier/reason/type.
     * If no cooldown is active, this method sets one and returns {@code false}.
     *
     * <p>This mirrors the common pattern: "if on cooldown, block; otherwise start cooldown".</p>
     *
     * @param cooldownContext builder containing identifier, reason, type and duration
     * @return {@code true} if already on cooldown; otherwise sets cooldown and returns {@code false}
     */
    public boolean isOnCooldown(@NotNull final CooldownContext cooldownContext) {
        if (this.internalCheckCooldown(cooldownContext.getCooldownIdentifier(), cooldownContext.getCooldownReason(), cooldownContext.getCooldownType())) return true;
        else this.internalSetCooldown(cooldownContext.getCooldownIdentifier(), cooldownContext.getCooldownReason(), cooldownContext.getCooldownType(), cooldownContext.getCooldownDuration());
        return false;
    }

    /**
     * Resets an existing cooldown (same identifier/reason/type) to a new duration starting now.
     *
     * <p>If the cooldown does not exist, no new cooldown is created and the method returns {@code false}.</p>
     *
     * @param cooldownContextBuilder builder containing identifier, reason, type and duration
     * @return {@code true} if a cooldown was found and reset; {@code false} if none existed
     */
    public boolean resetCooldown(@NotNull final CooldownContext cooldownContextBuilder) {
        return this.internalResetCooldown(cooldownContextBuilder.getCooldownIdentifier(), cooldownContextBuilder.getCooldownReason(), cooldownContextBuilder.getCooldownType(), cooldownContextBuilder.getCooldownDuration());
    }

    /**
     * Ensures a cooldown exists with the desired duration starting now.
     *
     * <ul>
     *   <li>If a matching cooldown exists: it is reset to {@code cooldownDuration} (starting now).</li>
     *   <li>If none exists: a new cooldown is created.</li>
     * </ul>
     *
     * @param cooldownContext builder containing identifier, reason, type and duration
     */
    public void forceResetCooldown(@NotNull final CooldownContext cooldownContext) {
        if (this.internalCheckCooldown(cooldownContext.getCooldownIdentifier(), cooldownContext.getCooldownReason(), cooldownContext.getCooldownType())) {
            this.internalResetCooldown(cooldownContext.getCooldownIdentifier(), cooldownContext.getCooldownReason(), cooldownContext.getCooldownType(), cooldownContext.getCooldownDuration());
        }

        else this.internalSetCooldown(cooldownContext.getCooldownIdentifier(), cooldownContext.getCooldownReason(), cooldownContext.getCooldownType(), cooldownContext.getCooldownDuration());
    }

    /**
     * Computes the remaining time for an active cooldown.
     *
     * <p>If the cooldown does not exist or is already complete, returns {@link Optional#empty()}.</p>
     *
     * @param cooldownIdentifier identifier key for the cooldown owner
     * @param cooldownReason     semantic key representing what is cooling down
     * @param cooldownType       category namespace for the cooldown
     *
     * @return remaining duration (never negative), or empty if no matching active cooldown exists
     */
    @NotNull public Optional<Duration> getRemaining(@NotNull final String cooldownIdentifier, @NotNull final String cooldownReason, @NotNull final String cooldownType) {
        if (activeCooldowns == null || !activeCooldowns.containsKey(cooldownIdentifier)) return Optional.empty();

        final CooldownBucket bucket = activeCooldowns.get(cooldownIdentifier);
        final Optional<ICooldownData> opt = bucket.getCooldownListByType(cooldownType).stream()
                .filter(d -> d.getCooldownReason().equalsIgnoreCase(cooldownReason))
                .findAny();

        if (opt.isEmpty()) return Optional.empty();

        final ICooldownData data = opt.get();
        if (data.isDone()) return Optional.empty();

        final long totalNanos = data.getCooldownDuration().toNanos();
        final long elapsed = data.getElapsedTimeNanos();
        final long remainingNanos = Math.max(0, totalNanos - elapsed);

        return Optional.of(Duration.ofNanos(remainingNanos));
    }

    /**
     * Convenience overload of {@link #getRemaining(String, String, String)} using the
     * default cooldown type ({@code default}).
     *
     * @param cooldownIdentifier identifier key for the cooldown owner
     * @param cooldownReason     semantic key representing what is cooling down
     * @return remaining duration, or empty if no matching active cooldown exists
     */
    @NotNull public Optional<Duration> getRemaining(@NotNull final String cooldownIdentifier, @NotNull final String cooldownReason) {
        return getRemaining(cooldownIdentifier, cooldownReason, "default");
    }

    /**
     * Removes all cooldowns for an identifier within a single cooldown type.
     *
     * @param cooldownIdentifier identifier key for the cooldown owner
     * @param cooldownType       category namespace to clear
     */
    public void clearCooldowns(@NotNull final String cooldownIdentifier, @NotNull final String cooldownType) {
        if (activeCooldowns == null) return;
        final CooldownBucket bucket = activeCooldowns.get(cooldownIdentifier);
        if (bucket != null) bucket.clearCooldownsByType(cooldownType);
    }

    /**
     * Removes all cooldowns for an identifier across all cooldown types.
     *
     * @param cooldownIdentifier identifier key for the cooldown owner
     */
    public void clearCooldowns(@NotNull final String cooldownIdentifier) {
        if (activeCooldowns == null) return;
        final CooldownBucket bucket = activeCooldowns.get(cooldownIdentifier);
        if (bucket != null) bucket.clearAllCooldowns();
    }

    // region Internal methods

    /**
     * Internal predicate: is there an active cooldown matching identifier + reason + type.
     *
     * <p>Note: This does not validate expiration beyond what {@link ICooldownData#isDone()} would
     * report; expiration is normally cleaned by ticking.</p>
     *
     * @param cooldownIdentifier identifier key for the cooldown owner
     * @param cooldownReason     semantic key representing what is cooling down
     * @param cooldownType       category namespace for the cooldown
     * @return true if a matching cooldown entry exists; false otherwise
     */
    @ApiStatus.Internal
    private boolean internalCheckCooldown(@NotNull final String cooldownIdentifier, @NotNull final String cooldownReason, @NotNull final String cooldownType) {
        if (activeCooldowns == null || activeCooldowns.isEmpty() || !activeCooldowns.containsKey(cooldownIdentifier)) return false;
        final List<ICooldownData> list = activeCooldowns.get(cooldownIdentifier).getCooldownListByType(cooldownType);
        if (list.isEmpty()) return false;
        return list.stream().anyMatch(d -> d.getCooldownReason().equalsIgnoreCase(cooldownReason));
    }

    /**
     * Internal mutation: add a new cooldown entry.
     *
     * <p>Creates the identifier bucket if needed, and lazily initializes the main map if needed.</p>
     *
     * <p>Caller is responsible for starting/ensuring the tick scheduler is active.</p>
     *
     * @param cooldownIdentifier identifier key for the cooldown owner
     * @param cooldownReason     semantic key representing what is cooling down
     * @param cooldownType       category namespace for the cooldown
     * @param cooldownDuration   cooldown duration starting now
     */
    @ApiStatus.Internal
    private void internalSetCooldown(@NotNull final String cooldownIdentifier,
                                     @NotNull final String cooldownReason,
                                     @NotNull final String cooldownType,
                                     @NotNull final Duration cooldownDuration) {

        if (activeCooldowns == null) {
            activeCooldowns = new ConcurrentHashMap<>();
        }

        final ICooldownData data = new CooldownDataImpl(cooldownIdentifier, cooldownReason, cooldownDuration);
        activeCooldowns.computeIfAbsent(cooldownIdentifier, k -> new CooldownBucket()).addCooldown(cooldownType, data);

        // todo here is where you would validate and start the scheduler for handling cooldowns
    }

    /**
     * Internal mutation: reset an existing cooldown entry (same identifier/reason/type) to start now.
     *
     * @param cooldownIdentifier identifier key for the cooldown owner
     * @param cooldownReason     semantic key representing what is cooling down
     * @param cooldownType       category namespace for the cooldown
     * @param cooldownDuration   new duration to apply
     * @return true if reset succeeded; false if cooldown did not exist
     */
    @ApiStatus.Internal
    private boolean internalResetCooldown(@NotNull final String cooldownIdentifier,
                                          @NotNull final String cooldownReason,
                                          @NotNull final String cooldownType,
                                          @NotNull Duration cooldownDuration) {

        if (!internalCheckCooldown(cooldownIdentifier, cooldownReason, cooldownType)) return false;

        final CooldownBucket bucket = activeCooldowns.get(cooldownIdentifier);
        final Optional<ICooldownData> opt = bucket.getCooldownListByType(cooldownType).stream()
                .filter(d -> d.getCooldownReason().equalsIgnoreCase(cooldownReason))
                .findAny();

        if (opt.isEmpty()) return false;

        final ICooldownData data = opt.get();
        data.setCooldownDuration(cooldownDuration);
        data.setCooldownStartTimeNanos(System.nanoTime());
        return true;
    }

    /**
     * Ticks all active cooldowns once.
     *
     * <p>Responsibilities:</p>
     * <ul>
     *   <li>Removes expired cooldown entries from each bucket</li>
     *   <li>Removes buckets with no remaining cooldowns</li>
     *   <li>Optionally triggers per-cooldown on-tick behavior (UI updates) at bucket-level</li>
     * </ul>
     *
     * <p>This should be called by an external repeating task (scheduler). If no cooldowns remain,
     * the manager can cancel the task and drop {@link #activeCooldowns} to {@code null}.</p>
     */
    @ApiStatus.Internal
    private void internalTickCooldowns() {

        if (activeCooldowns == null || activeCooldowns.isEmpty()) {
            //cancelTickTask();
            activeCooldowns = null;
            return;
        }

        final Iterator<Map.Entry<String, CooldownBucket>> cooldownsItr = activeCooldowns.entrySet().iterator();

        while (cooldownsItr.hasNext()) {
            final Map.Entry<String, CooldownBucket> next = cooldownsItr.next();
            final CooldownBucket bucket = next.getValue();

            // no more cooldowns within the bucket, nothing else to process!
            if (bucket.noCooldowns()) {
                cooldownsItr.remove();
                continue;
            }

            // process all available cooldowns within the bucket. show people the informations!
            bucket.onTick();
        }
    }

    // endregion

    // region Management overloads

    public void teardownInstance() {
        // todo clear task (scheduler, whatever would be running and handling stuff)

        if (activeCooldowns != null && !activeCooldowns.isEmpty()) {

            final Iterator<Map.Entry<String, CooldownBucket>> teardownCooldownsItr = activeCooldowns.entrySet().iterator();
            while (teardownCooldownsItr.hasNext()) {

                final CooldownBucket activeCooldownBucket = teardownCooldownsItr.next().getValue();

                activeCooldownBucket.teardown();
                teardownCooldownsItr.remove();
            }
        }

        activeCooldowns = null;
    }

    // endregion

    /**
     * Per-identifier bucket of cooldowns. Groups cooldown entries by type key.
     *
     * <p>Uses {@link ConcurrentHashMap} for type grouping and typically a thread-safe list implementation
     * (e.g. {@code CopyOnWriteArrayList}) for entries so ticking and writes can coexist safely.</p>
     */
    @ApiStatus.Internal
    @NoArgsConstructor
    private static final class CooldownBucket {

        private Map<String, List<ICooldownData>> byTypeKey = new ConcurrentHashMap<>();

        /**
         * Adds a cooldown entry to the list for its cooldown type.
         *
         * @param cooldownType type bucket to add into
         * @param cooldownData cooldown entry
         */
        private void addCooldown(@NotNull final String cooldownType, @NotNull ICooldownData cooldownData) {
            byTypeKey.computeIfAbsent(cooldownType, data -> new CopyOnWriteArrayList<>()).add(cooldownData);
        }

        /**
         * Returns the cooldown list for a given type.
         *
         * <p>If no list exists for that type, returns an immutable empty list.</p>
         *
         * @param cooldownType type bucket to read
         * @return list of cooldown entries for that type (possibly empty)
         */
        @NotNull private List<ICooldownData> getCooldownListByType(@NotNull final String cooldownType) {
            return byTypeKey.getOrDefault(cooldownType, List.of());
        }

        /**
         * Removes the entire list for a specific cooldown type key.
         *
         * @param cooldownType type bucket to clear
         */
        private void clearCooldownsByType(@NotNull final String cooldownType) {
            byTypeKey.remove(cooldownType);
        }

        /**
         * Clears all cooldown entries across all types for this identifier.
         */
        private void clearAllCooldowns() {
            byTypeKey.clear();
        }

        /**
         * @return true if this bucket contains no cooldown entries for any type.
         */
        private boolean noCooldowns() {
            return byTypeKey.isEmpty();
        }

        /**
         * Ticks all cooldowns within this bucket.
         *
         * <p>Removes expired entries from each type list.</p>
         */
        // todo should probably be some interface that gets implemented, that this overloads
        public void onTick() {
            final Iterator<Map.Entry<String, List<ICooldownData>>> cooldownsItr = byTypeKey.entrySet().iterator();

            while (cooldownsItr.hasNext()) {

                final Map.Entry<String, List<ICooldownData>> next = cooldownsItr.next();
                final List<ICooldownData> cooldowns = next.getValue();

                if (cooldowns.isEmpty()) {
                    cooldownsItr.remove();
                    continue;
                }

                cooldowns.removeIf(ICooldownData::isDone);

//                for (ICooldownData data : cooldowns) {
//                    data.displayCooldownUIBarForPlayer();
//                }
            }
        }

        // todo should probably be some interface that gets implemented, that this overloads
        public void teardown() {

            if (byTypeKey != null && !byTypeKey.isEmpty()) {
                byTypeKey.clear();
            }

            byTypeKey = null;
        }
    }

}
