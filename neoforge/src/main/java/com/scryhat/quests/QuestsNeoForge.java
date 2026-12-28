package com.scryhat.quests;

import net.neoforged.fml.common.Mod;

@Mod(Quests.MOD_ID)
public final class QuestsNeoForge {
    public QuestsNeoForge() {
        Quests.initialize();
    }
}
