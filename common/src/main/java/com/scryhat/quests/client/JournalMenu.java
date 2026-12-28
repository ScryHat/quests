package com.scryhat.quests.client;

import com.scryhat.quests.Quest;
import com.scryhat.quests.QuestPage;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractScrollArea;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

final class JournalMenu extends AbstractScrollArea {
    private static final int ROW = 16;
    private record Row(String title, int index) {}
    private final List<Row> rows = new ArrayList<>();
    private final Font font;
    private final IntConsumer select;
    private final int selected;
    private final int count;

    JournalMenu(Font font, int x, int y, int width, int height, QuestPage page, double scroll, IntConsumer select) {
        super(x, y, width, height / ROW * ROW, Component.literal("Quest journal"), defaultSettings(ROW * 2));
        this.font = font;
        this.select = select;
        selected = page.index();
        count = page.entries().size();
        int selectedRow = 0;
        for (String group : List.of("Main", "Side", "Completed")) {
            rows.add(new Row(group, -1));
            for (int i = 0; i < count; i++) {
                var entry = page.entries().get(i);
                String section = entry.completed() ? "Completed" : entry.category() == Quest.Category.MAIN ? "Main" : "Side";
                if (!section.equals(group)) continue;
                if (i == selected) selectedRow = rows.size();
                rows.add(new Row(entry.title(), i));
            }
        }
        setScrollAmount(Math.clamp(scroll, (selectedRow + 1) * ROW - getHeight(), Math.max(0, selectedRow - 1) * ROW));
    }

    @Override
    protected int contentHeight() {
        return rows.size() * ROW;
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        if (updateScrolling(event)) return;
        int row = ((int) event.y() - getY() + (int) scrollAmount()) / ROW;
        if (row < rows.size()) choose(rows.get(row).index());
    }

    private void choose(int index) {
        if (index >= 0 && index < count && index != selected) select.accept(index);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int step = Math.max(1, getHeight() / ROW - 1);
        switch (event.key()) {
            case GLFW.GLFW_KEY_UP -> choose(selected - 1);
            case GLFW.GLFW_KEY_DOWN -> choose(selected + 1);
            case GLFW.GLFW_KEY_HOME -> choose(0);
            case GLFW.GLFW_KEY_END -> choose(count - 1);
            case GLFW.GLFW_KEY_PAGE_UP -> choose(Math.max(0, selected - step));
            case GLFW.GLFW_KEY_PAGE_DOWN -> choose(Math.min(count - 1, selected + step));
            default -> { return false; }
        }
        return true;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mx, int my, float partial) {
        int left = getX(), right = scrollable() ? scrollBarX() - 2 : getRight();
        int available = right - left - 8;
        int offset = (int) scrollAmount();
        g.enableScissor(left, getY(), getRight(), getBottom());
        for (int i = offset / ROW; i < rows.size(); i++) {
            int top = getY() + i * ROW - offset;
            if (top >= getBottom()) break;
            var row = rows.get(i);
            if (row.index() < 0) {
                var label = Component.literal(row.title()).withStyle(ChatFormatting.BOLD);
                g.text(font, label, left + 2, top + 4, 0xff503622, false);
                int rule = left + 6 + font.width(label);
                if (rule < right) g.fill(rule, top + 8, right, top + 9, 0xffbb8b4a);
                continue;
            }
            boolean hover = isHovered() && mx < right && my >= top && my < top + ROW;
            boolean current = row.index() == selected;
            if (current || hover) {
                g.fill(left, top, right, top + ROW - 1, current ? 0xff35636b : 0xffe3bf85);
                if (current && isFocused()) g.outline(left, top, right - left, ROW - 1, 0xff78a5a4);
            }
            String name = row.title();
            if (font.width(name) > available) {
                if (hover) g.setTooltipForNextFrame(font.split(Component.literal(name), 150), mx, my);
                name = font.plainSubstrByWidth(name, available - font.width("...")) + "...";
            }
            g.text(font, name, left + 4, top + 4, current ? 0xfffff9e9 : 0xff503622, false);
        }
        if (scrollable()) {
            g.fill(scrollBarX() + 2, getY(), getRight() - 1, getBottom(), 0xffdbab5d);
            g.fill(scrollBarX() + 1, scrollBarY(), getRight(), scrollBarY() + scrollerHeight(), 0xff35636b);
        }
        g.disableScissor();
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
        output.add(NarratedElementType.POSITION, Component.literal((selected + 1) + " / " + count));
        output.add(NarratedElementType.USAGE, Component.literal("Use up and down to select a quest. Tab to the details."));
    }
}
