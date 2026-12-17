package dev.tiningdoll;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class DollConfigMachineBlockEntity extends BlockEntity implements MenuProvider {
    private final SimpleContainer inventory = new SimpleContainer(1) {
        @Override
        public boolean canPlaceItem(int slot, ItemStack stack) {
            return stack.getItem() instanceof DollItem;
        }

        @Override
        public void setChanged() {
            super.setChanged();
            DollConfigMachineBlockEntity.this.setChanged();
        }
    };
    private DollSettings settings = DollSettings.DEFAULT;
    // An unset draft preserves the inserted doll's skin when only animation is edited.
    private String skinName;

    public DollConfigMachineBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CONFIG_MACHINE.get(), pos, state);
    }

    public SimpleContainer inventory() {
        return inventory;
    }

    public DollSettings settings() {
        return settings;
    }

    public void setSettings(DollSettings settings) {
        this.settings = settings;
        setChanged();
    }

    public String skinName() {
        return skinName == null ? itemSkinName() : skinName;
    }

    public boolean setSkinName(String name) {
        if (name == null || (!name.isEmpty() && !DollItem.isValidSkinName(name))) return false;
        skinName = name;
        setChanged();
        return true;
    }

    private String itemSkinName() {
        ResolvableProfile profile = inventory.getItem(0).get(DataComponents.PROFILE);
        return profile == null ? "" : profile.name().filter(DollItem::isValidSkinName).orElse("");
    }

    public void applyToDoll() {
        ItemStack stack = inventory.getItem(0);
        if (!(stack.getItem() instanceof DollItem)) return;
        DollSettings.apply(stack, settings);
        if (skinName != null) DollItem.setSkin(stack, skinName);
        inventory.setChanged();
    }

    public void exportFromDoll() {
        exportFromDoll(DollSettings.Group.ALL);
    }

    public void exportFromDoll(DollSettings.Group group) {
        ItemStack stack = inventory.getItem(0);
        if (stack.getItem() instanceof DollItem) {
            setSettings(settings.mergeFrom(DollSettings.from(stack), group));
            if (group == DollSettings.Group.ROTATION) return;
            String name = itemSkinName();
            // A UUID-only profile has no editable name, but exporting must not erase its texture.
            if (name.isEmpty() && stack.has(DataComponents.PROFILE)) skinName = null;
            else setSkinName(name);
        }
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.doll.config_machine");
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory playerInventory, Player player) {
        return new DollConfigMachineMenu(id, playerInventory, this);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("DollSlot", inventory.getItem(0).saveOptional(registries));
        if (skinName != null) tag.putString("SkinName", skinName);
        tag.merge(settings.toTag());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        inventory.setItem(0, ItemStack.parseOptional(registries, tag.getCompound("DollSlot")));
        String savedSkin = tag.contains("SkinName") ? tag.getString("SkinName") : null;
        skinName = savedSkin != null && (savedSkin.isEmpty() || DollItem.isValidSkinName(savedSkin))
                ? savedSkin : null;
        settings = DollSettings.fromTag(tag);
    }

    public void writeOpeningData(RegistryFriendlyByteBuf buffer) {
        buffer.writeBlockPos(worldPosition);
        buffer.writeUtf(skinName(), 16);
    }

    public ContainerData menuData() {
        return new ContainerData() {
            @Override public int get(int index) { return settings.value(index); }
            @Override public void set(int index, int value) { }
            @Override public int getCount() { return DollSettings.COUNT; }
        };
    }
}
