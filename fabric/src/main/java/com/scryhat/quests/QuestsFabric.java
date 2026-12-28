package com.scryhat.quests;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;

public final class QuestsFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        var markers = new QuestMarkerSync();
        PayloadTypeRegistry.clientboundPlay().register(QuestMarkerPayload.TYPE, QuestMarkerPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(QuestPage.TYPE, QuestPage.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(QuestPage.Action.TYPE, QuestPage.Action.CODEC);
        EntityTrackingEvents.START_TRACKING.register(markers::start);
        EntityTrackingEvents.STOP_TRACKING.register(markers::stop);
        ServerTickEvents.END_SERVER_TICK.register(server -> markers.tick(server,
                player -> supported(player) && ServerPlayNetworking.canSend(player, QuestMarkerPayload.TYPE),
                ServerPlayNetworking::send));
        ServerPlayNetworking.registerGlobalReceiver(QuestPage.Action.TYPE, (action, context) ->
                context.server().execute(() -> QuestJournal.of(context.player()).act(
                        context.player(), action, ServerPlayNetworking::send)));
        CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) ->
                QuestJournal.register(dispatcher, QuestsFabric::supported, ServerPlayNetworking::send));
        UseEntityCallback.EVENT.register((player, world, hand, target, hit) ->
                player instanceof ServerPlayer server && supported(server)
                        && QuestJournal.interact(server, target, hand, ServerPlayNetworking::send)
                        ? InteractionResult.SUCCESS : InteractionResult.PASS);
    }

    private static boolean supported(ServerPlayer player) {
        return player.connection != null && ServerPlayNetworking.canSend(player, QuestPage.TYPE);
    }
}
