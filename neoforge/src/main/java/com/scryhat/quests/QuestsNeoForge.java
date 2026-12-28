package com.scryhat.quests;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

@Mod(Quests.MOD_ID)
public final class QuestsNeoForge {
    public QuestsNeoForge(IEventBus bus) {
        bus.addListener(this::registerPackets);
        var markers = new QuestMarkerSync();
        NeoForge.EVENT_BUS.addListener((PlayerEvent.StartTracking event) -> {
            if (event.getEntity() instanceof ServerPlayer player) markers.start(event.getTarget(), player);
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.StopTracking event) -> {
            if (event.getEntity() instanceof ServerPlayer player) markers.stop(event.getTarget(), player);
        });
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> markers.tick(event.getServer(),
                player -> supported(player) && player.connection.hasChannel(QuestMarkerPayload.TYPE),
                PacketDistributor::sendToPlayer));
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent event) ->
                QuestJournal.register(event.getDispatcher(), QuestsNeoForge::supported, PacketDistributor::sendToPlayer));
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.EntityInteract event) -> {
            if (event.getEntity() instanceof ServerPlayer player && supported(player) && QuestJournal.interact(
                    player, event.getTarget(), event.getHand(), PacketDistributor::sendToPlayer)) {
                event.setCancellationResult(InteractionResult.SUCCESS);
                event.setCanceled(true);
            }
        });
    }

    private static boolean supported(ServerPlayer player) {
        return player.connection != null && player.connection.hasChannel(QuestPage.TYPE);
    }

    private void registerPackets(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToClient(QuestMarkerPayload.TYPE, QuestMarkerPayload.CODEC, (snapshot, context) ->
                context.enqueueWork(() -> QuestsNeoForgeClient.updateMarkers(snapshot)));
        registrar.playToServer(QuestPage.Action.TYPE, QuestPage.Action.CODEC, (action, context) ->
                context.enqueueWork(() -> {
                    var player = (ServerPlayer) context.player();
                    QuestJournal.of(player).act(player, action, PacketDistributor::sendToPlayer);
                }));
        registrar.playToClient(QuestPage.TYPE, QuestPage.CODEC, (page, context) ->
                context.enqueueWork(() -> QuestsNeoForgeClient.open(page)));
    }
}
