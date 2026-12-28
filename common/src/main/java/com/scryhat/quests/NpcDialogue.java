package com.scryhat.quests;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.ServerAdvancementManager;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

record NpcDialogue(String npcTag, String speaker, List<Branch> branches, Branch fallback) {
    record Branch(QuestConditions conditions, String text, List<Identifier> offers) {
        static final Codec<Branch> CODEC = RecordCodecBuilder.create(i -> i.group(
                QuestConditions.CODEC.optionalFieldOf("conditions", QuestConditions.NONE).forGetter(Branch::conditions),
                Quest.text(4096).fieldOf("text").forGetter(Branch::text),
                Identifier.CODEC.listOf().optionalFieldOf("offers", List.of()).forGetter(Branch::offers)
        ).apply(i, Branch::new));
    }

    static final Codec<NpcDialogue> CODEC = RecordCodecBuilder.create(i -> i.group(
            Quest.text(128).fieldOf("npc_tag").forGetter(NpcDialogue::npcTag),
            Quest.text(128).fieldOf("speaker").forGetter(NpcDialogue::speaker),
            Branch.CODEC.listOf().fieldOf("branches").forGetter(NpcDialogue::branches),
            Branch.CODEC.fieldOf("fallback").forGetter(NpcDialogue::fallback)
    ).apply(i, NpcDialogue::new));

    boolean valid(ServerAdvancementManager advancements, Map<Identifier, Quest> quests) {
        return fallback.conditions().equals(QuestConditions.NONE)
                && Stream.concat(branches.stream(), Stream.of(fallback)).allMatch(branch ->
                branch.conditions().valid(advancements, quests.keySet()) && branch.offers().stream()
                        .allMatch(id -> quests.containsKey(id) && quests.get(id).npcTag().equals(npcTag)));
    }

    Branch select(ServerPlayer player, Map<Identifier, Boolean> history) {
        return branches.stream().filter(branch -> branch.conditions().matches(player, history))
                .findFirst().orElse(fallback);
    }
}
