package dev.tiningdoll;

import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public final class DollConfigMachineMenu extends AbstractContainerMenu {
    public static final int DATA_COUNT = DollSettings.COUNT;
    public static final int MAX_SEQUENCE = 30000;
    private static final int SEQUENCED_BUTTON_BASE = 1_000_000;
    private static final int CONFIG_SLOT = 0;
    private static final int PLAYER_START = 1;
    private final DollConfigMachineBlockEntity machine;
    private final SimpleContainer inventory;
    private final ContainerData data;
    private final BlockPos machinePos;
    private final Player owner;
    private final DataSlot acknowledgedSequence = DataSlot.standalone();
    private String clientSkinName = "";
    private String lastSentSkinName;

    public DollConfigMachineMenu(int id, Inventory playerInventory, @Nullable RegistryFriendlyByteBuf buffer) {
        // Vanilla menu factories may omit extra data; authoritative edits still use the server machine.
        this(id, playerInventory, null, buffer == null ? BlockPos.ZERO : buffer.readBlockPos());
        if (buffer != null) clientSkinName = buffer.readUtf(16);
    }

    public DollConfigMachineMenu(int id, Inventory playerInventory, DollConfigMachineBlockEntity machine) {
        this(id, playerInventory, machine, machine.getBlockPos());
    }

    private DollConfigMachineMenu(int id, Inventory playerInventory, DollConfigMachineBlockEntity machine,
            BlockPos pos) {
        super(ModMenus.CONFIG_MACHINE.get(), id);
        this.machine = machine;
        this.owner = playerInventory.player;
        this.machinePos = pos;
        this.inventory = machine == null ? new SimpleContainer(1) : machine.inventory();
        this.data = machine == null ? new SimpleContainerData(DATA_COUNT) : machine.menuData();
        if (machine == null) {
            for (int index = 0; index < DATA_COUNT; index++) data.set(index, DollSettings.DEFAULT.value(index));
        }

        addSlot(new Slot(inventory, 0, 386, 8) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return stack.getItem() instanceof DollItem;
            }
        });
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                addSlot(new Slot(playerInventory, 9 + row * 9 + column,
                        129 + column * 18, 254 + row * 18));
            }
        }
        for (int column = 0; column < 9; column++) {
            addSlot(new Slot(playerInventory, column, 129 + column * 18, 312));
        }
        addDataSlots(data);
        addDataSlot(acknowledgedSequence);
    }

    public int value(int index) {
        return data.get(index);
    }

    public String skinName() {
        return machine == null ? clientSkinName : machine.skinName();
    }

    public boolean setSkinName(Player player, String name, int sequence) {
        if (machine == null || player.isSpectator() || !stillValid(player) || sequence < 1 || sequence > MAX_SEQUENCE
                || !machine.setSkinName(name)) return false;
        acknowledgedSequence.set(sequence);
        return true;
    }

    public void receiveSkinName(String name) {
        if (machine == null && name != null && (name.isEmpty() || DollItem.isValidSkinName(name))) {
            clientSkinName = name;
        }
    }

    @Override
    public void broadcastChanges() {
        if (machine != null && owner instanceof ServerPlayer player && player.containerMenu == this) {
            String name = skinName();
            if (!name.equals(lastSentSkinName)) {
                // The text must reach the client before the shared acknowledgement DataSlot.
                DollSkinPayloads.syncSkinName(player, containerId, name);
                lastSentSkinName = name;
            }
        }
        super.broadcastChanges();
    }

    public int acknowledgedSequence() {
        return acknowledgedSequence.get();
    }

    public boolean hasAcknowledged(int sequence) {
        int acknowledged = acknowledgedSequence();
        return acknowledged != 0 && Math.floorMod(acknowledged - sequence, MAX_SEQUENCE) < MAX_SEQUENCE / 2;
    }

    @Override
    public boolean stillValid(Player player) {
        return machine == null || (!machine.isRemoved()
                && player.level() == machine.getLevel()
                && player.level().getBlockEntity(machinePos) == machine
                && player.distanceToSqr(machinePos.getX() + 0.5, machinePos.getY() + 0.5,
                        machinePos.getZ() + 0.5) <= 64.0);
    }

    @Override
    public boolean clickMenuButton(Player player, int button) {
        if (machine == null || player.isSpectator() || !stillValid(player)) return false;
        if (button >= SEQUENCED_BUTTON_BASE) {
            int encoded = button - SEQUENCED_BUTTON_BASE;
            int sequence = encoded / 65536;
            int code = encoded % 65536 / 4096;
            int payload = encoded % 4096;
            if (sequence < 1 || sequence > MAX_SEQUENCE) return false;
            boolean changed;
            if (code < DATA_COUNT) {
                int value = payload - 1800;
                if (value > 1800) return false;
                machine.setSettings(machine.settings().withValue(code, value));
                changed = true;
            } else if (code == DATA_COUNT && payload < DollSettings.Group.values().length * 4) {
                changed = runCommand(payload % 4, DollSettings.Group.values()[payload / 4]);
            } else {
                return false;
            }
            if (changed) {
                acknowledgedSequence.set(sequence);
            }
            return changed;
        }
        if (button >= 1000) {
            int encoded = button - 1000;
            int index = encoded / 10000;
            int value = encoded % 10000 - 2000;
            if (index < 0 || index >= DATA_COUNT) return false;
            machine.setSettings(machine.settings().withValue(index, value));
            return true;
        }
        return runCommand(button);
    }

    private boolean runCommand(int button) {
        return runCommand(button, DollSettings.Group.ALL);
    }

    private boolean runCommand(int button, DollSettings.Group group) {
        switch (button) {
            case 0 -> machine.setSettings(machine.settings().randomize(group, ThreadLocalRandom.current()));
            case 1 -> machine.setSettings(DollSettings.DEFAULT);
            case 2 -> machine.applyToDoll();
            case 3 -> machine.exportFromDoll(group);
            default -> { return false; }
        }
        return true;
    }

    public static int valueButton(int index, int value) {
        return 1000 + index * 10000 + value + 2000;
    }

    public static int valueButton(int index, int value, int sequence) {
        if (sequence < 1 || sequence > MAX_SEQUENCE || index < 0 || index >= DATA_COUNT
                || value < -1800 || value > 1800) throw new IllegalArgumentException("Invalid menu edit");
        // Native button IDs are VarInts; the trailing DataSlot acknowledges the complete edit.
        return SEQUENCED_BUTTON_BASE + sequence * 65536 + index * 4096 + value + 1800;
    }

    public static int commandButton(int command, int sequence) {
        return commandButton(command, sequence, DollSettings.Group.ALL);
    }

    public static int commandButton(int command, int sequence, DollSettings.Group group) {
        if (sequence < 1 || sequence > MAX_SEQUENCE || command < 0 || command > 3) {
            throw new IllegalArgumentException("Invalid menu command");
        }
        // Twelve fields share one command code; its payload selects the action and page scope.
        return SEQUENCED_BUTTON_BASE + sequence * 65536 + DATA_COUNT * 4096 + group.ordinal() * 4 + command;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (machine == null || !stillValid(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        ItemStack current = slot.getItem();
        if (current.isEmpty()) return ItemStack.EMPTY;
        ItemStack original = current.copy();
        if (index == CONFIG_SLOT) {
            if (!moveItemStackTo(current, PLAYER_START, slots.size(), true)) return ItemStack.EMPTY;
        } else if (current.getItem() instanceof DollItem) {
            if (!moveItemStackTo(current, CONFIG_SLOT, CONFIG_SLOT + 1, false)) return ItemStack.EMPTY;
        } else {
            return ItemStack.EMPTY;
        }
        if (current.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return original;
    }

    @Override
    public void clicked(int slotIndex, int button, ClickType type, Player player) {
        if (!stillValid(player)) return;
        super.clicked(slotIndex, button, type, player);
    }
}
