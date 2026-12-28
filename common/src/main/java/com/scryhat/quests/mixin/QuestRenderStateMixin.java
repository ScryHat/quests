package com.scryhat.quests.mixin;

import com.scryhat.quests.QuestMarkerPayload.Signs;
import com.scryhat.quests.client.QuestMarkers;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(EntityRenderState.class)
abstract class QuestRenderStateMixin implements QuestMarkers.State {
    @Unique private Signs scryhatQuests$marker;

    @Override
    public Signs scryhatQuests$signs() {
        return scryhatQuests$marker;
    }

    @Override
    public void scryhatQuests$signs(Signs signs) {
        scryhatQuests$marker = signs;
    }
}
