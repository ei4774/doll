package dev.tiningdoll;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.JukeboxSong;
import org.jetbrains.annotations.Nullable;

public final class DollVisualizerMenu extends AbstractContainerMenu {
    public static final int BUTTON_MODE_PREVIOUS = 0;
    public static final int BUTTON_MODE_NEXT = 1;
    public static final int BUTTON_PLAY = 2;
    public static final int BUTTON_CONNECT = 3;
    public static final int BUTTON_SELECT_RECORD = 4;
    public static final int BUTTON_PLAYBACK_PREVIOUS = 5;
    public static final int BUTTON_PLAYBACK_NEXT = 6;
    public static final int BUTTON_RECORD_PREVIOUS = 7;
    public static final int BUTTON_RECORD_NEXT = 8;
    public static final int SELECT_FILE_BASE = 1000;
    public static final int SELECT_RECORD_BASE = 2000;
    private final DollVisualizerBlockEntity machine;
    private final SimpleContainer inventory;
    private final BlockPos pos;
    private final List<String> catalog;
    private final List<ItemStack> recordCatalog;
    private final ContainerData data;

    public DollVisualizerMenu(int id, Inventory playerInventory, @Nullable RegistryFriendlyByteBuf buffer) {
        this(id, playerInventory, readOpening(buffer));
    }

    public DollVisualizerMenu(int id, Inventory playerInventory, DollVisualizerBlockEntity machine) {
        this(id, playerInventory, machine, machine.getBlockPos(), machine.catalog(), machine.recordCatalog());
    }

    private DollVisualizerMenu(int id, Inventory playerInventory, OpeningData opening) {
        this(id, playerInventory, null, opening.pos(), opening.files(), opening.records());
    }

    private DollVisualizerMenu(int id, Inventory playerInventory, DollVisualizerBlockEntity machine,
            BlockPos pos, List<String> catalog, List<ItemStack> recordCatalog) {
        super(ModMenus.MUSIC_VISUALIZER.get(), id);
        this.machine = machine;
        this.pos = pos;
        this.catalog = List.copyOf(catalog);
        this.recordCatalog = recordCatalog.stream().map(stack -> stack.copyWithCount(1)).toList();
        inventory = machine == null ? new SimpleContainer(1) : machine.inventory();
        data = machine == null ? new SimpleContainerData(7) : new ContainerData() {
            @Override public int get(int index) {
                return switch (index) {
                    case 0 -> Math.max(0, DollVisualizerMenu.this.catalog.indexOf(machine.selectedFile()) + 1);
                    case 1 -> machine.amplitudeTenths();
                    case 2 -> machine.playing() ? 1 : 0;
                    case 3 -> machine.connectedDolls().size();
                    case 4 -> machine.selectedFile().isEmpty() ? (machine.isRecord(machine.record()) ? 1 : 0) : 1;
                    case 5 -> machine.playbackMode().ordinal();
                    case 6 -> machine.selectedRecordIndex();
                    default -> 0;
                };
            }
            @Override public void set(int index, int value) { }
            @Override public int getCount() { return 7; }
        };
        if (machine == null) data.set(1, 10);
        addSlot(new Slot(inventory, 0, 18, 55) {
            @Override public boolean mayPlace(ItemStack stack) {
                return JukeboxSong.fromStack(playerInventory.player.level().registryAccess(), stack).isPresent();
            }
            @Override public int getMaxStackSize() { return 1; }
        });
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                addSlot(new Slot(playerInventory, 9 + row * 9 + column, 35 + column * 18, 140 + row * 18));
            }
        }
        for (int column = 0; column < 9; column++) addSlot(new Slot(playerInventory, column, 35 + column * 18, 198));
        addDataSlots(data);
    }

    private record OpeningData(BlockPos pos, List<String> files, List<ItemStack> records) {
    }

    private static OpeningData readOpening(@Nullable RegistryFriendlyByteBuf buffer) {
        if (buffer == null) return new OpeningData(BlockPos.ZERO, List.of(), List.of());
        BlockPos pos = buffer.readBlockPos();
        int count = buffer.readVarInt();
        if (count < 0 || count > DollAudioPayloads.MAX_CATALOG_FILES) throw new IllegalArgumentException("Invalid audio catalog");
        List<String> files = new ArrayList<>();
        for (int index = 0; index < count; index++) files.add(buffer.readUtf(255));
        int recordCount = buffer.readVarInt();
        if (recordCount < 0 || recordCount > DollVisualizerBlockEntity.MAX_TRACKS) {
            throw new IllegalArgumentException("Invalid record catalog");
        }
        List<ItemStack> records = new ArrayList<>();
        for (int index = 0; index < recordCount; index++) {
            records.add(ItemStack.STREAM_CODEC.decode(buffer).copyWithCount(1));
        }
        return new OpeningData(pos, List.copyOf(files), List.copyOf(records));
    }

    public List<String> catalog() { return catalog; }
    public List<ItemStack> recordCatalog() { return recordCatalog; }
    public int value(int index) { return data.get(index); }
    public BlockPos machinePos() { return pos; }

    public static Component recordName(ItemStack stack, HolderLookup.Provider registries) {
        return JukeboxSong.fromStack(registries, stack)
                .map(song -> song.value().description())
                .orElseGet(stack::getHoverName);
    }

    @Override
    public boolean stillValid(Player player) {
        return machine == null || (!machine.isRemoved() && player.level() == machine.getLevel()
                && player.level().getBlockEntity(pos) == machine
                && player.distanceToSqr(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D) <= 64.0D);
    }

    @Override
    public boolean clickMenuButton(Player player, int button) {
        if (machine == null || player.isSpectator() || !stillValid(player)) return false;
        if (button >= SELECT_FILE_BASE && button < SELECT_FILE_BASE + DollAudioPayloads.MAX_CATALOG_FILES) {
            int index = button - SELECT_FILE_BASE;
            return index >= 0 && index < catalog.size() && machine.selectFile(catalog.get(index));
        }
        if (button >= SELECT_RECORD_BASE && button < SELECT_RECORD_BASE + DollVisualizerBlockEntity.MAX_TRACKS) {
            int index = button - SELECT_RECORD_BASE;
            return index >= 0 && index < recordCatalog.size() && machine.selectRecord(index);
        }
        if (button >= 100 && button <= 150) {
            machine.setAmplitudeTenths(button - 100);
            return true;
        }
        switch (button) {
            case BUTTON_MODE_PREVIOUS, BUTTON_MODE_NEXT -> {
                if (value(0) > 0) return machine.selectFile("");
                if (catalog.isEmpty()) return machine.selectFile("");
                int index = button == BUTTON_MODE_PREVIOUS ? catalog.size() - 1 : 0;
                return machine.selectFile(catalog.get(index));
            }
            case BUTTON_SELECT_RECORD -> {
                return machine.selectFile("");
            }
            case BUTTON_PLAYBACK_PREVIOUS, BUTTON_PLAYBACK_NEXT -> {
                return machine.stepPlaybackMode(button == BUTTON_PLAYBACK_PREVIOUS ? -1 : 1);
            }
            case BUTTON_RECORD_PREVIOUS, BUTTON_RECORD_NEXT -> {
                return machine.stepRecord(button == BUTTON_RECORD_PREVIOUS ? -1 : 1);
            }
            case BUTTON_PLAY -> {
                if (machine.playing()) machine.stopPlaying();
                else return machine.startPlaying();
            }
            case BUTTON_CONNECT -> machine.scanDolls();
            default -> { return false; }
        }
        return true;
    }

    public static int selectionButton(int catalogIndex) {
        if (catalogIndex < 0 || catalogIndex >= DollAudioPayloads.MAX_CATALOG_FILES) {
            throw new IllegalArgumentException("Invalid catalog index");
        }
        return SELECT_FILE_BASE + catalogIndex;
    }

    public static int recordSelectionButton(int recordIndex) {
        if (recordIndex < 0 || recordIndex >= DollVisualizerBlockEntity.MAX_TRACKS) {
            throw new IllegalArgumentException("Invalid record index");
        }
        return SELECT_RECORD_BASE + recordIndex;
    }

    public static int valueButton(int amplitudeTenths) {
        return 100 + Math.clamp(amplitudeTenths, DollVisualizerRows.MIN_AMPLITUDE, DollVisualizerRows.MAX_AMPLITUDE);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (machine == null || player.isSpectator() || !stillValid(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        ItemStack current = slot.getItem();
        if (current.isEmpty()) return ItemStack.EMPTY;
        ItemStack original = current.copy();
        if (index == 0) {
            if (!moveItemStackTo(current, 1, slots.size(), true)) return ItemStack.EMPTY;
        } else if (slots.getFirst().mayPlace(current)) {
            if (!moveItemStackTo(current, 0, 1, false)) return ItemStack.EMPTY;
        } else return ItemStack.EMPTY;
        if (current.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return original;
    }

    @Override
    public void clicked(int index, int button, ClickType type, Player player) {
        if (!player.isSpectator() && stillValid(player)) super.clicked(index, button, type, player);
    }
}
