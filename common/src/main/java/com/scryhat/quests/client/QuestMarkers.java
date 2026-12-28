package com.scryhat.quests.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.scryhat.quests.Quest;
import com.scryhat.quests.QuestMarkerPayload.Signs;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

public final class QuestMarkers {
    private static final Component OFFER = Component.literal("!").withStyle(net.minecraft.ChatFormatting.BOLD);
    private static final Component DELIVERY = Component.literal("?").withStyle(net.minecraft.ChatFormatting.BOLD);
    private static final Map<ClientLevel, Map<UUID, Signs>> snapshots = new WeakHashMap<>();

    private QuestMarkers() {}

    public static void update(Map<UUID, Signs> markers) {
        snapshots.clear();
        var level = Minecraft.getInstance().level;
        if (level != null && !markers.isEmpty()) snapshots.put(level, Map.copyOf(markers));
    }

    public static Signs signs(Entity entity) {
        if (!(entity instanceof Mob) || !entity.isAlive() || entity.isInvisible()) return null;
        var markers = snapshots.get(entity.level());
        return markers == null ? null : markers.get(entity.getUUID());
    }

    public static void submit(Signs signs, PoseStack pose, SubmitNodeCollector collector) {
        var icons = QuestSkin.markers();
        if (icons == null) {
            pose.pushPose();
            pose.scale(1.7f, -1.7f, 1.7f);
            if (signs.offer() != null) glyph(pose, collector, OFFER, signs.offer(), signs.delivery() == null ? 0 : -4);
            if (signs.delivery() != null) glyph(pose, collector, DELIVERY, signs.delivery(), signs.offer() == null ? 0 : 3);
            pose.popPose();
            return;
        }
        collector.submitCustomGeometry(pose, RenderTypes.entityTranslucentEmissive(icons, false), (matrix, buffer) -> {
            if (signs.offer() != null) icon(matrix, buffer, signs.offer(), 0, signs.delivery() == null ? 0 : -6);
            if (signs.delivery() != null) icon(matrix, buffer, signs.delivery(), 0.5f, signs.offer() == null ? 0 : 5);
        });
    }

    private static void glyph(PoseStack pose, SubmitNodeCollector collector, Component symbol, Quest.Category category, int center) {
        float x = center - Minecraft.getInstance().font.width(symbol) / 2f;
        collector.submitText(pose, x, -9, symbol.getVisualOrderText(), true, Font.DisplayMode.NORMAL,
                LightCoordsUtil.FULL_BRIGHT, category == Quest.Category.MAIN ? 0xffffdc60 : 0xff51b4d0, 0, 0);
    }

    private static void icon(PoseStack.Pose pose, VertexConsumer buffer, Quest.Category category, float u, int center) {
        float v = category == Quest.Category.MAIN ? 0 : 0.5f;
        vertex(pose, buffer, center - 8, 0, u, v + 0.5f);
        vertex(pose, buffer, center + 8, 0, u + 0.5f, v + 0.5f);
        vertex(pose, buffer, center + 8, 16, u + 0.5f, v);
        vertex(pose, buffer, center - 8, 16, u, v);
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer buffer, int x, int y, float u, float v) {
        buffer.addVertex(pose, x, y, 0).setColor(-1).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(pose, 0, 0, 1);
    }

    public interface State {
        Signs scryhatQuests$signs();
        void scryhatQuests$signs(Signs signs);
    }
}
