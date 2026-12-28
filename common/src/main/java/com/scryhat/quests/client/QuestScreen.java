package com.scryhat.quests.client;

import com.scryhat.quests.Quest;
import com.scryhat.quests.QuestPage;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

public final class QuestScreen extends Screen {
    private static final int INK = 0xff503622;
    private static final int GOLD = 0xffdbab5d;
    private static final int TEAL = 0xff26555c;
    private final QuestPage page;
    private final Consumer<QuestPage.Action> send;
    private JournalMenu menu;
    private int menuWidth;
    private double menuScroll;
    private int x, y, w, h, scroll, maxScroll;
    private int dragOffset = -1;
    private final List<Button> actions = new ArrayList<>();
    private List<FormattedCharSequence> lines = List.of();
    private List<Component> titles;
    private boolean truncated;
    private float titleScale;

    private QuestScreen(QuestPage page, Consumer<QuestPage.Action> send) {
        super(Component.literal(page.dialogue().map(QuestPage.Dialogue::speaker)
                .or(() -> page.quest().map(Quest::title)).orElse("Quest Journal")));
        this.page = page;
        this.send = send;
    }

    public static void open(QuestPage page, Consumer<QuestPage.Action> send) {
        var gui = Minecraft.getInstance().gui;
        var screen = new QuestScreen(page, send);
        if (gui.screen() instanceof QuestScreen old && old.menu != null && old.page.entries().equals(page.entries())) {
            screen.menuScroll = old.menu.scrollAmount();
        }
        gui.setScreen(screen);
    }

    @Override
    public boolean isPauseScreen() { return false; }

    private String category() {
        if (page.status() == QuestPage.Status.DELIVERY) return "DELIVERY";
        if (page.status() == QuestPage.Status.DIALOGUE) return "DIALOGUE";
        return page.quest().map(q -> q.category() == Quest.Category.MAIN ? "MAIN QUEST" : "SIDE QUEST").orElse("JOURNAL");
    }

    private String status() {
        return switch (page.status()) {
            case OFFER, DIALOGUE -> "";
            case DELIVERY -> "QUEST DELIVERY";
            case ACTIVE -> page.total() == 0 ? "JOURNAL" : "JOURNAL • ACTIVE";
            case COMPLETED -> "JOURNAL • COMPLETED";
        };
    }

    private String action() {
        return switch (page.status()) {
            case OFFER -> "Accept";
            case DELIVERY -> "Deliver";
            case DIALOGUE -> switch (page.total()) {
                case 0, 1 -> "Close";
                case 2 -> "View quest";
                default -> "View quests";
            };
            default -> "Close";
        };
    }

    private String objective(Quest quest) {
        return "Deliver " + quest.objective().stack().getHoverName().getString()
                + "  " + page.progress() + " / " + quest.objective().count();
    }

    @Override
    public Component getNarrationMessage() {
        var text = Component.literal(category() + ". " + status() + " ").append(title);
        page.dialogue().ifPresent(d -> text.append(". ").append(d.text()));
        page.quest().ifPresent(q -> {
            if (page.status() == QuestPage.Status.DELIVERY) {
                text.append(". " + q.title() + ". " + objective(q));
                return;
            }
            text.append(". Rewards: ");
            q.rewards().forEach(r -> text.append(r.count() + " ").append(r.stack().getHoverName()).append(". "));
            text.append(q.description()).append(". " + objective(q));
        });
        return text;
    }

    @Override
    protected void init() {
        boolean journal = page.status() == QuestPage.Status.ACTIVE || page.status() == QuestPage.Status.COMPLETED;
        menuWidth = journal ? Math.clamp(width / 3, 104, 164) : 0;
        w = Math.min(width - menuWidth - 8, Math.clamp(height * 3 / 4, 236, 298));
        h = Math.min(height - 8, 370);
        x = (width - w + menuWidth) / 2;
        y = (height - h) / 2;
        if (!page.entries().isEmpty()) {
            if (menu != null) menuScroll = menu.scrollAmount();
            menu = addWidget(new JournalMenu(font, x - menuWidth + 13, y + 33, menuWidth - 26, h - 48,
                    page, menuScroll, index -> request(index + 1)));
        }
        layoutTitle();
        var body = page.dialogue().map(QuestPage.Dialogue::text).or(() -> page.quest().map(Quest::description))
                .orElse("No quests yet. Talk to a quest giver with an empty hand.");
        lines = font.split(Component.literal(body), w - 60);
        int footer = page.status() == QuestPage.Status.DELIVERY ? 64 : 54;
        maxScroll = Math.max(0, titlePadding() + bodyOffset() + lines.size() * 11 + footer - h);
        actions.clear();
        dragOffset = -1;
        boolean viewQuests = page.status() == QuestPage.Status.DIALOGUE && page.total() > 1;
        var primary = button(action(), x + w / 2 - 54, 108, () -> {
            if (viewQuests) {
                request(1);
                return;
            }
            onClose();
            if (page.status() == QuestPage.Status.OFFER || page.status() == QuestPage.Status.DELIVERY) request(0);
        });
        if (page.status() == QuestPage.Status.DELIVERY) {
            primary.active = page.progress() >= page.quest().orElseThrow().objective().count();
        }
        if (!journal && page.index() > 0) button("<", x + 14, 24, () -> request(-1));
        if (!journal && !viewQuests && page.index() + 1 < page.total()) button(">", x + w - 38, 24, () -> request(1));
        scrollTo(scroll);
    }

    @Override
    protected void setInitialFocus() {
        if (menu != null) setInitialFocus(menu);
        else super.setInitialFocus();
    }

    private void layoutTitle() {
        int available = w - 84;
        var full = Component.literal(title.getString().toUpperCase(Locale.ROOT)).withStyle(ChatFormatting.BOLD);
        var wrapped = font.splitIgnoringLanguage(full, available);
        truncated = wrapped.size() > 2;
        if (wrapped.size() <= 1) {
            titles = List.of(full);
            titleScale = Math.min(1.5f, (float) available / Math.max(1, font.width(full)));
            return;
        }
        titleScale = 1;
        var first = Component.literal(wrapped.getFirst().getString()).withStyle(ChatFormatting.BOLD);
        var second = Component.literal(wrapped.get(1).getString()).withStyle(ChatFormatting.BOLD);
        if (truncated) {
            var dots = Component.literal("...").withStyle(ChatFormatting.BOLD);
            var prefix = font.substrByWidth(second, available - font.width(dots));
            second = Component.literal(prefix.getString().stripTrailing()).withStyle(ChatFormatting.BOLD).append(dots);
        }
        titles = List.of(first, second);
    }

    private void request(int direction) {
        send.accept(new QuestPage.Action(page.token(), direction));
    }

    private int contentBottom() {
        return y + h + maxScroll - scroll;
    }

    private int bodyOffset() {
        return switch (page.status()) {
            case DIALOGUE -> 76;
            case DELIVERY -> 84;
            default -> 110;
        };
    }

    private void scrollTo(int offset) {
        scroll = Math.clamp(offset, 0, maxScroll);
        if (scroll < maxScroll && getFocused() != null && getFocused() != menu) clearFocus();
        for (var button : actions) {
            button.setY(contentBottom() - 34);
            button.visible = button.getY() < y + h - 11;
        }
    }

    private int titlePadding() {
        return titles.size() == 2 ? 6 : 0;
    }

    private int trackTop() {
        return y + 64 + titlePadding();
    }

    private int trackHeight() {
        return y + h - 42 - trackTop();
    }

    private int thumbHeight() {
        return Math.max(12, trackHeight() * trackHeight() / (trackHeight() + maxScroll));
    }

    private int thumbTop() {
        return trackTop() + scroll * (trackHeight() - thumbHeight()) / maxScroll;
    }

    private void dragTo(double mouseY) {
        scrollTo((int) Math.round((mouseY - trackTop() - dragOffset) * maxScroll / (trackHeight() - thumbHeight())));
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (menu != null && menu.isMouseOver(event.x(), event.y())) return super.mouseClicked(event, doubleClick);
        if (maxScroll > 0 && event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT
                && event.x() >= x + w - 18 && event.x() < x + w - 11
                && event.y() >= trackTop() && event.y() < y + h - 42) {
            int offset = (int) event.y() - thumbTop();
            dragOffset = offset >= 0 && offset < thumbHeight() ? offset : thumbHeight() / 2;
            dragTo(event.y());
            return true;
        }
        return event.y() >= trackTop() - 2 && event.y() < y + h - 11 && super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (dragOffset < 0) return super.mouseDragged(event, dx, dy);
        dragTo(event.y());
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        dragOffset = -1;
        return super.mouseReleased(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (menu != null && menu.isFocused() && menu.keyPressed(event)) return true;
        if (maxScroll == 0) return super.keyPressed(event);
        switch (event.key()) {
            case GLFW.GLFW_KEY_UP -> scrollTo(scroll - 11);
            case GLFW.GLFW_KEY_DOWN -> scrollTo(scroll + 11);
            case GLFW.GLFW_KEY_PAGE_UP -> scrollTo(scroll - trackHeight());
            case GLFW.GLFW_KEY_PAGE_DOWN -> scrollTo(scroll + trackHeight());
            case GLFW.GLFW_KEY_HOME -> scrollTo(0);
            case GLFW.GLFW_KEY_END -> scrollTo(maxScroll);
            case GLFW.GLFW_KEY_TAB -> {
                scrollTo(maxScroll);
                return super.keyPressed(event);
            }
            default -> { return super.keyPressed(event); }
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        if (menu != null && mx >= x - menuWidth && mx < x && my >= y && my < y + h)
            return menu.mouseScrolled(mx, my, horizontal, vertical);
        if (maxScroll == 0 || vertical == 0) return false;
        scrollTo(scroll - (int) Math.signum(vertical) * 33);
        return true;
    }

    private Button button(String label, int left, int size, Runnable action) {
        var message = Component.literal(label).withStyle(ChatFormatting.BOLD);
        var button = new Button(left, 0, size, 19, message,
                ignored -> action.run(), narration -> narration.get()) {
            @Override
            protected void extractContents(GuiGraphicsExtractor g, int mx, int my, float partial) {
                int top = getY();
                int fill = !active ? 0xff536260 : isHoveredOrFocused() ? 0xff49848b : 0xff35636b;
                clippedBox(g, left, top, size, 19, 0xff172f34);
                clippedBox(g, left + 1, top + 1, size - 2, 17, fill);
                g.fill(left + 2, top + 1, left + size - 2, top + 2, active ? 0xff78a5a4 : 0xff788785);
                g.fill(left + 2, top + 17, left + size - 2, top + 18, 0xff203e43);
                int labelX = left + size / 2 - font.width(getMessage()) / 2;
                g.text(font, getMessage(), labelX + 1, top + 7, 0xff172e33, false);
                g.text(font, getMessage(), labelX, top + 6, active ? 0xfffff9e9 : 0xffb4bfbc, false);
            }
        };
        actions.add(button);
        return addRenderableWidget(button);
    }

    private static void clippedBox(GuiGraphicsExtractor g, int x, int y, int width, int height, int color) {
        g.fill(x + 1, y, x + width - 1, y + height, color);
        g.fill(x, y + 1, x + width, y + height - 1, color);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float partial) {
        if (menuWidth > 0) {
            int left = x - menuWidth;
            QuestSkin.paper(g, left, y, menuWidth, h);
            g.fill(left + 11, y + 12, x - 11, y + 29, TEAL);
            g.centeredText(font, Component.literal("JOURNAL").withStyle(ChatFormatting.BOLD), left + menuWidth / 2, y + 17, 0xfffff9e9);
            if (menu != null) menu.extractRenderState(g, mx, my, partial);
            else g.centeredText(font, "No quests", left + menuWidth / 2, y + 40, INK);
        }
        header(g);
        if (truncated && mx >= x + 19 && mx < x + w - 19 && my >= y + 21 && my < y + 52 + titlePadding())
            g.setTooltipForNextFrame(font.split(title, Math.min(w, width / 2 - 20)), mx, my);
        g.enableScissor(x + 11, trackTop() - 2, x + w - 11, y + h - 11);
        int top = y + titlePadding() - scroll;
        int bottom = contentBottom();
        boolean inside = g.containsPointInScissor(mx, my);
        if (page.status() == QuestPage.Status.DELIVERY) {
            var quest = page.quest().orElseThrow();
            String name = quest.title();
            if (font.width(name) > w - 44) {
                if (inside && my >= top + 64 && my < top + 76)
                    g.setTooltipForNextFrame(font.split(Component.literal(name), width / 2 - 20), mx, my);
                name = font.plainSubstrByWidth(name, w - 44 - font.width("...")) + "...";
            }
            g.text(font, name, x + 19, top + 66, TEAL, false);
            g.fill(x + 19, top + 78, x + w - 20, top + 79, GOLD);
            var item = quest.objective().stack();
            g.item(item, x + 19, bottom - 59);
            String counts = "  " + page.progress() + " / " + quest.objective().count();
            String itemName = item.getHoverName().getString();
            int available = w - 60 - font.width(counts);
            if (font.width(itemName) > available)
                itemName = font.plainSubstrByWidth(itemName, available - font.width("...")) + "...";
            g.text(font, itemName + counts, x + 40, bottom - 54, TEAL, false);
            if (inside && my >= bottom - 59 && my < bottom - 43)
                g.setTooltipForNextFrame(font, item, mx, my);
        } else if (page.quest().isPresent()) {
            var quest = page.quest().get();
            g.text(font, Component.literal("REWARDS").withStyle(ChatFormatting.BOLD), x + 19, top + 64, INK, false);
            var label = status() + (menu == null && page.total() > 1 ? "  " + (page.index() + 1) + "/" + page.total() : "");
            if (font.width(label) > w - 94) label = label.replace("JOURNAL • ", "");
            g.text(font, label, x + w - 19 - font.width(label), top + 64, TEAL, false);
            int boxWidth = 26;
            for (int i = 0; i < quest.rewards().size(); i++) {
                int left = x + 19 + (boxWidth + 4) * i;
                var item = quest.rewards().get(i).stack();
                g.fill(left, top + 75, left + boxWidth, top + 99, GOLD);
                g.fill(left + 1, top + 76, left + boxWidth - 1, top + 98, 0xff253341);
                g.item(item, left + 5, top + 79);
                g.itemDecorations(font, item, left + 5, top + 79, Integer.toString(item.getCount()));
                if (inside && mx >= left && mx < left + boxWidth && my >= top + 75 && my < top + 99)
                    g.setTooltipForNextFrame(font, item, mx, my);
            }
            g.fill(x + 17, top + 103, x + w - 17, top + 104, GOLD);
            String goal = objective(quest);
            if (font.width(goal) > w - 36) {
                if (inside && mx >= x + 18 && mx < x + w - 18 && my >= bottom - 53 && my < bottom - 39)
                    g.setTooltipForNextFrame(Component.literal(goal), mx, my);
                String counts = "...  " + page.progress() + " / " + quest.objective().count();
                goal = font.plainSubstrByWidth(goal, w - 36 - font.width(counts)) + counts;
            }
            g.text(font, goal, x + 19, bottom - 51, TEAL, false);
        }
        int bodyTop = top + bodyOffset();
        int firstLine = Math.max(0, Math.ceilDiv(trackTop() - 2 - bodyTop, 11));
        for (int i = firstLine; i < lines.size(); i++) {
            int row = bodyTop + i * 11;
            if (row + font.lineHeight > y + h - 11) break;
            g.text(font, lines.get(i), x + 19, row, INK, false);
        }
        g.fill(x + 11, bottom - 39, x + w - 11, bottom - 16, 0xff735a40);
        g.fill(x + 16, bottom - 16, x + w - 16, bottom - 11, 0xff735a40);
        if (maxScroll > 0) {
            g.fill(x + w - 16, trackTop(), x + w - 13, y + h - 42, GOLD);
            g.fill(x + w - 17, thumbTop(), x + w - 12, thumbTop() + thumbHeight(), TEAL);
        }
        super.extractRenderState(g, mx, my, partial);
        g.disableScissor();
    }

    private void header(GuiGraphicsExtractor g) {
        int center = x + w / 2;
        QuestSkin.paper(g, x, y, w, h);
        QuestSkin.banner(g, x + 19, y + 18, w - 38, 42 + titlePadding(), center);
        int left = center - font.width(category()) / 2;
        if (page.quest().isPresent() && page.status() != QuestPage.Status.DELIVERY) {
            QuestSkin.diamond(g, page.quest().get().category() == Quest.Category.MAIN, left - 8, y + 15);
            left += 7;
        }
        g.text(font, category(), left, y + 17, INK, false);
        g.pose().pushMatrix();
        g.pose().translate(center, y + 39 + titlePadding() / 2).scale(titleScale);
        for (int i = 0; i < titles.size(); i++) {
            var line = titles.get(i);
            int start = -font.width(line) / 2;
            int row = titles.size() == 1 ? -4 : -9 + i * 10;
            g.text(font, line, start + 1, row + 1, 0xff263236, false);
            g.text(font, line, start, row, 0xfffffaf1, false);
        }
        g.pose().popMatrix();
    }
}
