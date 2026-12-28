package com.scryhat.quests;

import net.fabricmc.api.ModInitializer;

public final class QuestsFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        Quests.initialize();
    }
}
