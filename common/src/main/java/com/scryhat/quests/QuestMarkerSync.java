package com.scryhat.quests;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityTypeTest;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

public final class QuestMarkerSync {
    private static final int RANGE = 32;
    private static final int INTERVAL = 10;
    private static final EntityTypeTest<Entity, Mob> MOBS = EntityTypeTest.forClass(Mob.class);
    private final Map<ServerPlayer, Viewer> viewers = new WeakHashMap<>();

    private static final class Viewer {
        final Set<Integer> tracked = new HashSet<>();
        ResourceKey<Level> dimension;
        Map<UUID, QuestMarkerPayload.Signs> sent = Map.of();
    }

    public void start(Entity entity, ServerPlayer player) {
        if (entity instanceof Mob) viewers.computeIfAbsent(player, ignored -> new Viewer()).tracked.add(entity.getId());
    }

    public void stop(Entity entity, ServerPlayer player) {
        var viewer = viewers.get(player);
        if (viewer != null) viewer.tracked.remove(entity.getId());
    }

    public void tick(MinecraftServer server, Predicate<ServerPlayer> supported,
                     BiConsumer<ServerPlayer, QuestMarkerPayload> send) {
        for (var player : server.getPlayerList().getPlayers()) {
            if ((player.getId() + server.getTickCount()) % INTERVAL == 0 && supported.test(player)) refresh(player, send);
        }
    }

    public void refresh(ServerPlayer player, BiConsumer<ServerPlayer, QuestMarkerPayload> send) {
        var viewer = viewers.computeIfAbsent(player, ignored -> new Viewer());
        var level = player.level();
        var markers = new HashMap<UUID, QuestMarkerPayload.Signs>();
        if (player.isAlive() && !player.isSpectator() && !viewer.tracked.isEmpty()) {
            var journal = QuestJournal.of(player);
            var nearby = new ArrayList<Mob>();
            level.getEntities(MOBS, player.getBoundingBox().inflate(RANGE),
                    mob -> viewer.tracked.contains(mob.getId()) && mob.isAlive() && !mob.entityTags().isEmpty()
                            && player.distanceToSqr(mob) <= RANGE * RANGE && !mob.isInvisibleTo(player)
                            && journal.hasQuestTag(mob), nearby, QuestMarkerPayload.LIMIT);
            for (var npc : nearby) {
                journal.markerFor(player, npc).ifPresent(signs -> markers.put(npc.getUUID(), signs));
            }
        }
        if (level.dimension() == viewer.dimension && markers.equals(viewer.sent)) return;
        var snapshot = new QuestMarkerPayload(markers);
        send.accept(player, snapshot);
        viewer.dimension = level.dimension();
        viewer.sent = snapshot.markers();
    }
}
