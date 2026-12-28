package com.scryhat.quests;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.serialization.Codec;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

import static com.scryhat.quests.QuestPage.Status;

public final class QuestJournal extends SavedData {
    // Missing = not started, false = active, true = paid. Keep IDs even when a pack is disabled.
    private final Map<String, Map<Identifier, Boolean>> entries = new HashMap<>();
    public static final Codec<QuestJournal> CODEC = Codec.unboundedMap(Codec.STRING,
            Codec.unboundedMap(Identifier.CODEC, Codec.BOOL)).xmap(map -> {
                var journal = new QuestJournal();
                map.forEach((uuid, quests) -> journal.entries.put(uuid, new HashMap<>(quests)));
                return journal;
            }, journal -> journal.entries);
    // Existing worlds must keep their completion history even when the original host is absent.
    private static final SavedDataType<QuestJournal> TYPE = new SavedDataType<>(Identifier.parse("wayward_realms_core:quests"),
            QuestJournal::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    private record View(UUID npc, QuestCatalog.Selection selection, QuestPage page) {}
    private final Map<ServerPlayer, View> open = new WeakHashMap<>();
    private final Map<ServerGamePacketListenerImpl, Identifier> selected = new WeakHashMap<>();
    private QuestCatalog catalog;
    private ResourceManager resources;

    public static QuestJournal of(ServerPlayer player) {
        var server = player.level().getServer();
        var journal = server.overworld().getDataStorage().computeIfAbsent(TYPE);
        // A successful server reload replaces the manager. Never honor a page from the old pack.
        if (journal.resources != server.getResourceManager()) {
            journal.open.clear();
            journal.catalog = new QuestCatalog(server);
            journal.resources = server.getResourceManager();
        }
        return journal;
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, Predicate<ServerPlayer> supported,
                                BiConsumer<ServerPlayer, QuestPage> send) {
        dispatcher.register(Commands.literal("journal").executes(context -> {
            var player = context.getSource().getPlayerOrException();
            if (!supported.test(player)) {
                context.getSource().sendFailure(Component.literal("The journal requires a matching ScryHat Quests client."));
                return 0;
            }
            send.accept(player, of(player).journal(player));
            return 1;
        }));
    }

    Map<Identifier, Boolean> history(ServerPlayer player) {
        return entries.getOrDefault(player.getUUID().toString(), Map.of());
    }

    boolean hasQuestTag(Entity npc) {
        return catalog.hasQuestTag(npc);
    }

    Optional<QuestMarkerPayload.Signs> markerFor(ServerPlayer player, Mob npc) {
        var history = history(player);
        var selection = catalog.select(player, npc, history);
        Quest.Category offer = null;
        Quest.Category delivery = null;
        for (var id : selection.ids()) {
            var quest = catalog.quests.get(id);
            if (!history.containsKey(id)) {
                if (offer != Quest.Category.MAIN) offer = quest.category();
            } else if (Boolean.FALSE.equals(history.get(id)) && delivery != Quest.Category.MAIN
                    && collect(player, quest.objective(), false) == quest.objective().count()) {
                delivery = quest.category();
            }
            if (offer == Quest.Category.MAIN && delivery == Quest.Category.MAIN) break;
        }
        return offer == null && delivery == null ? Optional.empty()
                : Optional.of(new QuestMarkerPayload.Signs(offer, delivery));
    }

    public QuestPage journal(ServerPlayer player) {
        var summaries = catalog.journalEntries(history(player));
        if (summaries.isEmpty()) {
            open.remove(player);
            return new QuestPage(0, 0, 0, Optional.empty(), 0, Status.ACTIVE, Optional.empty(), List.of());
        }
        var previous = selected.get(player.connection);
        int index = 0;
        for (int i = 0; i < summaries.size(); i++) {
            if (summaries.get(i).id().equals(previous)) {
                index = i;
                break;
            }
        }
        return journalPage(player, summaries, index, ThreadLocalRandom.current().nextLong());
    }

    private QuestPage journalPage(ServerPlayer player, List<QuestPage.Entry> summaries, int index, long token) {
        var entry = summaries.get(index);
        var quest = catalog.quests.get(entry.id());
        int progress = entry.completed() ? quest.objective().count() : collect(player, quest.objective(), false);
        var page = new QuestPage(token, index, summaries.size(), Optional.of(quest), progress,
                entry.completed() ? Status.COMPLETED : Status.ACTIVE, Optional.empty(), summaries);
        selected.put(player.connection, entry.id());
        open.put(player, new View(null, null, page));
        return page;
    }

    private static boolean reachable(ServerPlayer player, Entity npc) {
        return npc instanceof Mob && npc.isAlive() && player.isAlive() && !player.isSpectator()
                && player.level() == npc.level() && player.isWithinEntityInteractionRange(npc, 0)
                && player.hasLineOfSight(npc);
    }

    public static boolean interact(ServerPlayer player, Entity npc, InteractionHand hand,
                                   BiConsumer<ServerPlayer, QuestPage> send) {
        if (hand != InteractionHand.MAIN_HAND || player.isSecondaryUseActive() || !player.getMainHandItem().isEmpty()
                || npc.entityTags().isEmpty() || !reachable(player, npc)) return false;
        var journal = of(player);
        var selection = journal.catalog.select(player, npc, journal.history(player));
        if (selection.total() == 0) return false;
        send.accept(player, journal.show(player, npc.getUUID(), selection, 0));
        return true;
    }

    private QuestPage show(ServerPlayer player, UUID npc, QuestCatalog.Selection selection, int index) {
        long token = ThreadLocalRandom.current().nextLong();
        QuestPage page;
        if (index == 0 && selection.intro()) {
            page = new QuestPage(token, 0, selection.total(), Optional.empty(), 0, Status.DIALOGUE,
                    Optional.of(selection.dialogue()), List.of());
        } else {
            var id = selection.id(index);
            var quest = catalog.quests.get(id);
            var status = history(player).containsKey(id) ? Status.DELIVERY : Status.OFFER;
            page = new QuestPage(token, index, selection.total(), Optional.of(quest), collect(player, quest.objective(), false),
                    status, status == Status.DELIVERY ? Optional.ofNullable(selection.dialogue()) : Optional.empty(), List.of());
        }
        open.put(player, new View(npc, selection, page));
        return page;
    }

    public void act(ServerPlayer player, QuestPage.Action action, BiConsumer<ServerPlayer, QuestPage> send) {
        if (of(player) != this) return;
        var view = open.get(player);
        if (view == null || view.page.token() != action.token()) {
            player.sendSystemMessage(Component.literal("Quest page expired. Open it again."));
            return;
        }
        if (view.npc == null) {
            // Reuse the token only for this read-only snapshot so queued clicks remain valid.
            int number = action.direction();
            if (number > 0 && number <= view.page.entries().size()) {
                send.accept(player, journalPage(player, view.page.entries(), number - 1, view.page.token()));
            }
            return;
        }
        open.remove(player);
        int index = view.page.index();
        var npc = player.level().getEntity(view.npc);
        if (!reachable(player, npc)) {
            player.sendSystemMessage(Component.literal("Return to the quest giver."));
            return;
        }
        var current = catalog.select(player, npc, history(player));
        boolean delivery = action.direction() == 0 && view.page.status() == Status.DELIVERY;
        if (delivery ? !current.ids().contains(view.selection.id(index))
                : current.branch() != view.selection.branch() || !current.ids().equals(view.selection.ids())) {
            player.sendSystemMessage(Component.literal("Quest availability changed. Talk to the quest giver again."));
            return;
        }
        if (action.direction() != 0) {
            int next = index + action.direction();
            if ((action.direction() == 1 || action.direction() == -1) && next >= 0 && next < view.selection.total()) {
                send.accept(player, show(player, view.npc, view.selection, next));
            }
            return;
        }
        if (view.page.status() == Status.DIALOGUE) return;
        var id = view.selection.id(index);
        var quest = catalog.quests.get(id);
        var history = entries.computeIfAbsent(player.getUUID().toString(), ignored -> new HashMap<>());
        if (view.page.status() == Status.OFFER && history.putIfAbsent(id, false) == null) {
            setDirty();
            player.sendSystemMessage(Component.literal("Accepted: " + quest.title() + "  •  /journal"));
        } else if (view.page.status() == Status.DELIVERY && Boolean.FALSE.equals(history.get(id))) {
            var manager = player.level().getServer().getAdvancements();
            var grants = quest.grantAdvancements().stream().distinct().map(manager::get).toList();
            if (grants.stream().anyMatch(java.util.Objects::isNull)) {
                player.sendSystemMessage(Component.literal("Quest advancement unavailable. No items were taken."));
                return;
            }
            if (collect(player, quest.objective(), false) < quest.objective().count()) {
                player.sendSystemMessage(Component.literal("You need more plain items for " + quest.title()));
                return;
            }
            collect(player, quest.objective(), true);
            history.put(id, true);
            setDirty();
            for (var reward : quest.rewards()) {
                var stack = reward.stack();
                while (!stack.isEmpty()) player.getInventory().placeItemBackInInventory(stack.split(stack.getMaxStackSize()));
            }
            for (var grant : grants) {
                var progress = player.getAdvancements().getOrStartProgress(grant);
                if (!progress.isDone()) {
                    for (String criterion : progress.getRemainingCriteria()) player.getAdvancements().award(grant, criterion);
                }
            }
            player.sendSystemMessage(Component.literal("Completed: " + quest.title()));
        }
    }

    private static int collect(ServerPlayer player, Quest.Goods goods, boolean consume) {
        var plain = goods.stack();
        int remaining = goods.count();
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getNonEquipmentItems().size() && remaining > 0; slot++) {
            var stack = inventory.getItem(slot);
            if (ItemStack.isSameItemSameComponents(stack, plain)) {
                int take = Math.min(remaining, stack.getCount());
                if (consume) inventory.removeItem(slot, take);
                remaining -= take;
            }
        }
        return goods.count() - remaining;
    }
}
