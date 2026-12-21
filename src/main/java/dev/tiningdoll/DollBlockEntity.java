package dev.tiningdoll;

import java.util.List;
import net.neoforged.fml.loading.FMLPaths;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.JukeboxSong;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

public final class DollBlockEntity extends BlockEntity {
    public static final int EVENT_SINGLE_JUMP = 1;
    private long jumpStartedAt = Long.MIN_VALUE;
    private long poweredStartTick;
    private long musicStartedAt = Long.MIN_VALUE;
    private String audioFileName = "";
    private String audioSha256 = "";
    private boolean audioLooping;
    private DollSettings settings = DollSettings.DEFAULT;
    private CustomData customData = CustomData.EMPTY;
    private ItemStack displayedItem = ItemStack.EMPTY;
    private ItemStack renderStack = ItemStack.EMPTY;
    private boolean renderStackDirty = true;
    @Nullable private ResolvableProfile profile;
    @Nullable private Component customName;
    private boolean displayUpdatePending;

    public DollBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.DOLL.get(), pos, state);
    }

    public ItemStack getDisplayedItem() {
        return displayedItem;
    }

    public DollSettings settings() {
        return settings;
    }

    long musicStartedAt() {
        return musicStartedAt;
    }

    String audioFileName() {
        return audioFileName;
    }

    String audioSha256() {
        return audioSha256;
    }

    boolean audioLooping() {
        return audioLooping;
    }

    void syncMusicPower() {
        if (level == null || level.isClientSide) return;
        if (getBlockState().getValue(DollBlock.POWERED)) {
            musicStartedAt = level.getGameTime();
            DollAudioPayloads.AudioSelection selection = DollAudioPayloads.chooseAudio(
                    DollConfigFiles.audio(FMLPaths.CONFIGDIR.get()), worldPosition, musicStartedAt);
            audioFileName = selection == null ? "" : selection.fileName();
            audioSha256 = selection == null ? "" : selection.sha256();
            audioLooping = selection != null && selection.looping();
        } else {
            musicStartedAt = Long.MIN_VALUE;
            audioFileName = "";
            audioSha256 = "";
            audioLooping = false;
        }
        setChanged();
        displayUpdatePending = true;
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Nullable
    ResolvableProfile getProfile() {
        return profile;
    }

    boolean hasPersistentData() {
        return !displayedItem.isEmpty() || profile != null || customName != null || !customData.isEmpty();
    }

    public ItemStack createItemStack() {
        ItemStack result = new ItemStack(ModBlocks.DOLL_ITEM.get());
        result.applyComponents(collectComponents());
        return result;
    }

    public ItemStack renderStack() {
        if (renderStackDirty) {
            renderStack = createItemStack();
            renderStackDirty = false;
        }
        return renderStack;
    }

    void interact(Player player) {
        if (level == null || level.isClientSide || player.isSpectator()) return;
        ItemStack offered = player.getMainHandItem();
        ItemStack previous = displayedItem;
        if (player.isShiftKeyDown()) {
            if (!offered.isEmpty() || previous.isEmpty()) return;
            displayedItem = ItemStack.EMPTY;
        } else if (offered.isEmpty()) {
            requestSingleJump();
            return;
        } else {
            if (!previous.isEmpty() || !DollItem.canDisplay(offered)) return;
            displayedItem = offered.copyWithCount(1);
            if (!player.hasInfiniteMaterials()) {
                offered.shrink(1);
                if (offered.isEmpty()) player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            }
        }

        renderStackDirty = true;
        displayUpdatePending = true;
        if (getBlockState().getValue(DollBlock.POWERED)) syncMusicPower();
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        if (!previous.isEmpty()) {
            if (player.getMainHandItem().isEmpty()) player.setItemInHand(InteractionHand.MAIN_HAND, previous);
            else player.getInventory().placeItemBackInInventory(previous);
        }
        player.containerMenu.broadcastChanges();
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder builder) {
        super.collectImplicitComponents(builder);
        if (!displayedItem.isEmpty()) {
            builder.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(displayedItem)));
        }
        if (profile != null) builder.set(DataComponents.PROFILE, profile);
        if (customName != null) builder.set(DataComponents.CUSTOM_NAME, customName);
        if (!customData.isEmpty()) builder.set(DataComponents.CUSTOM_DATA, customData);
    }

    @Override
    protected void applyImplicitComponents(BlockEntity.DataComponentInput input) {
        super.applyImplicitComponents(input);
        ItemStack held = input.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).copyOne();
        displayedItem = !held.isEmpty() && DollItem.canDisplay(held) ? held : ItemStack.EMPTY;
        if (!displayedItem.isEmpty()) displayedItem.setCount(1);
        profile = input.get(DataComponents.PROFILE);
        customName = input.get(DataComponents.CUSTOM_NAME);
        customData = input.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
        settings = DollSettings.from(customData);
        renderStackDirty = true;
        displayUpdatePending = true;
    }

    @Override
    public void removeComponentsFromTag(CompoundTag tag) {
        super.removeComponentsFromTag(tag);
        tag.remove("DisplayedItem");
        tag.remove("DollProfile");
        tag.remove("DollDisplayName");
        tag.remove("DollCustomName");
        tag.remove("MusicStartedAt");
        tag.remove("MusicFileName");
        tag.remove("MusicFileSha256");
        tag.remove("MusicFileLooping");
        tag.remove("DollSettings");
        tag.remove("DollCustomData");
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("DisplayedItem", displayedItem.saveOptional(registries));
        if (musicStartedAt != Long.MIN_VALUE) tag.putLong("MusicStartedAt", musicStartedAt);
        if (!audioFileName.isEmpty()) {
            tag.putString("MusicFileName", audioFileName);
            tag.putString("MusicFileSha256", audioSha256);
            tag.putBoolean("MusicFileLooping", audioLooping);
        }
        if (!customData.isEmpty()) tag.put("DollCustomData", customData.copyTag());
        if (profile != null) {
            ResolvableProfile.CODEC.encodeStart(NbtOps.INSTANCE, profile)
                    .result().ifPresent(encoded -> tag.put("DollProfile", encoded));
        }
        if (customName != null) tag.putString("DollCustomName", Component.Serializer.toJson(customName, registries));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        musicStartedAt = tag.contains("MusicStartedAt") ? tag.getLong("MusicStartedAt") : Long.MIN_VALUE;
        audioFileName = tag.getString("MusicFileName");
        audioSha256 = tag.getString("MusicFileSha256");
        audioLooping = tag.getBoolean("MusicFileLooping");
        customData = tag.contains("DollCustomData", CompoundTag.TAG_COMPOUND)
                ? CustomData.of(tag.getCompound("DollCustomData")) : CustomData.EMPTY;
        if (customData.isEmpty() && tag.contains("DollSettings", CompoundTag.TAG_COMPOUND)) {
            customData = DollSettings.fromTag(tag.getCompound("DollSettings")).customData();
        }
        settings = DollSettings.from(customData);
        displayedItem = ItemStack.parseOptional(registries, tag.getCompound("DisplayedItem"));
        if (!DollItem.canDisplay(displayedItem)) displayedItem = ItemStack.EMPTY;
        if (!displayedItem.isEmpty()) displayedItem.setCount(1);
        profile = tag.contains("DollProfile")
                ? ResolvableProfile.CODEC.parse(NbtOps.INSTANCE, tag.get("DollProfile")).result().orElse(null)
                : null;
        customName = tag.contains("DollCustomName") ? parseCustomNameSafe(tag.getString("DollCustomName"), registries)
                : tag.contains("DollDisplayName") ? Component.literal(tag.getString("DollDisplayName")) : null;
        renderStackDirty = true;
        updateMusic();
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveCustomOnly(registries);
    }

    @Override
    @Nullable
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        if (!displayUpdatePending) return null;
        displayUpdatePending = false;
        return ClientboundBlockEntityDataPacket.create(this);
    }

    private void updateMusic() {
        if (level != null && level.isClientSide && !isRemoved()) DollMusic.update(this);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide && getBlockState().getValue(DollBlock.POWERED)
                && (musicStartedAt == Long.MIN_VALUE || (audioFileName.isEmpty() && audioSha256.isEmpty()
                        && !JukeboxSong.fromStack(level.registryAccess(), displayedItem).isPresent()))) {
            syncMusicPower();
        }
        updateMusic();
    }

    @Override
    public void onChunkUnloaded() {
        if (level != null && level.isClientSide) DollMusic.stop(this);
        super.onChunkUnloaded();
    }

    @Override
    public void setRemoved() {
        if (level != null && level.isClientSide) DollMusic.stop(this);
        super.setRemoved();
    }

    public void requestSingleJump() {
        if (level != null && !level.isClientSide && !getBlockState().getValue(DollBlock.POWERED)) {
            level.blockEvent(worldPosition, getBlockState().getBlock(), EVENT_SINGLE_JUMP, 0);
        }
    }

    @Override
    public boolean triggerEvent(int id, int parameter) {
        if (id == EVENT_SINGLE_JUMP) {
            if (level == null || getBlockState().getValue(DollBlock.POWERED)) return false;
            jumpStartedAt = level.getGameTime();
            if (!level.isClientSide) {
                level.playSound(null, worldPosition, ModSounds.DOLL_PRESS.get(), SoundSource.BLOCKS, 0.5F, 1.0F);
            }
            return true;
        }
        return super.triggerEvent(id, parameter);
    }

    @Override
    public void setLevel(Level level) {
        if (level != null && level != this.level && getBlockState().getValue(DollBlock.POWERED)) {
            startPoweredAnimation(level);
        }
        super.setLevel(level);
    }

    @Override
    public void setBlockState(BlockState state) {
        boolean powered = state.getValue(DollBlock.POWERED);
        if (powered != getBlockState().getValue(DollBlock.POWERED)) {
            jumpStartedAt = Long.MIN_VALUE;
            if (powered && level != null) startPoweredAnimation(level);
        }
        super.setBlockState(state);
        updateMusic();
    }

    private void startPoweredAnimation(Level level) {
        poweredStartTick = level.getGameTime() + 1L;
    }

    public double stretch(float partialTick) {
        return visualStretch(partialTick);
    }

    public boolean isJumping(float partialTick) {
        if (level == null || jumpStartedAt == Long.MIN_VALUE || getBlockState().getValue(DollBlock.POWERED)) {
            return false;
        }
        double elapsed = (double)(level.getGameTime() - jumpStartedAt) + partialTick;
        return elapsed >= 0.0D && elapsed < DollMotion.STRETCH_PERIOD_TICKS;
    }

    public float spinDegrees(float partialTick) {
        if (level == null || (settings.requiresRedstone() && !getBlockState().getValue(DollBlock.POWERED))) return 0.0F;
        long gameTime = level.getGameTime();
        long elapsed = settings.requiresRedstone() ? gameTime - poweredStartTick : gameTime;
        if (elapsed < 0L) elapsed = 0L;
        return DollMotion.configuredYawDegrees(elapsed, partialTick, settings.rotationSpeed());
    }

    public double visualStretch(float partialTick) {
        if (level == null) return 0.0D;
        long gameTime = level.getGameTime();
        boolean powered = getBlockState().getValue(DollBlock.POWERED);
        if (settings.requiresRedstone() && !powered) {
            return jumpStartedAt == Long.MIN_VALUE ? 0.0D
                    : DollMotion.singleStretch((double)(gameTime - jumpStartedAt) + partialTick);
        }
        long elapsed = settings.requiresRedstone() ? gameTime - poweredStartTick : gameTime;
        if (elapsed < 0L) elapsed = 0L;
        double phase = DollMotion.configuredStretch(elapsed, partialTick, settings);
        if (!powered && jumpStartedAt != Long.MIN_VALUE) {
            phase += DollMotion.singleStretch((double)(gameTime - jumpStartedAt) + partialTick);
        }
        return Math.clamp(phase, -1.0D, 1.0D);
    }
}
