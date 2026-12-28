package com.scryhat.quests;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

public final class QuestGameTests {
    @GameTest
    public void tracking(GameTestHelper helper) {
        QuestScenarios.trackedQuestMarkers(helper);
    }

    @GameTest
    public void signs(GameTestHelper helper) {
        QuestScenarios.offerAndDeliveryMarkers(helper);
    }

    @GameTest
    public void journal(GameTestHelper helper) {
        QuestScenarios.journalSummaries(helper);
    }

    @GameTest
    public void chain(GameTestHelper helper) {
        QuestScenarios.dialogueChain(helper);
    }

    @GameTest
    public void harvest(GameTestHelper helper) {
        QuestScenarios.harvest(helper);
    }
}
