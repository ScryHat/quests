package com.scryhat.quests;

import com.scryhat.quests.client.QuestMarkers;
import com.scryhat.quests.client.QuestScreen;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

final class QuestsNeoForgeClient {
    static void updateMarkers(QuestMarkerPayload snapshot) {
        QuestMarkers.update(snapshot.markers());
    }

    static void open(QuestPage page) {
        QuestScreen.open(page, ClientPacketDistributor::sendToServer);
    }
}
