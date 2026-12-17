package dev.tiningdoll.client;

import dev.tiningdoll.DollConfigMachineMenu;
import dev.tiningdoll.DollSettings;
import dev.tiningdoll.DollSettings.Group;
import dev.tiningdoll.DollSkinPayloads;
import java.util.Arrays;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import org.lwjgl.glfw.GLFW;

public final class DollConfigMachineScreen extends AbstractContainerScreen<DollConfigMachineMenu> {
    private static final int PREVIEW_Y = 151;
    private static final int PREVIEW_HEIGHT = 88;
    private static final int REDSTONE = 7;
    private static final int[] ROTATION_FIELDS = {0, 1, 2, 3, 4, 5};
    private static final int[] DOLL_FIELDS = {8, 9, 11, 6, 10};
    private static final String[] KEYS = {"rotation_speed", "tilt", "longitude", "compression", "stretch",
            "deformation_speed", "size_x", "requires_redstone", "doll_tilt", "doll_longitude", "size_y", "size_z"};
    private final SettingSlider[] sliders = new SettingSlider[DollSettings.COUNT];
    private final EditBox[] inputs = new EditBox[DollSettings.COUNT];
    private final int[] displayed = new int[DollSettings.COUNT];
    private final int[] pending = new int[DollSettings.COUNT];
    private final String[] numericDrafts = new String[DollSettings.COUNT];
    private final boolean[] numericDirty = new boolean[DollSettings.COUNT];
    private Group page = Group.ALL;
    private boolean initialized;
    private Button redstoneButton;
    private EditBox skinInput;
    private String skinDraft;
    private String displayedSkin;
    private boolean skinDirty;
    private boolean forceSkinRefresh;
    private int pendingSkin;
    private int sequence;
    private float previewYaw = -33.0F;
    private float previewPitch = 25.0F;
    private boolean rotatingPreview;
    private double lastPreviewMouseX;
    private double lastPreviewMouseY;

    public DollConfigMachineScreen(DollConfigMachineMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 420;
        imageHeight = 344;
        inventoryLabelX = 129;
        inventoryLabelY = 242;
    }

    @Override
    protected void init() {
        super.init();
        if (!initialized) {
            sequence = menu.acknowledgedSequence();
            for (int index = 0; index < displayed.length; index++) displayed[index] = menu.value(index);
            skinDraft = menu.skinName();
            displayedSkin = skinDraft;
            initialized = true;
        }
        Arrays.fill(inputs, null);
        Arrays.fill(sliders, null);
        redstoneButton = null;
        skinInput = null;
        syncControls();
        if (page == Group.ALL) {
            addRenderableWidget(Button.builder(text("rotation_edit"), button -> openPage(Group.ROTATION))
                    .bounds(leftPos + 26, topPos + 49, 178, 24).build());
            addRenderableWidget(Button.builder(text("doll_edit"), button -> openPage(Group.DOLL))
                    .bounds(leftPos + 216, topPos + 49, 178, 24).build());
        } else {
            addRenderableWidget(Button.builder(text("back"), button -> openPage(Group.ALL))
                    .bounds(leftPos + 12, topPos + 5, 62, 16).build());
            int[] fields = fields();
            for (int position = 0; position < fields.length; position++) {
                addField(fields[position], fieldX(position), 36 + fieldRow(position) * 25);
            }
            if (page == Group.ROTATION) {
                redstoneButton = addRenderableWidget(Button.builder(Component.empty(), button ->
                        sendValue(REDSTONE, displayed[REDSTONE] == 0 ? 1 : 0))
                        .bounds(leftPos + 12, topPos + 111, 179, 14).build());
                updateRedstoneButton();
            } else {
                skinInput = new EditBox(font, leftPos + 12, topPos + 86, 179, 14, text("skin_name"));
                skinInput.setMaxLength(16);
                skinInput.setFilter(value -> value.matches("[A-Za-z0-9_]{0,16}"));
                skinInput.setValue(skinDraft);
                skinInput.setHint(text("default_skin"));
                skinInput.setResponder(value -> {
                    skinDraft = value;
                    skinDirty = true;
                });
                addRenderableWidget(skinInput);
            }
        }
        addRenderableWidget(Button.builder(text(page == Group.ALL ? "random_all" : "random"), button -> sendButton(0))
                .bounds(leftPos + 26, topPos + 127, 86, 18).build());
        addRenderableWidget(Button.builder(text("reset_all"), button -> sendButton(1))
                .bounds(leftPos + 121, topPos + 127, 86, 18).build());
        addRenderableWidget(Button.builder(text("apply_all"), button -> sendButton(2))
                .bounds(leftPos + 216, topPos + 127, 86, 18).build());
        addRenderableWidget(Button.builder(text(page == Group.ALL ? "export_all" : "export"), button -> sendButton(3))
                .bounds(leftPos + 311, topPos + 127, 86, 18).build());
    }

    private void openPage(Group next) {
        if (next != Group.DOLL) rotatingPreview = false;
        page = next;
        rebuildWidgets();
    }

    private int[] fields() {
        return page == Group.ROTATION ? ROTATION_FIELDS : DOLL_FIELDS;
    }

    private int fieldX(int position) {
        return position < (page == Group.ROTATION ? 3 : 2) ? 12 : 225;
    }

    private int fieldRow(int position) {
        int leftCount = page == Group.ROTATION ? 3 : 2;
        return position < leftCount ? position : position - leftCount;
    }

    private void addField(int index, int x, int y) {
        int raw = clamp(index, displayed[index]);
        sliders[index] = addRenderableWidget(new SettingSlider(leftPos + x, topPos + y, 125, 14, index, raw));
        EditBox input = new EditBox(font, leftPos + x + 132, topPos + y, 47, 14, text(KEYS[index]));
        input.setMaxLength(32);
        input.setValue(numericDirty[index] ? numericDrafts[index] : format(index, raw));
        input.setResponder(value -> {
            numericDrafts[index] = value;
            numericDirty[index] = true;
        });
        inputs[index] = addRenderableWidget(input);
    }

    private void sendButton(int id) {
        if (id == 2 && skinDirty) commitSkin();
        Group scope = id == 0 || id == 3 ? page : Group.ALL;
        int sent = nextSequence();
        for (int index = 0; index < pending.length; index++) {
            if (!scope.includes(index)) continue;
            pending[index] = sent;
            if (id != 2) {
                setDisplayedValue(index, displayed[index]);
                if (inputs[index] != null) inputs[index].setFocused(false);
            }
        }
        if (id == 2 || (id == 3 && scope != Group.ROTATION)) {
            pendingSkin = sent;
            if (id == 3) {
                skinDirty = false;
                forceSkinRefresh = true;
            }
        }
        sendNativeButton(DollConfigMachineMenu.commandButton(id, sent, scope));
    }

    private void commitSkin() {
        skinDirty = false;
        forceSkinRefresh = false;
        pendingSkin = nextSequence();
        DollSkinPayloads.requestSkinName(menu.containerId, skinDraft, pendingSkin);
    }

    private void sendNativeButton(int id) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        }
    }

    private void sendValue(int index, int value) {
        int sent = nextSequence();
        pending[index] = sent;
        setDisplayedValue(index, value);
        sendNativeButton(DollConfigMachineMenu.valueButton(index, value, sent));
    }

    private int nextSequence() {
        sequence = sequence % DollConfigMachineMenu.MAX_SEQUENCE + 1;
        return sequence;
    }

    private void commit(int index) {
        try {
            double parsed = Double.parseDouble(inputs[index].getValue().trim());
            if (Double.isNaN(parsed)) throw new NumberFormatException("NaN");
            int scale = DollSettings.scale(index);
            double bounded = Math.clamp(parsed, DollSettings.minValue(index) / (double)scale,
                    DollSettings.maxValue(index) / (double)scale);
            sendValue(index, (int)Math.round(bounded * scale));
        } catch (NumberFormatException ignored) {
            setDisplayedValue(index, displayed[index]);
        }
    }

    private void setDisplayedValue(int index, int value) {
        displayed[index] = value;
        numericDrafts[index] = null;
        numericDirty[index] = false;
        if (sliders[index] != null) sliders[index].setRaw(value);
        if (inputs[index] != null) {
            inputs[index].setValue(format(index, value));
            numericDrafts[index] = null;
            numericDirty[index] = false;
        }
        if (index == REDSTONE) updateRedstoneButton();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (skinInput != null && skinInput.isFocused()) {
            if (isEnter(keyCode)) {
                commitSkin();
                skinInput.setFocused(false);
                return true;
            }
            if (keyCode != GLFW.GLFW_KEY_ESCAPE && keyCode != GLFW.GLFW_KEY_TAB) {
                skinInput.keyPressed(keyCode, scanCode, modifiers);
                return true;
            }
        }
        for (int index = 0; index < inputs.length; index++) {
            if (inputs[index] != null && inputs[index].isFocused()) {
                if (isEnter(keyCode)) {
                    commit(index);
                    inputs[index].setFocused(false);
                    return true;
                }
                if (keyCode != GLFW.GLFW_KEY_ESCAPE && keyCode != GLFW.GLFW_KEY_TAB) {
                    inputs[index].keyPressed(keyCode, scanCode, modifiers);
                    return true;
                }
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private static boolean isEnter(int keyCode) {
        return keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        syncControls();
        super.render(graphics, mouseX, mouseY, partialTick);
        renderPreviews(graphics);
        renderTooltip(graphics, mouseX, mouseY);
    }

    private void renderPreviews(GuiGraphics graphics) {
        DollSettings settings = draftSettings();
        if (page == Group.ALL) {
            DollConfigPreview.renderAnimatedDoll(graphics, font, leftPos + 60, topPos + PREVIEW_Y,
                    300, PREVIEW_HEIGHT, settings, menu.getSlot(0).getItem(), displayedSkin);
        } else if (page == Group.ROTATION) {
            DollConfigPreview.renderRotation(graphics, font, leftPos + 60, topPos + PREVIEW_Y,
                    300, PREVIEW_HEIGHT, settings);
        } else {
            DollConfigPreview.renderDoll(graphics, font, leftPos + 60, topPos + PREVIEW_Y,
                    300, PREVIEW_HEIGHT, settings, menu.getSlot(0).getItem(), displayedSkin,
                    previewYaw, previewPitch);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (page == Group.DOLL && button == 0 && isOverDollPreview(mouseX, mouseY)) {
            rotatingPreview = true;
            lastPreviewMouseX = mouseX;
            lastPreviewMouseY = mouseY;
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (rotatingPreview && button == 0) {
            previewYaw += (float)(mouseX - lastPreviewMouseX) * 1.6F;
            previewPitch = Math.clamp(previewPitch + (float)(mouseY - lastPreviewMouseY) * 1.6F,
                    -85.0F, 85.0F);
            lastPreviewMouseX = mouseX;
            lastPreviewMouseY = mouseY;
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (rotatingPreview && button == 0) {
            rotatingPreview = false;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private boolean isOverDollPreview(double mouseX, double mouseY) {
        return mouseX >= leftPos + 60 && mouseX < leftPos + 360
                && mouseY >= topPos + PREVIEW_Y && mouseY < topPos + PREVIEW_Y + PREVIEW_HEIGHT;
    }

    private DollSettings draftSettings() {
        return new DollSettings(displayed[0], displayed[1], displayed[2], displayed[3],
                displayed[4], displayed[5], displayed[6], displayed[10], displayed[11],
                displayed[8], displayed[9], displayed[REDSTONE] != 0);
    }

    private void syncControls() {
        syncSkin();
        for (int index = 0; index < displayed.length; index++) {
            if (pending[index] != 0) {
                if (!menu.hasAcknowledged(pending[index])) continue;
                pending[index] = 0;
            }
            if (numericDirty[index] || (inputs[index] != null && inputs[index].isFocused())
                    || (sliders[index] != null && sliders[index].dragging)) continue;
            int value = menu.value(index);
            if (displayed[index] != value) setDisplayedValue(index, value);
        }
    }

    private void syncSkin() {
        if (pendingSkin != 0) {
            if (!menu.hasAcknowledged(pendingSkin)) return;
            pendingSkin = 0;
        }
        if (skinDirty || (skinInput != null && skinInput.isFocused() && !forceSkinRefresh)) return;
        String name = menu.skinName();
        if (!forceSkinRefresh && name.equals(displayedSkin)) return;
        displayedSkin = name;
        skinDraft = name;
        if (skinInput != null) skinInput.setValue(name);
        skinDirty = false;
        forceSkinRefresh = false;
    }

    private void updateRedstoneButton() {
        if (redstoneButton != null) redstoneButton.setMessage(text(displayed[REDSTONE] != 0 ? "on" : "off"));
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        graphics.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, 0xFF373737);
        graphics.fill(leftPos + 1, topPos + 1, leftPos + imageWidth - 2, topPos + imageHeight - 2, 0xFFFFFFFF);
        graphics.fill(leftPos + 3, topPos + 3, leftPos + imageWidth - 1, topPos + imageHeight - 1, 0xFF555555);
        graphics.fill(leftPos + 3, topPos + 3, leftPos + imageWidth - 3, topPos + imageHeight - 3, 0xFFC6C6C6);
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
        if (page == Group.ALL) {
            drawLabel(graphics, title, titleLabelX, titleLabelY, 335);
        } else {
            drawLabel(graphics, text(page == Group.ROTATION ? "rotation_edit" : "doll_edit"), 86, 9, 250);
            int[] fields = fields();
            for (int position = 0; position < fields.length; position++) {
                drawLabel(graphics, text(KEYS[fields[position]]), fieldX(position), 26 + fieldRow(position) * 25, 179);
            }
            if (page == Group.ROTATION) drawLabel(graphics, text("requires_redstone"), 12, 101, 179);
            else drawLabel(graphics, text("skin_name"), 12, 76, 179);
        }
        graphics.drawString(font, text("slot"), 355, 12, 0xFF404040, false);
        graphics.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, 0xFF404040, false);
    }

    private void drawLabel(GuiGraphics graphics, Component label, int x, int y, int maxWidth) {
        int width = font.width(label);
        float scale = Math.min(1.0F, maxWidth / (float) Math.max(1, width));
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        graphics.pose().scale(scale, scale, 1.0F);
        graphics.drawString(font, label, 0, 0, 0xFF404040, false);
        graphics.pose().popPose();
    }

    private static Component text(String key) {
        return Component.translatable("gui.doll.config." + key);
    }

    private static String format(int index, int value) {
        int scale = DollSettings.scale(index);
        return String.format(Locale.ROOT, scale == 100 ? "%.2f" : "%.1f", value / (double)scale);
    }

    private static int clamp(int index, int value) {
        return Math.clamp(value, DollSettings.minValue(index), DollSettings.maxValue(index));
    }

    private final class SettingSlider extends AbstractSliderButton {
        private final int index;
        private int raw;
        private boolean dragging;

        private SettingSlider(int x, int y, int width, int height, int index, int raw) {
            super(x, y, width, height, Component.empty(), fraction(index, raw));
            this.index = index;
            this.raw = raw;
            updateMessage();
        }

        private static double fraction(int index, int raw) {
            return (raw - DollSettings.minValue(index))
                    / (double)(DollSettings.maxValue(index) - DollSettings.minValue(index));
        }

        private void setRaw(int raw) {
            this.raw = clamp(index, raw);
            value = fraction(index, this.raw);
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.literal(format(index, raw)));
        }

        @Override
        protected void applyValue() {
            int minimum = DollSettings.minValue(index);
            int next = clamp(index, (int)Math.round(minimum + value * (DollSettings.maxValue(index) - minimum)));
            if (next != raw) sendValue(index, next);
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
                int next = clamp(index, raw + (keyCode == GLFW.GLFW_KEY_LEFT ? -1 : 1));
                if (next != raw) sendValue(index, next);
                return true;
            }
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
    }
}
