package com.quest.objective;

import org.bukkit.Location;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Remembers recently player-placed blocks so mining quests cannot be farmed by
 * placing and re-breaking the same block. Entries expire after a configurable time.
 * Thread-safe and bounded: expired entries are purged periodically and a hard cap
 * prevents unbounded growth on busy servers.
 */
public final class PlacedBlockTracker {

    private record Key(UUID world, int x, int y, int z) {
        static Key of(Location location) {
            return new Key(location.getWorld().getUID(), location.getBlockX(),
                    location.getBlockY(), location.getBlockZ());
        }
    }

    private record Entry(UUID player, long expiresAt) {
    }

    private static final int MAX_ENTRIES = 200_000;

    private final Map<Key, Entry> placed = new ConcurrentHashMap<>();
    private final long ttlMillis;

    public PlacedBlockTracker(Duration ttl) {
        this.ttlMillis = Math.max(1, ttl.toMillis());
    }

    public void record(UUID player, Location location) {
        if (placed.size() >= MAX_ENTRIES) {
            cleanup();
        }
        placed.put(Key.of(location), new Entry(player, System.currentTimeMillis() + ttlMillis));
    }

    public boolean wasPlacedByPlayer(Location location) {
        Key key = Key.of(location);
        Entry entry = placed.get(key);
        if (entry == null) {
            return false;
        }
        if (entry.expiresAt() < System.currentTimeMillis()) {
            placed.remove(key, entry);
            return false;
        }
        return true;
    }

    /** Returns the number of purged entries. */
    public int cleanup() {
        long now = System.currentTimeMillis();
        int before = placed.size();
        placed.entrySet().removeIf(entry -> entry.getValue().expiresAt() < now);
        return before - placed.size();
    }

    public int size() {
        return placed.size();
    }
}
