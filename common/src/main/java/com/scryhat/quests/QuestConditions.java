package com.scryhat.quests;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import net.minecraft.resources.Identifier;
import net.minecraft.server.ServerAdvancementManager;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

public record QuestConditions(Map<String, List<Identifier>> rules) {
    private static final Set<String> KEYS = Set.of("requires_all", "requires_any", "requires_none",
            "quest_active", "quest_completed");
    static final QuestConditions NONE = new QuestConditions(Map.of());
    static final Codec<QuestConditions> CODEC = Codec.unboundedMap(Codec.STRING, Identifier.CODEC.listOf())
            .comapFlatMap(map -> KEYS.containsAll(map.keySet()) ? DataResult.success(new QuestConditions(map))
                    : DataResult.error(() -> "Unknown quest condition in " + map.keySet()), QuestConditions::rules);

    private List<Identifier> ids(String key) {
        return rules.getOrDefault(key, List.of());
    }

    boolean valid(ServerAdvancementManager advancements, Set<Identifier> quests) {
        return rules.entrySet().stream().allMatch(entry -> entry.getKey().startsWith("quest_")
                ? quests.containsAll(entry.getValue())
                : entry.getValue().stream().allMatch(id -> advancements.get(id) != null));
    }

    boolean matches(ServerPlayer player, Map<Identifier, Boolean> history) {
        var manager = player.level().getServer().getAdvancements();
        Predicate<Identifier> earned = id -> player.getAdvancements().getOrStartProgress(manager.get(id)).isDone();
        return ids("requires_all").stream().allMatch(earned)
                && (ids("requires_any").isEmpty() || ids("requires_any").stream().anyMatch(earned))
                && ids("requires_none").stream().noneMatch(earned)
                && ids("quest_active").stream().allMatch(id -> Boolean.FALSE.equals(history.get(id)))
                && ids("quest_completed").stream().allMatch(id -> Boolean.TRUE.equals(history.get(id)));
    }
}
