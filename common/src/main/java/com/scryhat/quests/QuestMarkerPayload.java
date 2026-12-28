package com.scryhat.quests;

import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public record QuestMarkerPayload(Map<UUID, Signs> markers) implements CustomPacketPayload {
    public record Signs(Quest.Category offer, Quest.Category delivery) {
        private static final StreamCodec<RegistryFriendlyByteBuf, Signs> CODEC = StreamCodec.composite(
                ByteBufCodecs.optional(Quest.Category.STREAM_CODEC), signs -> Optional.ofNullable(signs.offer()),
                ByteBufCodecs.optional(Quest.Category.STREAM_CODEC), signs -> Optional.ofNullable(signs.delivery()),
                (offer, delivery) -> new Signs(offer.orElse(null), delivery.orElse(null)));
    }

    static final int LIMIT = 512;
    public static final Type<QuestMarkerPayload> TYPE = new Type<>(QuestPage.id("quest_markers_v2"));
    public static final StreamCodec<RegistryFriendlyByteBuf, QuestMarkerPayload> CODEC =
            ByteBufCodecs.<RegistryFriendlyByteBuf, UUID, Signs, Map<UUID, Signs>>map(
                    HashMap::new, UUIDUtil.STREAM_CODEC, Signs.CODEC, LIMIT)
                    .map(QuestMarkerPayload::new, QuestMarkerPayload::markers);

    public QuestMarkerPayload {
        markers = Map.copyOf(markers);
    }

    @Override public Type<QuestMarkerPayload> type() { return TYPE; }
}
