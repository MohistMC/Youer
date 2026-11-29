package org.bukkit.event.world;

import io.papermc.paper.world.WorldClock;
import io.papermc.paper.world.WorldClocks;
import org.bukkit.World;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jspecify.annotations.NullMarked;

/**
 * Called when the time skips in a world.
 * <p>
 * If the event is cancelled the time will not change.
 *
 * @see ClockTimeSkipEvent for changing of clocks that affect all worlds
 */
@NullMarked
public class TimeSkipEvent extends ClockTimeSkipEvent {

    private static final HandlerList HANDLER_LIST = new HandlerList();

    private final World world;

    @ApiStatus.Internal
    public TimeSkipEvent(final World world, final WorldClock clock, final SkipReason skipReason, final long skipAmount) {
        super(clock, skipReason, skipAmount);
        this.world = world;
    }

    @Deprecated
    @ApiStatus.Internal
    public TimeSkipEvent(@NotNull World world, @NotNull SkipReason skipReason, long skipAmount) {
        this(world, WorldClocks.OVERWORLD, skipReason, skipAmount);
    }

    /**
     * Returns the world that time is skipped in.
     *
     * @return world that time is skipped in
     */
    @NotNull
    public World getWorld() {
        return world;
    }

    @NotNull
    @Override
    public HandlerList getHandlers() {
        return HANDLER_LIST;
    }

    @NotNull
    public static HandlerList getHandlerList() {
        return HANDLER_LIST;
    }
}
