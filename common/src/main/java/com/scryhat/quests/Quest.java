package com.scryhat.quests;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

public record Quest(String title, String description, String npcTag, Goods objective, List<Goods> rewards, Category category,
                    QuestConditions conditions, List<Identifier> grantAdvancements) {
    public enum Category implements StringRepresentable {
        SIDE, MAIN;

        static final StreamCodec<ByteBuf, Category> STREAM_CODEC = ByteBufCodecs.BOOL
                .map(main -> main ? MAIN : SIDE, category -> category == MAIN);

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public static final Codec<Quest> CODEC = RecordCodecBuilder.create(i -> i.group(
            text(128).fieldOf("title").forGetter(Quest::title),
            text(4096).fieldOf("description").forGetter(Quest::description),
            text(128).fieldOf("npc_tag").forGetter(Quest::npcTag),
            Goods.CODEC.fieldOf("objective").forGetter(Quest::objective),
            Goods.CODEC.listOf(1, 3).fieldOf("rewards").forGetter(Quest::rewards),
            StringRepresentable.fromEnum(Category::values).optionalFieldOf("category", Category.SIDE).forGetter(Quest::category),
            QuestConditions.CODEC.optionalFieldOf("conditions", QuestConditions.NONE).forGetter(Quest::conditions),
            Identifier.CODEC.listOf().optionalFieldOf("grant_advancements", List.of()).forGetter(Quest::grantAdvancements)
    ).apply(i, Quest::new));

    static Codec<String> text(int limit) {
        return Codec.string(1, limit).validate(s -> s.isBlank()
                ? DataResult.error(() -> "Expected nonblank quest text") : DataResult.success(s));
    }

    public record Goods(Item item, int count) {
        static final Codec<Goods> CODEC = RecordCodecBuilder.create(i -> i.group(
                BuiltInRegistries.ITEM.byNameCodec().validate(item -> item == Items.AIR
                        ? DataResult.error(() -> "Quest item cannot be air") : DataResult.success(item))
                        .fieldOf("item").forGetter(Goods::item),
                Codec.intRange(1, 2304).fieldOf("count").forGetter(Goods::count)
        ).apply(i, Goods::new));

        public ItemStack stack() {
            return item.getDefaultInstance().copyWithCount(count);
        }
    }
}
