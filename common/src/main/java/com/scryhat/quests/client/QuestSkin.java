package com.scryhat.quests.client;

import com.scryhat.quests.Quests;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/** Optional client resource override, installed by a host during client setup. */
public final class QuestSkin {
    private static volatile QuestSkin current = new QuestSkin();
    private final Identifier paper, ribbon, tab, main, side, markers;

    private QuestSkin() {
        paper = Identifier.fromNamespaceAndPath(Quests.MOD_ID, "quest/parchment");
        ribbon = tab = main = side = markers = null;
    }

    private QuestSkin(String namespace) {
        paper = Identifier.fromNamespaceAndPath(namespace, "quest/paper");
        ribbon = Identifier.fromNamespaceAndPath(namespace, "quest/ribbon");
        tab = Identifier.fromNamespaceAndPath(namespace, "quest/tab");
        main = Identifier.fromNamespaceAndPath(namespace, "quest/main");
        side = Identifier.fromNamespaceAndPath(namespace, "quest/side");
        markers = Identifier.fromNamespaceAndPath(namespace, "textures/entity/quest_markers.png");
    }

    public static void useNamespace(String namespace) {
        current = new QuestSkin(namespace);
    }

    static Identifier markers() {
        return current.markers;
    }

    static void paper(GuiGraphicsExtractor g, int x, int y, int width, int height) {
        g.blitSprite(RenderPipelines.GUI_TEXTURED, current.paper, x, y, width, height);
    }

    static void banner(GuiGraphicsExtractor g, int x, int y, int width, int height, int center) {
        if (current.ribbon != null) {
            g.blitSprite(RenderPipelines.GUI_TEXTURED, current.ribbon, x, y, width, height);
            g.blitSprite(RenderPipelines.GUI_TEXTURED, current.tab, center - 45, y - 5, 90, 15);
            return;
        }
        g.fill(x, y, x + width, y + height - 4, 0xff35636b);
        g.fill(center - 45, y - 5, center + 45, y + 10, 0xfff3dfb6);
    }

    static void diamond(GuiGraphicsExtractor g, boolean main, int x, int y) {
        var sprite = main ? current.main : current.side;
        if (sprite != null) {
            g.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, x, y, 11, 11);
            return;
        }
        for (int row = -5; row <= 5; row++) {
            int inset = Math.abs(row);
            g.fill(x + inset, y + 5 + row, x + 11 - inset, y + 6 + row, main ? 0xffaf7014 : 0xff226785);
        }
    }
}
