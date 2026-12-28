package com.scryhat.quests;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Optional;

public record QuestPage(long token, int index, int total, Optional<Quest> quest, int progress, Status status,
                        Optional<Dialogue> dialogue, List<Entry> entries)
        implements CustomPacketPayload {
    public enum Status { OFFER, DELIVERY, ACTIVE, COMPLETED, DIALOGUE }

    public record Dialogue(String speaker, String text) {
        private static final StreamCodec<RegistryFriendlyByteBuf, Dialogue> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(128), Dialogue::speaker,
                ByteBufCodecs.stringUtf8(4096), Dialogue::text, Dialogue::new);
    }

    public record Entry(Identifier id, String title, Quest.Category category, boolean completed) {
        private static final StreamCodec<RegistryFriendlyByteBuf, Entry> CODEC = StreamCodec.composite(
                Identifier.STREAM_CODEC, Entry::id,
                ByteBufCodecs.stringUtf8(128), Entry::title,
                Quest.Category.STREAM_CODEC, Entry::category,
                ByteBufCodecs.BOOL, Entry::completed, Entry::new);
    }

    public static final Type<QuestPage> TYPE = new Type<>(id("quest_page_v3"));
    public static final StreamCodec<RegistryFriendlyByteBuf, QuestPage> CODEC = StreamCodec.composite(
            ByteBufCodecs.LONG, QuestPage::token,
            ByteBufCodecs.VAR_INT, QuestPage::index,
            ByteBufCodecs.VAR_INT, QuestPage::total,
            ByteBufCodecs.optional(ByteBufCodecs.fromCodec(Quest.CODEC)), QuestPage::quest,
            ByteBufCodecs.VAR_INT, QuestPage::progress,
            ByteBufCodecs.VAR_INT.map(i -> Status.values()[i], Status::ordinal), QuestPage::status,
            ByteBufCodecs.optional(Dialogue.CODEC), QuestPage::dialogue,
            Entry.CODEC.apply(ByteBufCodecs.list()), QuestPage::entries,
            QuestPage::new);

    static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(Quests.MOD_ID, path);
    }

    @Override public Type<QuestPage> type() { return TYPE; }

    // Journal: one-based entry number. NPC: previous/next (-1/+1), accept or deliver (0).
    public record Action(long token, int direction) implements CustomPacketPayload {
        public static final Type<Action> TYPE = new Type<>(id("quest_action"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Action> CODEC = StreamCodec.composite(
                ByteBufCodecs.LONG, Action::token, ByteBufCodecs.VAR_INT, Action::direction, Action::new);

        @Override public Type<Action> type() { return TYPE; }
    }
}
