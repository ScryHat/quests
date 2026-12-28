package com.scryhat.quests;

import com.scryhat.quests.client.QuestMarkers;
import com.scryhat.quests.client.QuestScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public final class QuestsFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(QuestMarkerPayload.TYPE, (snapshot, context) ->
                context.client().execute(() -> QuestMarkers.update(snapshot.markers())));
        ClientPlayNetworking.registerGlobalReceiver(QuestPage.TYPE, (page, context) ->
                context.client().execute(() -> QuestScreen.open(page, ClientPlayNetworking::send)));
    }
}
