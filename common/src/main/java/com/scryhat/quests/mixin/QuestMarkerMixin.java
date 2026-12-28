package com.scryhat.quests.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.scryhat.quests.client.QuestMarkers;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
abstract class QuestMarkerMixin {
    @Inject(method = "extractRenderState", at = @At("RETURN"))
    private void scryhatQuests$extract(Entity entity, EntityRenderState state, float partial, CallbackInfo ci) {
        ((QuestMarkers.State) state).scryhatQuests$signs(QuestMarkers.signs(entity));
    }

    @Inject(method = "submit", at = @At("TAIL"))
    private void scryhatQuests$submit(EntityRenderState state, PoseStack pose, SubmitNodeCollector collector,
                                     CameraRenderState camera, CallbackInfo ci) {
        var signs = ((QuestMarkers.State) state).scryhatQuests$signs();
        if (signs == null || state.isInvisible) return;
        double height = state.boundingBoxHeight + 0.18;
        if (state.nameTagAttachment != null && (state.nameTag != null || state.scoreText != null)) {
            height = Math.max(height, state.nameTagAttachment.y + 0.62 + (state.scoreText == null ? 0 : 0.26));
        }
        pose.pushPose();
        pose.translate(0, height, 0);
        pose.mulPose(camera.orientation);
        float scale = (float) Math.clamp(Math.sqrt(state.distanceToCameraSq) * 0.0026, 0.035, 0.075);
        pose.scale(scale, scale, scale);
        QuestMarkers.submit(signs, pose, collector);
        pose.popPose();
    }
}
