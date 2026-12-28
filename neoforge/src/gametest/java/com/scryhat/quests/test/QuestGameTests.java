package com.scryhat.quests.test;

import com.scryhat.quests.QuestScenarios;
import com.scryhat.quests.Quests;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Consumer;

@Mod(Quests.MOD_ID)
public final class QuestGameTests {
    public QuestGameTests(IEventBus bus) {
        DeferredRegister<Consumer<GameTestHelper>> tests =
                DeferredRegister.create(BuiltInRegistries.TEST_FUNCTION, "scryhat_quests_test");
        tests.register("tracking", () -> QuestScenarios::trackedQuestMarkers);
        tests.register("signs", () -> QuestScenarios::offerAndDeliveryMarkers);
        tests.register("journal", () -> QuestScenarios::journalSummaries);
        tests.register("chain", () -> QuestScenarios::dialogueChain);
        tests.register("harvest", () -> QuestScenarios::harvest);
        tests.register(bus);
        bus.addListener((RegisterGameTestsEvent event) -> {
            var environment = event.registerEnvironment(Identifier.parse("scryhat_quests_test:empty"));
            var data = new TestData<>(environment, Identifier.withDefaultNamespace("empty"), 90, 0, true);
            tests.getEntries().forEach(test ->
                    event.registerTest(test.getId(), new FunctionGameTestInstance(test.getKey(), data)));
        });
    }
}
