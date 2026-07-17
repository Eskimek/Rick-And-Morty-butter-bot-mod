/*
 *     ______     ______     __  __     __     __    __
 *    /\  ___\   /\  ___\   /\ \/ /    /\ \   /\ "-./  \
 *    \ \  __\   \ \___  \  \ \  _"-.  \ \ \  \ \ \-./\ \
 *     \ \_____\  \/\_____\  \ \_\ \_\  \ \_\  \ \_\ \ \_\
 *      \/_____/   \/_____/   \/_/\/_/   \/_/   \/_/  \/_/
 *
 */
package com.creatoreskim.mcai.client;

import com.creatoreskim.mcai.client.widget.ParchmentButton;
import com.creatoreskim.mcai.entity.WorkerResource;
import com.creatoreskim.mcai.network.BaseCommandPacket;
import com.creatoreskim.mcai.network.McAiNetwork;
import com.creatoreskim.mcai.network.RequestWorkerListPacket;
import com.creatoreskim.mcai.network.RunScriptPacket;
import com.creatoreskim.mcai.network.WorkerListPacket;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public class BotBaseScreen extends Screen {

    private enum Tab {
        CONTROL("Control"),
        BOTS("My Bots"),
        MINING("Mining"),
        CRAFTING("Crafting"),
        TUNNEL("Tunnel"),
        PROGRAM("Program");

        private final String label;

        Tab(String label) {
            this.label = label;
        }
    }

    private static final int PANEL_WIDTH = 300;
    private static final int PANEL_HEIGHT = 200;

    private static final int COLOR_COVER = 0xFF3B2417;
    private static final int COLOR_COVER_EDGE = 0xFF1F120A;
    private static final int COLOR_PARCHMENT = 0xFFF1E5C4;
    private static final int COLOR_PARCHMENT_DARK = 0xFFDCCB9F;
    private static final int COLOR_FRAME = 0xFF7C5B39;
    private static final int COLOR_TEXT = 0xFF3F2A18;
    private static final int COLOR_TEXT_DIM = 0xFF6E5A3E;
    private static final int SUGGESTION_ROW_HEIGHT = 18;
    private static final int MAX_SUGGESTIONS = 5;

    private final BlockPos basePos;
    private final int[][] tunnelSizes = {{2, 2}, {3, 3}, {1, 2}};

    @Nullable
    private static UUID selectedWorkerId;

    private final List<WorkerListPacket.WorkerEntry> workers = new ArrayList<>();
    private boolean listRequested;

    private Tab activeTab = Tab.CONTROL;
    private int left;
    private int top;
    private int contentX;

    private final List<ParchmentButton> tabButtons = new ArrayList<>();

    private int resourceIndex;
    private EditBox mineCountBox;

    private EditBox craftItemBox;
    private EditBox craftCountBox;
    private final List<ResourceLocation> suggestions = new ArrayList<>();
    private boolean suppressSuggestions;

    private int tunnelSizeIndex;
    private EditBox fromXBox;
    private EditBox fromZBox;
    private EditBox toXBox;
    private EditBox toZBox;

    @Nullable
    private MultiLineEditBox scriptEditor;
    @Nullable
    private String pendingEditorText;

    public BotBaseScreen(BlockPos basePos) {
        super(Component.literal("Bot Base"));
        this.basePos = basePos;
    }

    @Override
    protected void init() {
        left = (this.width - PANEL_WIDTH) / 2;
        top = (this.height - PANEL_HEIGHT) / 2;
        contentX = left + 96;

        tabButtons.clear();
        suggestions.clear();

        int tabY = top + 38;
        for (Tab tab : Tab.values()) {
            ParchmentButton button = ParchmentButton.ribbon(left + 10, tabY, 76, 18,
                    Component.literal(tab.label), b -> switchTab(tab));
            button.setSelected(tab == activeTab);
            tabButtons.add(addRenderableWidget(button));
            tabY += 23;
        }

        switch (activeTab) {
            case CONTROL -> initControlTab();
            case BOTS -> initBotsTab();
            case MINING -> initMiningTab();
            case CRAFTING -> initCraftingTab();
            case TUNNEL -> initTunnelTab();
            case PROGRAM -> initProgramTab();
        }

        if (!listRequested) {
            listRequested = true;
            McAiNetwork.CHANNEL.sendToServer(new RequestWorkerListPacket(basePos));
        }
    }

    public void setWorkers(List<WorkerListPacket.WorkerEntry> entries) {
        workers.clear();
        workers.addAll(entries);

        if (selectedWorkerId != null && workers.stream()
                .noneMatch(entry -> entry.id().equals(selectedWorkerId))) {
            selectedWorkerId = null;
        }

        if (activeTab == Tab.BOTS) {
            rebuildWidgets();
        }
    }

    private void switchTab(Tab tab) {
        if (tab != activeTab) {
            if (activeTab == Tab.PROGRAM && scriptEditor != null) {
                pendingEditorText = scriptEditor.getValue();
            }
            activeTab = tab;
            rebuildWidgets();
        }
    }

    private void initControlTab() {
        int x = contentX;
        addRenderableWidget(ParchmentButton.parchment(x, top + 66, 190, 20,
                Component.literal("Summon Butter Bot to base"),
                b -> send(BaseCommandPacket.simple(basePos, BaseCommandPacket.ACTION_SUMMON))));
        addRenderableWidget(ParchmentButton.parchment(x, top + 92, 190, 20,
                Component.literal("Stop current task"),
                b -> send(BaseCommandPacket.simple(basePos, BaseCommandPacket.ACTION_STOP))));
        addRenderableWidget(ParchmentButton.parchment(x, top + 118, 190, 20,
                Component.literal("Report status"),
                b -> send(BaseCommandPacket.simple(basePos, BaseCommandPacket.ACTION_STATUS))));
    }

    private void initBotsTab() {
        int x = contentX;
        int y = top + 56;
        int shown = Math.min(workers.size(), 5);

        for (int i = 0; i < shown; i++) {
            WorkerListPacket.WorkerEntry entry = workers.get(i);
            boolean isSelected = entry.id().equals(selectedWorkerId);

            String label = this.font.plainSubstrByWidth(
                    entry.name() + " " + fuelText(entry.fuelTicks()) + " " + entry.status(), 132);

            ParchmentButton row = ParchmentButton.parchment(x, y, 140, 18,
                    Component.literal(label), b -> {
                        selectedWorkerId = entry.id().equals(selectedWorkerId) ? null : entry.id();
                        rebuildWidgets();
                    });
            row.setSelected(isSelected);
            addRenderableWidget(row);

            addRenderableWidget(ParchmentButton.parchment(x + 144, y, 22, 18,
                    Component.literal("+⚡").withStyle(ChatFormatting.GOLD),
                    b -> McAiNetwork.CHANNEL.sendToServer(BaseCommandPacket
                            .simple(basePos, BaseCommandPacket.ACTION_CHARGE)
                            .withWorker(entry.id()))));

            addRenderableWidget(ParchmentButton.parchment(x + 170, y, 20, 18,
                    Component.literal("✖").withStyle(ChatFormatting.DARK_RED), b -> {
                        if (entry.id().equals(selectedWorkerId)) {
                            selectedWorkerId = null;
                        }
                        McAiNetwork.CHANNEL.sendToServer(BaseCommandPacket
                                .simple(basePos, BaseCommandPacket.ACTION_RELEASE)
                                .withWorker(entry.id()));
                    }));

            y += 22;
        }
    }

    private static String fuelText(int fuelTicks) {
        if (fuelTicks <= 0) {
            return "[no fuel]";
        }
        return "[" + (fuelTicks / 1200) + ":" + String.format("%02d", (fuelTicks / 20) % 60) + "]";
    }

    private void initMiningTab() {
        int x = contentX;

        ParchmentButton resourceButton = ParchmentButton.parchment(x, top + 62, 120, 20,
                Component.literal(currentResource().getId()), b -> {
                    resourceIndex = (resourceIndex + 1) % WorkerResource.values().length;
                    ((ParchmentButton) b).setMessage(Component.literal(currentResource().getId()));
                });
        addRenderableWidget(resourceButton);

        mineCountBox = addRenderableWidget(new EditBox(this.font,
                x + 126, top + 62, 50, 20, Component.literal("Amount")));
        mineCountBox.setValue("64");
        mineCountBox.setFilter(text -> text.matches("\\d{0,4}"));

        addRenderableWidget(ParchmentButton.parchment(x, top + 108, 190, 20,
                Component.literal("Start mining"),
                b -> send(BaseCommandPacket.mine(basePos,
                        currentResource().getId(), parseInt(mineCountBox, 64)))));
    }

    private void initCraftingTab() {
        int x = contentX;

        craftItemBox = addRenderableWidget(new EditBox(this.font,
                x, top + 62, 120, 20, Component.literal("Item")));
        craftItemBox.setHint(Component.literal("e.g. chest"));
        craftItemBox.setMaxLength(64);
        craftItemBox.setResponder(this::updateSuggestions);

        craftCountBox = addRenderableWidget(new EditBox(this.font,
                x + 126, top + 62, 50, 20, Component.literal("Amount")));
        craftCountBox.setValue("1");
        craftCountBox.setFilter(text -> text.matches("\\d{0,4}"));

        addRenderableWidget(ParchmentButton.parchment(x, top + 160, 190, 20,
                Component.literal("Craft (checks your chests)"),
                b -> {
                    if (!craftItemBox.getValue().isBlank()) {
                        send(BaseCommandPacket.craft(basePos,
                                craftItemBox.getValue().trim(), parseInt(craftCountBox, 1)));
                    }
                }));
    }

    private void initTunnelTab() {
        int x = contentX;

        fromXBox = coordBox(x, top + 58, "X");
        fromZBox = coordBox(x + 64, top + 58, "Z");
        toXBox = coordBox(x, top + 96, "X");
        toZBox = coordBox(x + 64, top + 96, "Z");

        ParchmentButton sizeButton = ParchmentButton.parchment(x + 132, top + 96, 58, 20,
                Component.literal(tunnelSizeLabel()), b -> {
                    tunnelSizeIndex = (tunnelSizeIndex + 1) % tunnelSizes.length;
                    ((ParchmentButton) b).setMessage(Component.literal(tunnelSizeLabel()));
                });
        addRenderableWidget(sizeButton);

        addRenderableWidget(ParchmentButton.parchment(x, top + 136, 190, 20,
                Component.literal("Dig tunnel"),
                b -> {
                    if (!fromXBox.getValue().isBlank() && !fromZBox.getValue().isBlank()
                            && !toXBox.getValue().isBlank() && !toZBox.getValue().isBlank()) {
                        int[] size = tunnelSizes[tunnelSizeIndex];
                        send(BaseCommandPacket.tunnel(basePos,
                                parseInt(fromXBox, 0), parseInt(fromZBox, 0),
                                parseInt(toXBox, 0), parseInt(toZBox, 0),
                                size[0], size[1]));
                    }
                }));
    }

    private void initProgramTab() {
        int x = contentX;

        scriptEditor = new MultiLineEditBox(this.font, x, top + 38, 190, 106,
                Component.literal("-- write Lua here"), Component.literal("Lua program"));
        scriptEditor.setCharacterLimit(RunScriptPacket.MAX_SCRIPT_LENGTH);
        scriptEditor.setValue(pendingEditorText != null ? pendingEditorText : currentWorkerScript());
        addRenderableWidget(scriptEditor);

        addRenderableWidget(ParchmentButton.parchment(x, top + 150, 92, 20,
                Component.literal("Save & Run"), b -> {
                    if (scriptEditor != null) {
                        McAiNetwork.CHANNEL.sendToServer(new RunScriptPacket(
                                basePos, selectedWorkerId, scriptEditor.getValue(), true));
                        pendingEditorText = scriptEditor.getValue();
                    }
                }));

        addRenderableWidget(ParchmentButton.parchment(x + 98, top + 150, 92, 20,
                Component.literal("Stop program"), b -> {
                    if (scriptEditor != null) {
                        pendingEditorText = scriptEditor.getValue();
                    }
                    McAiNetwork.CHANNEL.sendToServer(BaseCommandPacket
                            .simple(basePos, BaseCommandPacket.ACTION_STOP)
                            .withWorker(selectedWorkerId));
                }));
    }

    private String currentWorkerScript() {
        WorkerListPacket.WorkerEntry entry = workers.stream()
                .filter(candidate -> candidate.id().equals(selectedWorkerId))
                .findFirst()
                .orElse(workers.isEmpty() ? null : workers.get(0));

        if (entry != null && !entry.script().isBlank()) {
            return entry.script();
        }

        return """
                -- Lua program for your bot
                bot.say("Hello!")
                """;
    }

    private void updateSuggestions(String value) {
        if (suppressSuggestions) {
            return;
        }

        suggestions.clear();
        String query = value.trim().toLowerCase(Locale.ROOT);

        if (query.length() < 2) {
            return;
        }

        ForgeRegistries.ITEMS.getKeys().stream()
                .filter(key -> key.getPath().contains(query) || key.toString().contains(query))
                .filter(key -> ForgeRegistries.ITEMS.getValue(key) != Items.AIR)
                .sorted(Comparator
                        .comparing((ResourceLocation key) -> !key.getPath().startsWith(query))
                        .thenComparing(key -> !key.getNamespace().equals("minecraft"))
                        .thenComparingInt(key -> key.getPath().length())
                        .thenComparing(ResourceLocation::toString))
                .limit(MAX_SUGGESTIONS)
                .forEach(suggestions::add);

        if (suggestions.size() == 1
                && (suggestions.get(0).getPath().equals(query)
                || suggestions.get(0).toString().equals(query))) {
            suggestions.clear();
        }
    }

    private void applySuggestion(ResourceLocation key) {
        suppressSuggestions = true;
        craftItemBox.setValue(key.getNamespace().equals("minecraft") ? key.getPath() : key.toString());
        suppressSuggestions = false;
        suggestions.clear();
    }

    private int suggestionsX() {
        return contentX;
    }

    private int suggestionsY() {
        return top + 84;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (activeTab == Tab.CRAFTING && !suggestions.isEmpty() && button == 0) {
            int x = suggestionsX();
            int y = suggestionsY();
            int width = 176;

            for (int i = 0; i < suggestions.size(); i++) {
                int rowY = y + i * SUGGESTION_ROW_HEIGHT;

                if (mouseX >= x && mouseX <= x + width
                        && mouseY >= rowY && mouseY < rowY + SUGGESTION_ROW_HEIGHT) {
                    applySuggestion(suggestions.get(i));
                    return true;
                }
            }
        }

        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == 258 && activeTab == Tab.CRAFTING
                && craftItemBox != null && craftItemBox.isFocused() && !suggestions.isEmpty()) {
            applySuggestion(suggestions.get(0));
            return true;
        }

        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private WorkerResource currentResource() {
        return WorkerResource.values()[resourceIndex];
    }

    private String tunnelSizeLabel() {
        return tunnelSizes[tunnelSizeIndex][0] + "x" + tunnelSizes[tunnelSizeIndex][1];
    }

    private EditBox coordBox(int x, int y, String name) {
        EditBox box = addRenderableWidget(new EditBox(this.font,
                x, y, 58, 20, Component.literal(name)));
        box.setFilter(text -> text.matches("-?\\d{0,7}"));
        box.setHint(Component.literal(name));
        return box;
    }

    private static int parseInt(EditBox box, int fallback) {
        try {
            return Integer.parseInt(box.getValue().trim());
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    private void send(BaseCommandPacket packet) {
        McAiNetwork.CHANNEL.sendToServer(packet.withWorker(selectedWorkerId));
        onClose();
    }

    private String selectedWorkerName() {
        if (selectedWorkerId == null) {
            return "nearest bot";
        }

        return workers.stream()
                .filter(entry -> entry.id().equals(selectedWorkerId))
                .map(WorkerListPacket.WorkerEntry::name)
                .findFirst()
                .orElse("nearest bot");
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        renderBook(graphics);

        graphics.drawString(this.font, "Sections", left + 14, top + 27, COLOR_TEXT, false);

        int ribbonX = contentX - 4;
        graphics.fill(ribbonX, top + 16, left + PANEL_WIDTH - 10, top + 32, 0xFF5B2D96);
        graphics.fill(ribbonX, top + 16, left + PANEL_WIDTH - 10, top + 17, 0xFF9B6BE0);
        graphics.fill(ribbonX, top + 31, left + PANEL_WIDTH - 10, top + 32, 0xFF2C1B45);
        graphics.drawString(this.font, activeTab.label, ribbonX + 6, top + 20, 0xFFFFFF, true);

        switch (activeTab) {
            case CONTROL -> {
                graphics.drawString(this.font, "Orders go to:", contentX, top + 40, COLOR_TEXT_DIM, false);
                graphics.drawString(this.font, selectedWorkerName(), contentX + 70, top + 40, COLOR_TEXT, false);
                graphics.drawString(this.font, "Pick a bot in the My Bots tab.", contentX, top + 50, COLOR_TEXT_DIM, false);
                graphics.drawString(this.font, "Reports appear above its head.", contentX, top + 146, COLOR_TEXT_DIM, false);
            }
            case BOTS -> {
                graphics.drawString(this.font, "Select · +⚡ battery · ✖ free", contentX, top + 38, COLOR_TEXT_DIM, false);
                graphics.drawString(this.font, "1 Redstone Block = 1:00 power", contentX, top + 48, COLOR_TEXT_DIM, false);

                if (workers.isEmpty()) {
                    graphics.drawString(this.font, "No bots of yours nearby.", contentX, top + 66, COLOR_TEXT, false);
                    graphics.drawString(this.font, "Right-click a free bot", contentX, top + 80, COLOR_TEXT_DIM, false);
                    graphics.drawString(this.font, "to claim it.", contentX, top + 90, COLOR_TEXT_DIM, false);
                } else {
                    graphics.drawString(this.font, "Charging needs the bot within", contentX, top + 168, COLOR_TEXT_DIM, false);
                    graphics.drawString(this.font, "5 blocks of this base.", contentX, top + 178, COLOR_TEXT_DIM, false);

                    if (workers.size() > 5) {
                        graphics.drawString(this.font, "(showing 5 of " + workers.size() + ")", contentX + 130, top + 178, COLOR_TEXT_DIM, false);
                    }
                }
            }
            case MINING -> {
                graphics.drawString(this.font, "Resource:", contentX, top + 52, COLOR_TEXT, false);
                graphics.drawString(this.font, "Amount:", contentX + 126, top + 52, COLOR_TEXT, false);
                graphics.drawString(this.font, "Butter Bot digs down and strip-", contentX, top + 138, COLOR_TEXT_DIM, false);
                graphics.drawString(this.font, "mines when nothing is nearby.", contentX, top + 148, COLOR_TEXT_DIM, false);
            }
            case CRAFTING -> {
                graphics.drawString(this.font, "Item:", contentX, top + 52, COLOR_TEXT, false);
                graphics.drawString(this.font, "Amount:", contentX + 126, top + 52, COLOR_TEXT, false);
            }
            case TUNNEL -> {
                graphics.drawString(this.font, "From (X / Z):", contentX, top + 48, COLOR_TEXT, false);
                graphics.drawString(this.font, "To (X / Z):", contentX, top + 86, COLOR_TEXT, false);
                graphics.drawString(this.font, "Size:", contentX + 132, top + 86, COLOR_TEXT, false);
                graphics.drawString(this.font, "Dug at the bot's Y level.", contentX, top + 122, COLOR_TEXT_DIM, false);
            }
            case PROGRAM -> graphics.drawString(this.font,
                    "bot.say/pos/goTo/dig/scan/deliver/sleep", contentX, top + 176, COLOR_TEXT_DIM, false);
        }

        graphics.drawCenteredString(this.font, this.title, left + PANEL_WIDTH / 2, top + 5, 0xFFEEDFA9);

        super.render(graphics, mouseX, mouseY, partialTick);

        if (activeTab == Tab.CRAFTING && !suggestions.isEmpty()) {
            renderSuggestions(graphics, mouseX, mouseY);
        }
    }

    private void renderBook(GuiGraphics graphics) {
        graphics.fill(left - 8, top - 8, left + PANEL_WIDTH + 8, top + PANEL_HEIGHT + 8, COLOR_COVER_EDGE);
        graphics.fill(left - 6, top - 6, left + PANEL_WIDTH + 6, top + PANEL_HEIGHT + 6, COLOR_COVER);

        graphics.fill(left, top + 16, left + PANEL_WIDTH, top + PANEL_HEIGHT, COLOR_PARCHMENT);

        graphics.fill(contentX - 8, top + 16, contentX - 6, top + PANEL_HEIGHT, COLOR_PARCHMENT_DARK);

        graphics.renderOutline(left + 3, top + 19, PANEL_WIDTH - 6, PANEL_HEIGHT - 22, COLOR_FRAME);
        graphics.renderOutline(left + 6, top + 22, PANEL_WIDTH - 12, PANEL_HEIGHT - 28, 0xFFB59A6F);

        int stud = 0xFF8A6C4A;
        graphics.fill(left + 3, top + 19, left + 8, top + 24, stud);
        graphics.fill(left + PANEL_WIDTH - 8, top + 19, left + PANEL_WIDTH - 3, top + 24, stud);
        graphics.fill(left + 3, top + PANEL_HEIGHT - 8, left + 8, top + PANEL_HEIGHT - 3, stud);
        graphics.fill(left + PANEL_WIDTH - 8, top + PANEL_HEIGHT - 8, left + PANEL_WIDTH - 3, top + PANEL_HEIGHT - 3, stud);
    }

    private void renderSuggestions(GuiGraphics graphics, int mouseX, int mouseY) {
        int x = suggestionsX();
        int y = suggestionsY();
        int width = 176;
        int height = suggestions.size() * SUGGESTION_ROW_HEIGHT;

        graphics.fill(x - 1, y - 1, x + width + 1, y + height + 1, COLOR_FRAME);
        graphics.fill(x, y, x + width, y + height, 0xFFF9F0D8);

        for (int i = 0; i < suggestions.size(); i++) {
            ResourceLocation key = suggestions.get(i);
            int rowY = y + i * SUGGESTION_ROW_HEIGHT;

            boolean hovered = mouseX >= x && mouseX <= x + width
                    && mouseY >= rowY && mouseY < rowY + SUGGESTION_ROW_HEIGHT;

            if (hovered) {
                graphics.fill(x, rowY, x + width, rowY + SUGGESTION_ROW_HEIGHT, 0xFFE4D2A4);
            }

            Item item = ForgeRegistries.ITEMS.getValue(key);

            if (item != null) {
                graphics.renderItem(new ItemStack(item), x + 1, rowY + 1);
                String name = new ItemStack(item).getHoverName().getString();
                graphics.drawString(this.font,
                        this.font.plainSubstrByWidth(name, width - 24),
                        x + 20, rowY + 5, COLOR_TEXT, false);
            }
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Nullable
    public BlockPos getBasePos() {
        return basePos;
    }
}
