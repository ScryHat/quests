package com.scryhat.quests;

import com.scryhat.quests.QuestMarkerPayload.Signs;
import io.netty.buffer.Unpooled;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

public final class QuestScenarios {
    @SuppressWarnings("removal")
    public static void trackedQuestMarkers(GameTestHelper helper) {
        var player = helper.makeMockServerPlayerInLevel();
        var npc = helper.spawn(EntityTypes.VILLAGER, 1, 1, 1);
        npc.addTag("quests.test.light");
        player.setPos(npc.position().add(0, 0, 1));
        var sync = new QuestMarkerSync();
        var sent = new ArrayList<QuestMarkerPayload>();
        Runnable refresh = () -> sync.refresh(player, (p, snapshot) -> sent.add(snapshot));
        refresh.run();
        helper.assertTrue(sent.getLast().markers().isEmpty(), "Untracked villager leaked");
        sync.start(npc, player);
        refresh.run();
        helper.assertTrue(sent.getLast().markers().equals(Map.of(npc.getUUID(), new Signs(Quest.Category.SIDE, null))),
                "Locked main quest overrode available side quest");
        int before = sent.size();
        refresh.run();
        helper.assertTrue(sent.size() == before, "Unchanged snapshot resent");
        player.setPos(npc.position().add(33, 0, 0));
        refresh.run();
        helper.assertTrue(sent.getLast().markers().isEmpty(), "Out-of-range marker retained");
        player.setPos(npc.position().add(0, 0, 1));
        refresh.run();
        helper.assertTrue(sent.getLast().markers().containsKey(npc.getUUID()), "Marker missing after return");
        npc.setInvisible(true);
        refresh.run();
        helper.assertTrue(sent.getLast().markers().isEmpty(), "Invisible mob marked");
        npc.setInvisible(false);
        refresh.run();
        sync.stop(npc, player);
        refresh.run();
        helper.assertTrue(sent.getLast().markers().isEmpty(), "Stopped tracking did not clear marker");
        sync.start(npc, player);
        var lit = helper.getLevel().getServer().getAdvancements().get(Identifier.parse("quests_test:lit"));
        player.getAdvancements().award(lit, "wick");
        player.getAdvancements().award(lit, "lamp");
        refresh.run();
        helper.assertTrue(sent.getLast().markers().isEmpty(), "Unmet prerequisite leaked a marker");
        player.getAdvancements().revoke(lit, "wick");
        refresh.run();
        helper.assertTrue(sent.getLast().markers().containsKey(npc.getUUID()), "Revocation did not restore marker");
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        try {
            var packet = new QuestMarkerPayload(Map.of(npc.getUUID(), new Signs(Quest.Category.SIDE, null),
                    player.getUUID(), new Signs(null, Quest.Category.MAIN),
                    UUID.randomUUID(), new Signs(Quest.Category.MAIN, Quest.Category.SIDE)));
            QuestMarkerPayload.CODEC.encode(buffer, packet);
            helper.assertTrue(QuestMarkerPayload.CODEC.decode(buffer).equals(packet) && !buffer.isReadable(),
                    "Marker snapshot wire mismatch");
        } finally {
            buffer.release();
        }
        helper.succeed();
    }

    @SuppressWarnings("removal")
    public static void offerAndDeliveryMarkers(GameTestHelper helper) {
        var player = helper.makeMockServerPlayerInLevel();
        var npc = helper.spawn(EntityTypes.VILLAGER, 1, 1, 1);
        player.setPos(npc.position().add(0, 0, 1));
        var journal = QuestJournal.of(player);
        var sync = new QuestMarkerSync();
        sync.start(npc, player);
        var sent = new ArrayList<QuestMarkerPayload>();
        Consumer<Signs> expect = signs -> {
            sync.refresh(player, (p, packet) -> sent.add(packet));
            var expected = signs == null ? Map.of() : Map.of(npc.getUUID(), signs);
            helper.assertTrue(sent.getLast().markers().equals(expected), "Expected " + expected + ", got " + sent.getLast());
        };
        var pages = new ArrayList<QuestPage>();
        Runnable commit = () -> {
            helper.assertTrue(QuestJournal.interact(player, npc, InteractionHand.MAIN_HAND,
                    (p, page) -> pages.add(page)), "Cannot talk to marker NPC");
            journal.act(player, new QuestPage.Action(pages.getLast().token(), 0), (p, page) -> pages.add(page));
        };
        var inv = player.getInventory();
        inv.setSelectedSlot(7);
        npc.addTag("quests.test.gold");
        expect.accept(new Signs(Quest.Category.MAIN, null));
        commit.run();
        expect.accept(null);
        inv.setItem(1, new ItemStack(Items.TORCH));
        expect.accept(new Signs(null, Quest.Category.MAIN));
        npc.addTag("quests.test.harvest");
        expect.accept(new Signs(Quest.Category.SIDE, Quest.Category.MAIN));
        npc.removeTag("quests.test.gold");
        commit.run();
        inv.setItem(2, new ItemStack(Items.WHEAT, 5));
        var named = new ItemStack(Items.WHEAT);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Keep"));
        inv.setItem(3, named);
        expect.accept(null);
        inv.setItem(4, new ItemStack(Items.WHEAT));
        expect.accept(new Signs(null, Quest.Category.SIDE));
        npc.addTag("quests.test.gold");
        expect.accept(new Signs(null, Quest.Category.MAIN));
        inv.setItem(1, ItemStack.EMPTY);
        expect.accept(new Signs(null, Quest.Category.SIDE));
        npc.removeTag("quests.test.gold");
        commit.run();
        expect.accept(null);
        helper.assertTrue(inv.countItem(Items.WHEAT) == 1 && inv.countItem(Items.EMERALD) == 2, "Delivery mismatch");
        helper.succeed();
    }

    public static void journalSummaries(GameTestHelper helper) {
        var catalog = new QuestCatalog(helper.getLevel().getServer());
        var history = new HashMap<Identifier, Boolean>();
        var item = new Quest.Goods(Items.TORCH, 1);
        for (int i = 0; i < 30; i++) {
            var id = Identifier.parse("quests_test:entry_" + i);
            var category = i % 3 == 0 ? Quest.Category.SIDE : Quest.Category.MAIN;
            catalog.quests.put(id, new Quest("Entry " + i, "Test", "quests.test", item, List.of(item),
                    category, QuestConditions.NONE, List.of()));
            history.put(id, i % 3 == 1);
        }
        var entries = catalog.journalEntries(history);
        helper.assertTrue(entries.size() == 30 && entries.stream().map(QuestPage.Entry::id).distinct().count() == 30,
                "Missing or repeated summary");
        for (int i = 0; i < entries.size(); i++) {
            var entry = entries.get(i);
            helper.assertTrue(entry.completed() == (i >= 20)
                    && entry.category() == (i >= 10 && i < 20 ? Quest.Category.SIDE : Quest.Category.MAIN),
                    "Incorrect journal grouping at " + i);
        }
        var page = new QuestPage(123, 29, 30, Optional.of(catalog.quests.get(entries.getLast().id())), 1,
                QuestPage.Status.COMPLETED, Optional.empty(), entries);
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        try {
            QuestPage.CODEC.encode(buffer, page);
            helper.assertTrue(QuestPage.CODEC.decode(buffer).equals(page) && !buffer.isReadable(), "Journal wire mismatch");
        } finally {
            buffer.release();
        }
        helper.succeed();
    }

    @SuppressWarnings("removal")
    public static void dialogueChain(GameTestHelper helper) {
        var player = helper.makeMockServerPlayerInLevel();
        var other = helper.makeMockServerPlayerInLevel();
        var npc = helper.spawn(EntityTypes.VILLAGER, 1, 1, 1);
        npc.addTag("quests.test.light");
        player.setPos(npc.position().add(0, 0, 1));
        other.setPos(player.position());
        var journal = QuestJournal.of(player);
        var manager = helper.getLevel().getServer().getAdvancements();
        var visitor = manager.get(Identifier.parse("quests_test:visitor"));
        var lit = manager.get(Identifier.parse("quests_test:lit"));
        var pages = new ArrayList<QuestPage>();
        Consumer<ServerPlayer> talk = p -> helper.assertTrue(QuestJournal.interact(p, npc, InteractionHand.MAIN_HAND,
                (recipient, page) -> pages.add(page)), "Missing dialogue");
        IntConsumer click = direction -> journal.act(player, new QuestPage.Action(pages.getLast().token(), direction),
                (recipient, page) -> pages.add(page));
        Consumer<String> line = expected -> {
            var page = pages.getLast();
            helper.assertTrue(page.index() == 0 && page.entries().isEmpty()
                    && page.dialogue().orElseThrow().equals(new QuestPage.Dialogue("Keeper", expected)), expected);
        };

        talk.accept(player);
        line.accept("Welcome");
        helper.assertTrue(pages.getLast().total() == 2 && pages.getLast().status() == QuestPage.Status.DIALOGUE,
                "Missing introduction or locked quest leaked");
        click.accept(1);
        click.accept(-1);
        line.accept("Welcome");
        click.accept(1);
        player.getAdvancements().award(visitor, "met");
        click.accept(0);
        helper.assertTrue(journal.journal(player).total() == 0, "Accepted an obsolete branch with the same offer");
        talk.accept(player);
        line.accept("Visitor");
        click.accept(1);
        click.accept(0);
        talk.accept(player);
        line.accept("Waiting");
        helper.assertTrue(journal.markerFor(player, npc).isEmpty()
                        && journal.markerFor(other, npc).orElseThrow().equals(new Signs(Quest.Category.SIDE, null)),
                "Accepted offer marked or another player's marker cleared");
        helper.assertTrue(pages.getLast().status() == QuestPage.Status.DELIVERY && pages.getLast().total() == 1
                && pages.getLast().quest().isPresent(), "Delivery requires an extra click");
        click.accept(0);
        var inventory = player.getInventory();
        helper.assertTrue(inventory.countItem(Items.BREAD) == 0 && journal.journal(player).status() == QuestPage.Status.ACTIVE,
                "Insufficient delivery paid out");
        inventory.setItem(2, new ItemStack(Items.TORCH, 2));
        inventory.setSelectedSlot(5);
        npc.addTag("quests.test.gold");
        helper.assertTrue(journal.markerFor(player, npc).orElseThrow().equals(new Signs(Quest.Category.MAIN, Quest.Category.SIDE))
                && journal.markerFor(other, npc).orElseThrow().equals(new Signs(Quest.Category.MAIN, null)),
                "Simultaneous signs shared another player's delivery");
        npc.removeTag("quests.test.gold");
        npc.addTag("quests.test.harvest");
        helper.assertTrue(journal.markerFor(player, npc).orElseThrow().equals(new Signs(Quest.Category.SIDE, Quest.Category.SIDE)),
                "Active delivery hid a separate available quest");
        talk.accept(player);
        helper.assertTrue(pages.getLast().total() == 2 && pages.getLast().status() == QuestPage.Status.DELIVERY,
                "Delivery should precede new offers");
        click.accept(1);
        helper.assertTrue(pages.getLast().status() == QuestPage.Status.OFFER && pages.getLast().dialogue().isEmpty(),
                "Additional offer inaccessible");
        click.accept(-1);
        line.accept("Waiting");
        npc.removeTag("quests.test.harvest");
        talk.accept(player);
        helper.assertTrue(inventory.countItem(Items.TORCH) == 2, "Opening dialogue auto-delivered");
        click.accept(0);
        click.accept(0);
        helper.assertTrue(inventory.countItem(Items.BREAD) == 1 && inventory.countItem(Items.TORCH) == 1
                && player.getAdvancements().getOrStartProgress(lit).isDone(), "Grant or replay incorrect");
        npc.addTag("quests.test.harvest");
        helper.assertTrue(journal.markerFor(player, npc).orElseThrow().equals(new Signs(Quest.Category.MAIN, null))
                && journal.markerFor(other, npc).orElseThrow().equals(new Signs(Quest.Category.SIDE, null)),
                "Main priority or player gating lost");
        npc.removeTag("quests.test.harvest");
        talk.accept(other);
        line.accept("Welcome");
        helper.assertTrue(!other.getAdvancements().getOrStartProgress(lit).isDone()
                && journal.journal(other).total() == 0, "Progress leaked between players");

        talk.accept(player);
        line.accept("Lit");
        click.accept(1);
        click.accept(0);
        var book = journal.journal(player);
        helper.assertTrue(book.entries().size() == 2 && book.entries().get(0).title().equals("Return")
                && book.entries().get(1).completed(), "Active and completed entries not grouped");
        for (int number : new int[]{2, 1, 2}) {
            journal.act(player, new QuestPage.Action(book.token(), number), (recipient, page) -> pages.add(page));
            helper.assertTrue(pages.getLast().index() == number - 1 && pages.getLast().quest().orElseThrow().title()
                    .equals(book.entries().get(number - 1).title()), "Rapid journal selection lost");
        }
        helper.assertTrue(journal.journal(player).index() == 1, "Journal selection reset on reopen");
        var reopened = journal.journal(player);
        journal.act(player, new QuestPage.Action(reopened.token(), 1), (p, page) -> pages.add(page));
        for (int number : new int[]{0, -1, 3}) {
            journal.act(player, new QuestPage.Action(reopened.token(), number),
                    (p, page) -> helper.fail("Journal accepted a non-entry action"));
        }
        helper.assertTrue(inventory.countItem(Items.TORCH) == 1 && inventory.countItem(Items.EMERALD) == 0,
                "Journal committed a delivery");
        talk.accept(player);
        helper.assertTrue(pages.getLast().status() == QuestPage.Status.DELIVERY, "Expected direct follow-up delivery");
        player.getAdvancements().revoke(lit, "wick");
        helper.assertTrue(journal.markerFor(player, npc).isEmpty(), "Revoked requirement kept delivery marker");
        click.accept(0);
        helper.assertTrue(inventory.countItem(Items.TORCH) == 1 && inventory.countItem(Items.EMERALD) == 0,
                "Revoked requirement allowed delivery");
        player.getAdvancements().award(lit, "wick");
        helper.assertTrue(journal.markerFor(player, npc).orElseThrow().equals(new Signs(null, Quest.Category.MAIN)),
                "Restored advancement did not restore delivery marker");
        talk.accept(player);
        click.accept(0);
        talk.accept(player);
        line.accept("Finished");
        helper.assertTrue(journal.markerFor(player, npc).isEmpty(), "Completed chain still marked");
        helper.assertTrue(pages.getLast().total() == 1 && inventory.countItem(Items.EMERALD) == 1,
                "Completed quest offered again");
        var completed = journal.journal(player);
        helper.assertTrue(completed.status() == QuestPage.Status.COMPLETED && completed.index() == 1
                && completed.quest().orElseThrow().title().equals("Return"), "Selection did not follow reordered quest ID");

        var missing = Identifier.parse("quests_test:missing");
        var invalid = new QuestConditions(Map.of("requires_none", List.of(missing)));
        var branch = new NpcDialogue.Branch(QuestConditions.NONE, "Broken", List.of(missing));
        helper.assertTrue(!invalid.valid(manager, java.util.Set.of())
                && !new NpcDialogue("quests.test.light", "Keeper", List.of(), branch).valid(manager, Map.of()),
                "Missing negative requirement or dangling offer accepted");
        helper.succeed();
    }

    @SuppressWarnings("removal")
    public static void harvest(GameTestHelper helper) {
        var player = helper.makeMockServerPlayerInLevel();
        var npc = helper.spawn(EntityTypes.VILLAGER, 1, 1, 1);
        player.setPos(npc.position().add(0, 0, 1));
        var journal = QuestJournal.of(player);
        var pages = new ArrayList<QuestPage>();
        Supplier<Boolean> talk = () -> QuestJournal.interact(player, npc, InteractionHand.MAIN_HAND,
                (p, page) -> pages.add(page));
        Runnable click = () -> journal.act(player, new QuestPage.Action(pages.getLast().token(), 0),
                (p, page) -> pages.add(page));
        helper.assertTrue(!talk.get(), "Untagged villager intercepted");
        npc.addTag("quests.test.harvest");
        Quests.registerNpcVeto(entity -> entity.entityTags().contains("quests.test.reserved"));
        npc.addTag("quests.test.reserved");
        helper.assertTrue(!talk.get() && Quests.markers(player, npc).isEmpty(), "Reserved NPC intercepted or marked");
        npc.removeTag("quests.test.reserved");
        helper.assertTrue(talk.get() && pages.getLast().status() == QuestPage.Status.OFFER, "Missing offer");
        var quest = pages.getLast().quest().orElseThrow();
        helper.assertTrue(quest.category() == Quest.Category.SIDE, "Uncategorized quest must default to side");
        var data = Quest.CODEC.encodeStart(NbtOps.INSTANCE, quest).getOrThrow().asCompound().orElseThrow();
        data.putString("category", "main");
        var main = Quest.CODEC.parse(NbtOps.INSTANCE, data).getOrThrow();
        helper.assertTrue(main.category() == Quest.Category.MAIN
                && Quest.CODEC.encodeStart(NbtOps.INSTANCE, main).getOrThrow().equals(data), "Main category lost");
        data.putString("category", "unknown");
        helper.assertTrue(Quest.CODEC.parse(NbtOps.INSTANCE, data).isError(), "Invalid category accepted");
        npc.removeTag("quests.test.harvest");
        click.run();
        helper.assertTrue(journal.journal(player).total() == 0, "Accepted after tag removed");
        npc.addTag("quests.test.harvest");
        helper.assertTrue(talk.get(), "Could not reopen");
        click.run();
        var inventory = player.getInventory();
        var named = new ItemStack(Items.WHEAT, 6);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Heirloom"));
        inventory.setItem(1, named);
        inventory.setItem(2, new ItemStack(Items.WHEAT, 4));
        var active = journal.journal(player);
        helper.assertTrue(active.status() == QuestPage.Status.ACTIVE && active.progress() == 4, "Plain count wrong");
        helper.assertTrue(talk.get(), "Delivery missing");
        click.run();
        helper.assertTrue(inventory.countItem(Items.WHEAT) == 10, "Partial delivery consumed items");
        inventory.setItem(3, new ItemStack(Items.WHEAT, 3));
        helper.assertTrue(talk.get(), "Could not deliver");
        player.setPos(npc.position().add(10, 0, 0));
        click.run();
        helper.assertTrue(inventory.countItem(Items.EMERALD) == 0, "Remote delivery");
        player.setPos(npc.position().add(0, 0, 1));
        helper.assertTrue(talk.get(), "Could not return");
        npc.addTag("quests.test.reserved");
        click.run();
        helper.assertTrue(inventory.countItem(Items.WHEAT) == 13, "Vetoed delivery consumed items");
        npc.removeTag("quests.test.reserved");
        helper.assertTrue(talk.get(), "Missing delivery after removing veto");
        var activeHistory = Quests.history(player);
        click.run();
        click.run();
        var id = Identifier.parse("quests_test:harvest");
        helper.assertTrue(Boolean.FALSE.equals(activeHistory.get(id)) && Boolean.TRUE.equals(Quests.history(player).get(id)),
                "History snapshot changed or completion missing");
        inventory.setSelectedSlot(5);
        helper.assertTrue(inventory.countItem(Items.WHEAT) == 7 && named.getCount() == 6, "Wrong wheat consumed");
        helper.assertTrue(inventory.countItem(Items.EMERALD) == 2 && inventory.countItem(Items.BREAD) == 3,
                "Missing or repeated payout");
        helper.assertTrue(!talk.get(), "Completed quest intercepted villager");
        var saved = QuestJournal.CODEC.encodeStart(NbtOps.INSTANCE, journal).getOrThrow();
        var restored = QuestJournal.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow();
        helper.assertTrue(QuestJournal.CODEC.encodeStart(NbtOps.INSTANCE, restored).getOrThrow().equals(saved)
                && journal.journal(player).status() == QuestPage.Status.COMPLETED, "Completion not saved");
        helper.succeed();
    }
}
