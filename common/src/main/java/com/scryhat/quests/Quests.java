package com.scryhat.quests;

import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;

import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

public final class Quests {
    public static final String MOD_ID = "scryhat_quests";
    private static volatile Predicate<Entity> reserved = entity -> false;

    private Quests() {}

    /** Register once during setup to reserve an NPC for another interaction. */
    public static synchronized void registerNpcVeto(Predicate<Entity> veto) {
        reserved = reserved.or(veto);
    }

    static boolean reserved(Entity entity) {
        return reserved.test(entity);
    }

    /** Immutable server-thread snapshot. Missing means unstarted, false active, true paid. */
    public static Map<Identifier, Boolean> history(ServerPlayer player) {
        return Map.copyOf(QuestJournal.of(player).history(player));
    }

    /** Server-side offer and ready-to-deliver categories, independent of tracking range. */
    public static Optional<QuestMarkerPayload.Signs> markers(ServerPlayer player, Mob npc) {
        return QuestJournal.of(player).markerFor(player, npc);
    }
}
