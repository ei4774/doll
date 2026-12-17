package dev.tiningdoll.client;

import dev.tiningdoll.DollPlaybackMode;
import dev.tiningdoll.DollVisualizerMenu;
import dev.tiningdoll.DollVisualizerPicker;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

public final class DollVisualizerScreen extends AbstractContainerScreen<DollVisualizerMenu> {
    private static final int MODE_Y = 18;
    private static final int PLAYBACK_Y = 35;
    private static final int SWITCH_X = 52;
    private static final int SWITCH_WIDTH = 170;
    private static final int SWITCH_HEIGHT = 14;
    private static final int TRACK_X = 42;
    private static final int TRACK_Y = 54;
    private static final int TRACK_WIDTH = 190;
    private static final int TRACK_HEIGHT = 18;
    private static final float POPUP_Z = 400.0F;
    private static final long PENDING_SELECTION_NANOS = 2_000_000_000L;

    private AmplitudeSlider amplitudeSlider;
    private EditBox amplitudeInput;
    private Button playButton;
    private Button connectButton;
    private Button modeButton;
    private Button playbackButton;
    private EditBox pickerSearch;
    private int displayedAmplitude;
    private int pendingAmplitude = -1;
    private long pendingAmplitudeUntil;
    private String amplitudeDraft;
    private boolean amplitudeDirty;
    private boolean initialized;
    private int displayedPlaying = -1;
    private boolean pickerOpen;
    private int pickerScroll;
    private int pendingSelection = -1;
    private long pendingSelectionUntil;
    private int pendingRecordSelection = -1;
    private long pendingRecordSelectionUntil;
    private int pendingPlaybackMode = -1;
    private long pendingPlaybackUntil;

    public DollVisualizerScreen(DollVisualizerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 250;
        imageHeight = 220;
        inventoryLabelX = 35;
        inventoryLabelY = 129;
    }

    @Override
    protected void init() {
        super.init();
        if (!initialized) {
            displayedAmplitude = clamp(menu.value(1));
            initialized = true;
        }
        modeButton = addRenderableWidget(Button.builder(modeLabel(), button -> cycleMode())
                .bounds(leftPos + SWITCH_X, topPos + MODE_Y, SWITCH_WIDTH, SWITCH_HEIGHT).build());
        modeButton.active = !menu.catalog().isEmpty();
        playbackButton = addRenderableWidget(Button.builder(
                        Component.translatable(playbackMode().translationKey()), button -> cyclePlaybackMode())
                .bounds(leftPos + SWITCH_X, topPos + PLAYBACK_Y, SWITCH_WIDTH, SWITCH_HEIGHT).build());
        pickerSearch = new EditBox(font, popupX() + 5, popupY() + DollVisualizerPicker.HEADER_HEIGHT,
                TRACK_WIDTH - 18, 14, text("search_hint"));
        pickerSearch.setHint(text("search_hint"));
        pickerSearch.setMaxLength(64);
        pickerSearch.setResponder(value -> pickerScroll = 0);
        amplitudeSlider = addRenderableWidget(new AmplitudeSlider(leftPos + 18, topPos + 87, displayedAmplitude));
        amplitudeInput = new EditBox(font, leftPos + 182, topPos + 87, 50, 16, text("amplitude"));
        amplitudeInput.setMaxLength(32);
        amplitudeInput.setValue(amplitudeDirty ? amplitudeDraft : format(displayedAmplitude));
        amplitudeInput.setResponder(value -> {
            amplitudeDraft = value;
            amplitudeDirty = true;
        });
        addRenderableWidget(amplitudeInput);
        playButton = addRenderableWidget(Button.builder(text("play"), button ->
                        sendButton(DollVisualizerMenu.BUTTON_PLAY))
                .bounds(leftPos + 18, topPos + 106, 104, 20).build());
        connectButton = addRenderableWidget(Button.builder(text("connect"), button ->
                        sendButton(DollVisualizerMenu.BUTTON_CONNECT))
                .bounds(leftPos + 128, topPos + 106, 104, 20).build());
        displayedPlaying = -1;
        setPickerCoverage(pickerOpen);
        syncControls();
    }

    private void sendButton(int command) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, command);
        }
    }

    private int selection() {
        int size = menu.catalog().size();
        int selected = pendingSelection >= 0 ? pendingSelection : menu.value(0);
        return Math.clamp(selected, 0, size);
    }

    private int selectedCatalogIndex() {
        int selected = selection();
        return selected > 0 ? selected - 1 : -1;
    }

    private boolean fileMode() {
        return selection() > 0;
    }

    private int selectedRecordIndex() {
        int size = menu.recordCatalog().size();
        if (size == 0) return -1;
        int selected = pendingRecordSelection >= 0 ? pendingRecordSelection : menu.value(6);
        return Math.clamp(selected, 0, size - 1);
    }

    private List<String> pickerEntries() {
        if (fileMode()) return menu.catalog();
        if (minecraft == null || minecraft.level == null) return List.of();
        var registries = minecraft.level.registryAccess();
        return menu.recordCatalog().stream()
                .map(stack -> DollVisualizerMenu.recordName(stack, registries).getString())
                .toList();
    }

    private List<Integer> pickerMatches() {
        return DollVisualizerPicker.filterIndices(pickerEntries(),
                pickerSearch == null ? "" : pickerSearch.getValue());
    }

    private int selectedPickerIndex() {
        return fileMode() ? selectedCatalogIndex() : selectedRecordIndex();
    }

    private int playbackModeOrdinal() {
        int value = pendingPlaybackMode >= 0 ? pendingPlaybackMode : menu.value(5);
        return Math.clamp(value, 0, DollPlaybackMode.values().length - 1);
    }

    private DollPlaybackMode playbackMode() {
        return DollPlaybackMode.byOrdinal(playbackModeOrdinal());
    }

    private void cyclePlaybackMode() {
        int target = Math.floorMod(playbackModeOrdinal() + 1,
                DollPlaybackMode.values().length);
        pendingPlaybackMode = target;
        pendingPlaybackUntil = System.nanoTime() + PENDING_SELECTION_NANOS;
        sendButton(DollVisualizerMenu.BUTTON_PLAYBACK_NEXT);
    }

    private void cycleMode() {
        List<String> catalog = menu.catalog();
        if (catalog.isEmpty()) return;
        closePicker();
        int target = fileMode() ? 0 : 1;
        pendingSelection = target;
        pendingSelectionUntil = System.nanoTime() + PENDING_SELECTION_NANOS;
        sendButton(DollVisualizerMenu.BUTTON_MODE_NEXT);
    }

    private void selectMusic(int selection) {
        int size = menu.catalog().size();
        if (selection < 0 || selection > size) return;
        pendingSelection = selection;
        pendingSelectionUntil = System.nanoTime() + PENDING_SELECTION_NANOS;
        int button = selection == 0 ? DollVisualizerMenu.BUTTON_SELECT_RECORD
                : DollVisualizerMenu.selectionButton(selection - 1);
        sendButton(button);
    }

    private void selectRecord(int index) {
        if (index < 0 || index >= menu.recordCatalog().size()) return;
        pendingRecordSelection = index;
        pendingRecordSelectionUntil = System.nanoTime() + PENDING_SELECTION_NANOS;
        sendButton(DollVisualizerMenu.recordSelectionButton(index));
    }

    private void selectPickerEntry(int sourceIndex) {
        if (fileMode()) selectMusic(sourceIndex + 1);
        else selectRecord(sourceIndex);
    }

    private void openPicker() {
        int count = pickerEntries().size();
        if (count == 0) return;
        pickerOpen = true;
        setPickerCoverage(true);
        pickerSearch.setValue("");
        pickerSearch.setFocused(true);
        pickerScroll = DollVisualizerPicker.scrollToSelection(selectedPickerIndex(), count);
        if (amplitudeInput != null) amplitudeInput.setFocused(false);
    }

    private void closePicker() {
        pickerOpen = false;
        setPickerCoverage(false);
        if (pickerSearch != null) pickerSearch.setFocused(false);
    }

    /**
     * Vanilla widgets use their own batching path for centered/scrollable text. Hide every control completely
     * covered by the picker so that text cannot be queued over the popup after its background is drawn.
     */
    private void setPickerCoverage(boolean covered) {
        if (amplitudeSlider != null) amplitudeSlider.visible = !covered;
        if (amplitudeInput != null) amplitudeInput.visible = !covered;
        if (playButton != null) playButton.visible = !covered;
        if (connectButton != null) connectButton.visible = !covered;
    }

    private void sendAmplitude(int raw) {
        int bounded = clamp(raw);
        setDisplayedAmplitude(bounded);
        pendingAmplitude = bounded;
        pendingAmplitudeUntil = System.nanoTime() + 3_000_000_000L;
        sendButton(DollVisualizerMenu.valueButton(bounded));
    }

    private void setDisplayedAmplitude(int raw) {
        displayedAmplitude = clamp(raw);
        amplitudeDraft = null;
        amplitudeDirty = false;
        if (amplitudeSlider != null) amplitudeSlider.setRaw(displayedAmplitude);
        if (amplitudeInput != null) {
            amplitudeInput.setValue(format(displayedAmplitude));
            amplitudeDraft = null;
            amplitudeDirty = false;
        }
    }

    private void commitAmplitude() {
        try {
            double value = Double.parseDouble(amplitudeInput.getValue().trim());
            if (Double.isNaN(value)) throw new NumberFormatException("NaN");
            sendAmplitude((int)Math.round(Math.clamp(value, 0.2D, 5.0D) * 10.0D));
        } catch (NumberFormatException ignored) {
            setDisplayedAmplitude(displayedAmplitude);
        }
    }

    private void syncControls() {
        if (pendingSelection >= 0) {
            if (menu.value(0) == pendingSelection || System.nanoTime() >= pendingSelectionUntil) {
                pendingSelection = -1;
            }
        }
        if (pendingRecordSelection >= 0) {
            if (menu.value(6) == pendingRecordSelection || System.nanoTime() >= pendingRecordSelectionUntil) {
                pendingRecordSelection = -1;
            }
        }
        if (pendingPlaybackMode >= 0) {
            if (menu.value(5) == pendingPlaybackMode || System.nanoTime() >= pendingPlaybackUntil) {
                pendingPlaybackMode = -1;
            }
        }
        if (pickerOpen && pickerEntries().isEmpty()) closePicker();
        if (pickerOpen) pickerScroll = DollVisualizerPicker.scrollBy(pickerScroll, pickerMatches().size(), 0);
        int authoritative = clamp(menu.value(1));
        if (pendingAmplitude != -1) {
            if (authoritative == pendingAmplitude || System.nanoTime() >= pendingAmplitudeUntil) {
                pendingAmplitude = -1;
            }
        }
        if (pendingAmplitude == -1 && !amplitudeDirty && !amplitudeInput.isFocused()
                && !amplitudeSlider.dragging && authoritative != displayedAmplitude) {
            setDisplayedAmplitude(authoritative);
        }
        int playing = menu.value(2);
        if (playing != displayedPlaying) {
            playButton.setMessage(text(playing != 0 ? "stop" : "play"));
            displayedPlaying = playing;
        }
        if (modeButton != null) {
            modeButton.setMessage(modeLabel());
            modeButton.active = !menu.catalog().isEmpty();
        }
        if (playbackButton != null) {
            playbackButton.setMessage(Component.translatable(playbackMode().translationKey()));
        }
    }

    private Component modeLabel() {
        return text(fileMode() ? "mode_files" : "mode_record");
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (pickerOpen) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) closePicker();
            else pickerSearch.keyPressed(keyCode, scanCode, modifiers);
            return true;
        }
        if (amplitudeInput.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                commitAmplitude();
                amplitudeInput.setFocused(false);
                return true;
            }
            if (keyCode != GLFW.GLFW_KEY_ESCAPE && keyCode != GLFW.GLFW_KEY_TAB) {
                amplitudeInput.keyPressed(keyCode, scanCode, modifiers);
                return true;
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (pickerOpen) {
            pickerSearch.charTyped(codePoint, modifiers);
            return true;
        }
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (pickerOpen) {
            if (button == 0) {
                if (isOverSearch(mouseX, mouseY)) {
                    pickerSearch.mouseClicked(mouseX, mouseY, button);
                } else {
                    int hovered = hoveredPickerIndex(mouseX, mouseY);
                    if (hovered >= 0) selectPickerEntry(hovered);
                    if (hovered >= 0 || !isOverPicker(mouseX, mouseY)) closePicker();
                }
            } else if (button == 1) {
                closePicker();
            }
            return true;
        }
        if ((button == 0 || button == 1) && isOverTrack(mouseX, mouseY)) {
            openPicker();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (pickerOpen) {
            if (isOverPicker(mouseX, mouseY)) {
                int direction = wheelDirection(scrollY);
                if (direction != 0) {
                    pickerScroll = DollVisualizerPicker.scrollBy(
                            pickerScroll, pickerMatches().size(), direction);
                }
                return true;
            }
            return true;
        }
        if (isOverTrack(mouseX, mouseY) && minecraft != null && minecraft.player != null
                && (hasShiftDown() || minecraft.player.isShiftKeyDown())) {
            int direction = wheelDirection(scrollY);
            if (direction != 0 && fileMode() && !menu.catalog().isEmpty()) {
                int next = DollVisualizerPicker.stepTrack(
                        selectedCatalogIndex(), menu.catalog().size(), direction);
                selectMusic(next + 1);
                return true;
            }
            if (direction != 0 && !fileMode()) {
                sendButton(direction < 0 ? DollVisualizerMenu.BUTTON_RECORD_PREVIOUS
                        : DollVisualizerMenu.BUTTON_RECORD_NEXT);
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private static int wheelDirection(double scrollY) {
        return scrollY > 0.0D ? -1 : scrollY < 0.0D ? 1 : 0;
    }

    private boolean isOverTrack(double mouseX, double mouseY) {
        return mouseX >= leftPos + TRACK_X && mouseX < leftPos + TRACK_X + TRACK_WIDTH
                && mouseY >= topPos + TRACK_Y && mouseY < topPos + TRACK_Y + TRACK_HEIGHT;
    }

    private int popupX() {
        return leftPos + TRACK_X;
    }

    private int popupY() {
        return topPos + TRACK_Y + TRACK_HEIGHT + 2;
    }

    private boolean isOverPicker(double mouseX, double mouseY) {
        int width = TRACK_WIDTH;
        int height = DollVisualizerPicker.popupHeight(pickerEntries().size());
        return mouseX >= popupX() && mouseX < popupX() + width
                && mouseY >= popupY() && mouseY < popupY() + height;
    }

    private boolean isOverSearch(double mouseX, double mouseY) {
        return mouseX >= pickerSearch.getX() && mouseX < pickerSearch.getX() + pickerSearch.getWidth()
                && mouseY >= pickerSearch.getY() && mouseY < pickerSearch.getY() + pickerSearch.getHeight();
    }

    private int hoveredPickerIndex(double mouseX, double mouseY) {
        if (!pickerOpen) return -1;
        if (mouseX < popupX() + 4 || mouseX >= popupX() + TRACK_WIDTH - 10) return -1;
        List<Integer> matches = pickerMatches();
        double rowY = mouseY - (popupY() + DollVisualizerPicker.LIST_OFFSET);
        int filteredPosition = DollVisualizerPicker.hoveredIndex(rowY, pickerScroll, matches.size());
        return filteredPosition < 0 ? -1 : matches.get(filteredPosition);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        syncControls();
        super.render(graphics, mouseX, mouseY, partialTick);
        if (pickerOpen) {
            renderPicker(graphics, mouseX, mouseY);
        } else {
            renderTooltip(graphics, mouseX, mouseY);
        }
    }

    private void renderPicker(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.pose().pushPose();
        graphics.pose().translate(0.0F, 0.0F, POPUP_Z);
        try {
            renderPickerLayer(graphics, mouseX, mouseY);
        } finally {
            graphics.pose().popPose();
        }
    }

    private void renderPickerLayer(GuiGraphics graphics, int mouseX, int mouseY) {
        int x = popupX();
        int y = popupY();
        int width = TRACK_WIDTH;
        List<String> entries = pickerEntries();
        int height = DollVisualizerPicker.popupHeight(entries.size());
        // Widgets and labels batch their glyphs separately from solid GUI fills. Commit them first so no
        // slider or button text can be flushed over the opaque popup after it has been drawn.
        graphics.flush();
        graphics.fill(x - 2, y - 2, x + width + 2, y + height + 2, 0xB0000000);
        graphics.fill(x - 1, y - 1, x + width + 1, y + height + 1, 0xFF373737);
        graphics.fill(x, y, x + width, y + height, 0xFFF2F2F2);
        graphics.flush();
        graphics.drawString(font, text("pick_title"), x + 7, y + 5, 0xFF303030, false);
        graphics.fill(x + 5, y + 16, x + width - 5, y + 17, 0xFF8B8B8B);
        pickerSearch.render(graphics, mouseX, mouseY, 0.0F);
        graphics.flush();

        List<Integer> matches = pickerMatches();
        int hovered = hoveredPickerIndex(mouseX, mouseY);
        int selected = selectedPickerIndex();
        int visible = Math.min(DollVisualizerPicker.VISIBLE_ROWS, matches.size());
        if (matches.isEmpty()) {
            graphics.drawString(font, text("no_results"), x + 8,
                    y + DollVisualizerPicker.LIST_OFFSET + 3, 0xFF606060, false);
        }
        for (int row = 0; row < visible; row++) {
            int index = matches.get(pickerScroll + row);
            int rowY = y + DollVisualizerPicker.LIST_OFFSET + row * DollVisualizerPicker.ROW_HEIGHT;
            if (index == hovered) {
                graphics.fill(x + 4, rowY, x + width - 10, rowY + DollVisualizerPicker.ROW_HEIGHT, 0xFF6E8DB5);
            } else if (index == selected) {
                graphics.fill(x + 4, rowY, x + width - 10, rowY + DollVisualizerPicker.ROW_HEIGHT, 0xFFC3D4E8);
            }
            String entry = fitText((index + 1) + "  " + entries.get(index), width - 28);
            graphics.drawString(font, entry, x + 8, rowY + 3, 0xFF202020, false);
        }
        int maxScroll = DollVisualizerPicker.maxScroll(matches.size());
        if (maxScroll > 0) {
            int trackX = x + width - 8;
            int trackY = y + DollVisualizerPicker.LIST_OFFSET + 1;
            int trackHeight = visible * DollVisualizerPicker.ROW_HEIGHT - 2;
            graphics.fill(trackX, trackY, trackX + 3, trackY + trackHeight, 0xFFB8B8B8);
            int thumbHeight = Math.max(12, trackHeight * visible / matches.size());
            int thumbY = trackY + (trackHeight - thumbHeight) * pickerScroll / maxScroll;
            graphics.fill(trackX, thumbY, trackX + 3, thumbY + thumbHeight, 0xFF555555);
        }
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        graphics.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, 0xFF373737);
        graphics.fill(leftPos + 1, topPos + 1, leftPos + imageWidth - 2, topPos + imageHeight - 2, 0xFFFFFFFF);
        graphics.fill(leftPos + 3, topPos + 3, leftPos + imageWidth - 1, topPos + imageHeight - 1, 0xFF555555);
        graphics.fill(leftPos + 3, topPos + 3, leftPos + imageWidth - 3, topPos + imageHeight - 3, 0xFFC6C6C6);
        graphics.fill(leftPos + TRACK_X - 1, topPos + TRACK_Y - 1,
                leftPos + TRACK_X + TRACK_WIDTH + 1, topPos + TRACK_Y + TRACK_HEIGHT + 1, 0xFF373737);
        graphics.fill(leftPos + TRACK_X, topPos + TRACK_Y,
                leftPos + TRACK_X + TRACK_WIDTH, topPos + TRACK_Y + TRACK_HEIGHT,
                pickerOpen || isOverTrack(mouseX, mouseY) ? 0xFF9A9A9A : 0xFF8B8B8B);
        for (Slot slot : menu.slots) {
            int x = leftPos + slot.x;
            int y = topPos + slot.y;
            graphics.fill(x - 1, y - 1, x + 17, y + 17, 0xFF373737);
            graphics.fill(x, y, x + 17, y + 17, 0xFFFFFFFF);
            graphics.fill(x, y, x + 16, y + 16, 0xFF8B8B8B);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        drawLabel(graphics, title, titleLabelX, titleLabelY, imageWidth - 16);
        drawLabel(graphics, text(fileMode() ? "track" : "record"), 17, 43, 27);
        String shown = fitText(selectedTrack().getString(), TRACK_WIDTH - 16);
        graphics.drawString(font, shown, TRACK_X + (TRACK_WIDTH - font.width(shown)) / 2,
                TRACK_Y + 5, 0xFFFFFFFF, false);
        if (pickerOpen) return;
        drawLabel(graphics, text("amplitude"), 18, 76, 214);
        graphics.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, 0xFF404040, false);
        drawLabel(graphics, Component.translatable("gui.doll.visualizer.connected", menu.value(3)),
                128, 129, 104);
    }

    private Component selectedTrack() {
        int selected = selection();
        if (selected > 0) return Component.literal(menu.catalog().get(selected - 1));
        int recordIndex = selectedRecordIndex();
        if (recordIndex >= 0 && minecraft != null && minecraft.level != null) {
            return DollVisualizerMenu.recordName(menu.recordCatalog().get(recordIndex),
                    minecraft.level.registryAccess());
        }
        ItemStack record = menu.getSlot(0).getItem();
        if (!record.isEmpty() && minecraft != null && minecraft.level != null) {
            return DollVisualizerMenu.recordName(record, minecraft.level.registryAccess());
        }
        return text("record_placeholder");
    }

    private String fitText(String value, int maxWidth) {
        if (font.width(value) <= maxWidth) return value;
        return font.plainSubstrByWidth(value, Math.max(0, maxWidth - font.width("..."))) + "...";
    }

    private void drawLabel(GuiGraphics graphics, Component label, int x, int y, int maxWidth) {
        float scale = Math.min(1.0F, maxWidth / (float)Math.max(1, font.width(label)));
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0.0D);
        graphics.pose().scale(scale, scale, 1.0F);
        graphics.drawString(font, label, 0, 0, 0xFF404040, false);
        graphics.pose().popPose();
    }

    private static Component text(String key) {
        return Component.translatable("gui.doll.visualizer." + key);
    }

    private static String format(int raw) {
        return String.format(Locale.ROOT, "%.1f", raw / 10.0D);
    }

    private static int clamp(int raw) {
        return Math.clamp(raw, 2, 50);
    }

    private final class AmplitudeSlider extends AbstractSliderButton {
        private int raw;
        private boolean dragging;

        private AmplitudeSlider(int x, int y, int raw) {
            super(x, y, 156, 16, Component.empty(), (clamp(raw) - 2) / 48.0D);
            this.raw = clamp(raw);
            updateMessage();
        }

        private void setRaw(int raw) {
            this.raw = clamp(raw);
            value = (this.raw - 2) / 48.0D;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.literal(format(raw)));
        }

        @Override
        protected void applyValue() {
            int next = clamp((int)Math.round(2 + value * 48.0D));
            if (next != raw) sendAmplitude(next);
        }

        @Override
        public void onClick(double mouseX, double mouseY) {
            dragging = true;
            super.onClick(mouseX, mouseY);
        }

        @Override
        public void onRelease(double mouseX, double mouseY) {
            dragging = false;
            super.onRelease(mouseX, mouseY);
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_RIGHT) {
                int next = clamp(raw + (keyCode == GLFW.GLFW_KEY_LEFT ? -1 : 1));
                if (next != raw) sendAmplitude(next);
                return true;
            }
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
    }
}
