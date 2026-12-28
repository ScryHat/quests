package com.scryhat.quests;

import com.google.gson.JsonParseException;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.StrictJsonParser;
import net.minecraft.world.entity.Entity;
import org.slf4j.Logger;

import java.io.IOException;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

final class QuestCatalog {
    private static final Logger LOGGER = LogUtils.getLogger();
    final Map<Identifier, Quest> quests = new TreeMap<>();
    private final Set<String> questTags = new HashSet<>();
    private final Map<String, NpcDialogue> dialogues = new TreeMap<>();
    private final Set<String> controlled = new HashSet<>();
    private boolean unknownDialogueTag;

    QuestCatalog(MinecraftServer server) {
        var resources = server.getResourceManager();
        var advancements = server.getAdvancements();
        SimpleJsonResourceReloadListener.scanDirectory(resources, FileToIdConverter.json("wr_quests"),
                JsonOps.INSTANCE, Quest.CODEC, quests);
        // Removing a broken quest may invalidate a reference from another quest.
        boolean removed;
        do {
            removed = quests.entrySet().removeIf(entry -> {
                Quest quest = entry.getValue();
                if (quest.conditions().valid(advancements, quests.keySet())
                        && quest.grantAdvancements().stream().allMatch(id -> advancements.get(id) != null)
                        && quest.objective().stack().isItemEnabled(server.getWorldData().enabledFeatures())
                        && quest.rewards().stream().allMatch(g -> g.stack().isItemEnabled(server.getWorldData().enabledFeatures()))) {
                    return false;
                }
                LOGGER.error("Disabled quest {}: unresolved reference or disabled item", entry.getKey());
                return true;
            });
        } while (removed);
        quests.values().forEach(quest -> questTags.add(quest.npcTag()));
        loadDialogues(resources, server);
    }

    boolean hasQuestTag(Entity npc) {
        return !java.util.Collections.disjoint(npc.entityTags(), questTags);
    }

    private void loadDialogues(ResourceManager resources, MinecraftServer server) {
        // Keep ownership of a tag even when its dialogue is broken: never expose gated quests as direct offers.
        FileToIdConverter.json("wr_dialogues").listMatchingResources(resources).forEach((id, resource) -> {
            try (var reader = resource.openAsReader()) {
                var json = StrictJsonParser.parse(reader);
                var tag = json.isJsonObject() ? json.getAsJsonObject().get("npc_tag") : null;
                if (tag == null || !tag.isJsonPrimitive() || !tag.getAsJsonPrimitive().isString() || tag.getAsString().isBlank()) {
                    unknownDialogueTag = true;
                    LOGGER.error("Missing npc_tag in {}; disabling unbound offers", id);
                    return;
                }
                String key = tag.getAsString();
                if (!controlled.add(key)) {
                    dialogues.remove(key);
                    LOGGER.error("Multiple dialogues for {}; disabled tag at {}", key, id);
                    return;
                }
                NpcDialogue.CODEC.parse(JsonOps.INSTANCE, json)
                        .ifError(error -> LOGGER.error("Invalid dialogue {}: {}", id, error))
                        .ifSuccess(dialogue -> {
                            if (dialogue.valid(server.getAdvancements(), quests)) dialogues.put(key, dialogue);
                            else LOGGER.error("Disabled dialogue {}: invalid fallback or unresolved/mismatched reference", id);
                        });
            } catch (IOException | JsonParseException | IllegalArgumentException e) {
                unknownDialogueTag = true;
                LOGGER.error("Cannot read {}; disabling unbound offers", id, e);
            }
        });
    }

    List<QuestPage.Entry> journalEntries(Map<Identifier, Boolean> history) {
        return history.keySet().stream().filter(quests::containsKey).map(id -> {
            Quest quest = quests.get(id);
            return new QuestPage.Entry(id, quest.title(), quest.category(), history.get(id));
        }).sorted(Comparator.comparingInt((QuestPage.Entry entry) -> entry.completed() ? 2
                : entry.category() == Quest.Category.MAIN ? 0 : 1).thenComparing(QuestPage.Entry::id)).toList();
    }

    record Selection(List<Identifier> ids, NpcDialogue.Branch branch, QuestPage.Dialogue dialogue, boolean intro) {
        int total() { return ids.size() + (intro ? 1 : 0); }
        Identifier id(int index) { return ids.get(index - (intro ? 1 : 0)); }
    }

    Selection select(ServerPlayer player, Entity npc, Map<Identifier, Boolean> history) {
        if (Quests.reserved(npc)) return new Selection(List.of(), null, null, false);
        var tags = npc.entityTags();
        var dialogue = dialogues.values().stream().filter(d -> tags.contains(d.npcTag())).findFirst().orElse(null);
        var branch = dialogue == null ? null : dialogue.select(player, history);
        var ids = new LinkedHashSet<Identifier>();
        quests.forEach((id, quest) -> {
            if (tags.contains(quest.npcTag()) && Boolean.FALSE.equals(history.get(id))
                    && quest.conditions().matches(player, history)) ids.add(id);
        });
        boolean intro = dialogue != null && ids.isEmpty();
        if (branch != null) {
            for (var id : branch.offers()) {
                if (!history.containsKey(id) && quests.get(id).conditions().matches(player, history)) ids.add(id);
            }
        }
        if (!unknownDialogueTag) {
            quests.forEach((id, quest) -> {
                if (tags.contains(quest.npcTag()) && !controlled.contains(quest.npcTag())
                        && !history.containsKey(id) && quest.conditions().matches(player, history)) ids.add(id);
            });
        }
        return new Selection(List.copyOf(ids), branch,
                branch == null ? null : new QuestPage.Dialogue(dialogue.speaker(), branch.text()), intro);
    }
}
