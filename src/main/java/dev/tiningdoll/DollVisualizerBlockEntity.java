package dev.tiningdoll;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.JukeboxSong;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.loading.FMLPaths;

public final class DollVisualizerBlockEntity extends BlockEntity implements MenuProvider {
    public static final int MAX_TRACKS = 128;

    private final SimpleContainer inventory = new SimpleContainer(1) {
        @Override
        public boolean canPlaceItem(int slot, ItemStack stack) {
            return isRecord(stack);
        }

        @Override
        public void setChanged() {
            super.setChanged();
            if (level != null && !level.isClientSide && selectedFile.isEmpty()) stopPlaying();
            DollVisualizerBlockEntity.this.changed();
        }
    };
    private DollPlaybackMode playbackMode = DollPlaybackMode.SINGLE_LOOP;
    private String selectedFile = "";
    private String audioSha256 = "";
    private int amplitudeTenths = 10;
    private boolean playing;
    private long startedAt;
    private long preparation;
    private List<BlockPos> connectedDolls = List.of();
    private List<String> filePlaylist = List.of();
    private List<ItemStack> recordPlaylist = List.of();
    private int[] playOrder = new int[0];
    private int playPosition;
    private int selectedRecordIndex;
    private ItemStack activeRecord = ItemStack.EMPTY;

    public DollVisualizerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.MUSIC_VISUALIZER.get(), pos, state);
    }

    public SimpleContainer inventory() { return inventory; }
    public ItemStack record() { return inventory.getItem(0); }
    public ItemStack activeRecord() { return activeRecord; }
    public DollPlaybackMode playbackMode() { return playbackMode; }
    public String selectedFile() { return selectedFile; }
    public String audioSha256() { return audioSha256; }
    public int amplitudeTenths() { return amplitudeTenths; }
    public boolean playing() { return playing; }
    public long startedAt() { return startedAt; }
    public List<BlockPos> connectedDolls() { return connectedDolls; }
    public List<String> filePlaylist() { return filePlaylist; }
    public List<ItemStack> recordPlaylist() { return recordPlaylist; }
    public int[] playOrder() { return playOrder.clone(); }
    public int playPosition() { return playPosition; }
    public int selectedRecordIndex() { return selectedRecordIndex; }

    public boolean isRecord(ItemStack stack) {
        return level != null && isRecord(level.registryAccess(), stack);
    }

    private static boolean isRecord(HolderLookup.Provider registries, ItemStack stack) {
        return !stack.isEmpty() && JukeboxSong.fromStack(registries, stack).isPresent();
    }

    public void setAmplitudeTenths(int value) {
        int clamped = Math.clamp(value, DollVisualizerRows.MIN_AMPLITUDE, DollVisualizerRows.MAX_AMPLITUDE);
        if (amplitudeTenths == clamped) return;
        amplitudeTenths = clamped;
        changed();
    }

    public boolean selectFile(String name) {
        if (name == null || (!name.isEmpty() && !catalog().contains(name))) return false;
        if (!selectedFile.equals(name)) {
            boolean wasPlaying = playing;
            preparation++;
            playing = false;
            selectedFile = name;
            audioSha256 = "";
            clearPlaylist();
            if (!name.isEmpty()) activeRecord = ItemStack.EMPTY;
            if (wasPlaying) startPlaying();
            else changed();
        }
        return true;
    }

    public boolean stepPlaybackMode(int direction) {
        DollPlaybackMode next = playbackMode.step(direction);
        if (next == playbackMode) return false;
        boolean wasPlaying = playing;
        preparation++;
        playing = false;
        audioSha256 = "";
        playbackMode = next;
        changed();
        if (wasPlaying) startPlaying();
        return true;
    }

    /**
     * Selects a disc from the machine slot and the container directly above it. Changing the selection while
     * playing starts the chosen disc on a new server timeline so every viewer switches together.
     */
    public boolean stepRecord(int direction) {
        if (level == null || level.isClientSide || isRemoved() || direction == 0) return false;
        List<ItemStack> records = collectRecords();
        if (records.isEmpty()) return false;
        int current = sameRecordIndex(records, activeRecord);
        if (current < 0) current = sameRecordIndex(records, record());
        if (current < 0) current = direction > 0 ? -1 : 0;
        int target = Math.floorMod(current + (direction > 0 ? 1 : -1), records.size());
        return applyRecordSelection(records, target);
    }

    /** Selects a record from the current machine/container list and restarts it from the beginning if playing. */
    public boolean selectRecord(int index) {
        if (level == null || level.isClientSide || isRemoved()) return false;
        List<ItemStack> records = collectRecords();
        return index >= 0 && index < records.size() && applyRecordSelection(records, index);
    }

    private boolean applyRecordSelection(List<ItemStack> records, int target) {
        boolean wasPlaying = playing;
        preparation++;
        playing = false;
        audioSha256 = "";
        filePlaylist = List.of();
        recordPlaylist = List.copyOf(records);
        selectedRecordIndex = target;
        activeRecord = recordPlaylist.get(target).copyWithCount(1);
        prepareStartOrder(recordPlaylist.size(), target);
        if (wasPlaying) {
            rescanDolls();
            startedAt = level.getGameTime();
            playing = true;
        }
        changed();
        return true;
    }

    public List<String> catalog() {
        return DollAudioPayloads.listAudio(DollConfigFiles.audio(FMLPaths.CONFIGDIR.get()));
    }

    public List<BlockPos> scanDolls() {
        if (level == null || level.isClientSide) return connectedDolls;
        rescanDolls();
        changed();
        return connectedDolls;
    }

    private void rescanDolls() {
        connectedDolls = DollVisualizerRows.find(level, worldPosition);
    }

    public boolean startPlaying() {
        if (level == null || level.isClientSide || isRemoved()) return false;
        if (selectedFile.isEmpty()) return startRecordPlayback();
        return startFilePlayback();
    }

    private boolean startRecordPlayback() {
        List<ItemStack> records = collectRecords();
        if (records.isEmpty()) return false;
        preparation++;
        filePlaylist = List.of();
        recordPlaylist = records;
        int selected = sameRecordIndex(records, activeRecord);
        if (selected < 0) selected = sameRecordIndex(records, record());
        if (selected < 0 && selectedRecordIndex < records.size()) selected = selectedRecordIndex;
        if (selected < 0) selected = 0;
        selectedRecordIndex = selected;
        prepareStartOrder(records.size(), selected);
        activeRecord = recordPlaylist.get(playOrder[playPosition]).copyWithCount(1);
        audioSha256 = "";
        rescanDolls();
        startedAt = level.getGameTime();
        playing = true;
        changed();
        return true;
    }

    private boolean startFilePlayback() {
        List<String> catalog = catalog();
        if (!catalog.contains(selectedFile)) return false;
        filePlaylist = catalog;
        recordPlaylist = List.of();
        activeRecord = ItemStack.EMPTY;
        int selected = filePlaylist.indexOf(selectedFile);
        prepareStartOrder(filePlaylist.size(), selected);
        selectedFile = filePlaylist.get(playOrder[playPosition]);
        rescanDolls();
        return beginFileTrack(selectedFile);
    }

    private List<ItemStack> collectRecords() {
        List<ItemStack> records = new ArrayList<>();
        if (!record().isEmpty() && isRecord(record())) {
            records.add(record().copyWithCount(1));
        }
        if (level != null && level.getBlockEntity(worldPosition.above()) instanceof Container container) {
            for (int slot = 0; slot < container.getContainerSize() && records.size() < MAX_TRACKS; slot++) {
                ItemStack stack = container.getItem(slot);
                if (!isRecord(stack)) continue;
                int copies = Math.min(stack.getCount(), MAX_TRACKS - records.size());
                for (int copy = 0; copy < copies; copy++) records.add(stack.copyWithCount(1));
            }
        }
        return List.copyOf(records);
    }

    private void prepareStartOrder(int size, int selectedIndex) {
        int selected = Math.clamp(selectedIndex, 0, Math.max(0, size - 1));
        switch (playbackMode) {
            case SINGLE_LOOP -> {
                playOrder = new int[] {selected};
                playPosition = 0;
            }
            case LIST_LOOP -> {
                playOrder = identityOrder(size);
                playPosition = selected;
            }
            case SHUFFLE -> {
                playOrder = shuffledOrder(size, -1);
                if (selected >= 0) {
                    int selectedPosition = 0;
                    while (playOrder[selectedPosition] != selected) selectedPosition++;
                    playOrder[selectedPosition] = playOrder[0];
                    playOrder[0] = selected;
                }
                playPosition = 0;
            }
        }
    }

    private static int sameRecordIndex(List<ItemStack> records, ItemStack target) {
        if (target.isEmpty()) return -1;
        for (int index = 0; index < records.size(); index++) {
            if (ItemStack.isSameItemSameComponents(records.get(index), target)) return index;
        }
        return -1;
    }

    private boolean advanceOrder() {
        if (playbackMode == DollPlaybackMode.SINGLE_LOOP || playOrder.length == 0) return false;
        if (playbackMode == DollPlaybackMode.LIST_LOOP) {
            playPosition = (playPosition + 1) % playOrder.length;
            return true;
        }
        if (playPosition + 1 < playOrder.length) {
            playPosition++;
            return true;
        }
        int previous = playOrder[playPosition];
        playOrder = shuffledOrder(playOrder.length, previous);
        playPosition = 0;
        return playOrder.length > 0;
    }

    private static int[] identityOrder(int size) {
        int[] order = new int[size];
        for (int index = 0; index < size; index++) order[index] = index;
        return order;
    }

    private int[] shuffledOrder(int size, int avoidFirst) {
        int[] order = identityOrder(size);
        RandomSource random = RandomSource.create(level.getRandom().nextLong());
        for (int index = order.length - 1; index > 0; index--) {
            int swap = random.nextInt(index + 1);
            int value = order[index];
            order[index] = order[swap];
            order[swap] = value;
        }
        if (avoidFirst >= 0 && order.length > 1 && order[0] == avoidFirst) {
            int other = 1 + random.nextInt(order.length - 1);
            order[0] = order[other];
            order[other] = avoidFirst;
        }
        return order;
    }

    private boolean beginFileTrack(String track) {
        long request = ++preparation;
        var server = level.getServer();
        if (server == null) return false;
        playing = true;
        audioSha256 = "";
        startedAt = level.getGameTime();
        changed();
        // Hashing source files is disk work; finalize the session only after returning to the server thread.
        Util.nonCriticalIoPool().execute(() -> {
            var selection = DollAudioPayloads.selectAudio(DollConfigFiles.audio(FMLPaths.CONFIGDIR.get()), track);
            server.execute(() -> {
                if (isRemoved() || level == null || level.getBlockEntity(worldPosition) != this
                        || preparation != request || !playing || !selectedFile.equals(track)) return;
                if (selection == null) {
                    stopPlaying();
                    return;
                }
                audioSha256 = selection.sha256();
                startedAt = level.getGameTime();
                changed();
            });
        });
        return true;
    }

    public boolean advanceTrack(long expectedStart) {
        if (level == null || level.isClientSide || !playing || startedAt != expectedStart
                || playbackMode == DollPlaybackMode.SINGLE_LOOP) return false;
        if (!selectedFile.isEmpty() && audioSha256.isEmpty()) return false;
        if (!advanceOrder()) return false;
        if (selectedFile.isEmpty()) {
            if (recordPlaylist.isEmpty() || playPosition >= playOrder.length) return false;
            selectedRecordIndex = playOrder[playPosition];
            activeRecord = recordPlaylist.get(selectedRecordIndex).copyWithCount(1);
            preparation++;
            audioSha256 = "";
            startedAt = level.getGameTime();
            changed();
            return true;
        }
        if (filePlaylist.isEmpty() || playPosition >= playOrder.length) return false;
        String track = filePlaylist.get(playOrder[playPosition]);
        selectedFile = track;
        return beginFileTrack(track);
    }

    public void stopPlaying() {
        preparation++;
        playing = false;
        audioSha256 = "";
        changed();
    }

    private void clearPlaylist() {
        filePlaylist = List.of();
        recordPlaylist = List.of();
        playOrder = new int[0];
        playPosition = 0;
    }

    private void changed() {
        setChanged();
        if (level != null && !level.isClientSide && !isRemoved()) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.doll.music_visualizer");
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new DollVisualizerMenu(id, inventory, this);
    }

    public void writeOpeningData(RegistryFriendlyByteBuf buffer) {
        buffer.writeBlockPos(worldPosition);
        List<String> files = catalog();
        buffer.writeVarInt(files.size());
        for (String file : files) buffer.writeUtf(file, 255);
        List<ItemStack> records = collectRecords();
        buffer.writeVarInt(records.size());
        for (ItemStack record : records) ItemStack.STREAM_CODEC.encode(buffer, record);
    }

    public List<ItemStack> recordCatalog() {
        return collectRecords().stream().map(stack -> stack.copyWithCount(1)).toList();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("Record", record().saveOptional(registries));
        tag.put("ActiveRecord", activeRecord.saveOptional(registries));
        tag.putString("SelectedFile", selectedFile);
        tag.putString("AudioSha256", audioSha256);
        tag.putInt("Amplitude", amplitudeTenths);
        tag.putBoolean("Playing", playing);
        tag.putLong("StartedAt", startedAt);
        tag.putString("PlaybackMode", playbackMode.id());
        tag.putLongArray("ConnectedDolls", connectedDolls.stream().mapToLong(BlockPos::asLong).toArray());
        ListTag files = new ListTag();
        for (String file : filePlaylist) files.add(StringTag.valueOf(file));
        tag.put("FilePlaylist", files);
        ListTag records = new ListTag();
        for (ItemStack stack : recordPlaylist) records.add(stack.saveOptional(registries));
        tag.put("RecordPlaylist", records);
        tag.putIntArray("PlayOrder", playOrder);
        tag.putInt("PlayPosition", playPosition);
        tag.putInt("SelectedRecordIndex", selectedRecordIndex);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        clearPlaylist();
        inventory.setItem(0, ItemStack.parseOptional(registries, tag.getCompound("Record")));
        if (!record().isEmpty()) record().setCount(1);
        selectedFile = tag.getString("SelectedFile");
        if (!DollAudioPayloads.isSafeAudioName(selectedFile)) selectedFile = "";
        playbackMode = DollPlaybackMode.byId(tag.getString("PlaybackMode"));
        audioSha256 = tag.getString("AudioSha256");
        if (!audioSha256.matches("[0-9a-f]{64}")) audioSha256 = "";
        amplitudeTenths = Math.clamp(tag.contains("Amplitude") ? tag.getInt("Amplitude") : 10,
                DollVisualizerRows.MIN_AMPLITUDE, DollVisualizerRows.MAX_AMPLITUDE);
        playing = tag.getBoolean("Playing");
        startedAt = tag.getLong("StartedAt");
        ListTag files = tag.getList("FilePlaylist", StringTag.TAG_STRING);
        List<String> savedFiles = new ArrayList<>();
        for (int index = 0; index < files.size() && savedFiles.size() < MAX_TRACKS; index++) {
            String name = files.getString(index);
            if (DollAudioPayloads.isSafeAudioName(name)) savedFiles.add(name);
        }
        filePlaylist = List.copyOf(savedFiles);
        ListTag records = tag.getList("RecordPlaylist", CompoundTag.TAG_COMPOUND);
        List<ItemStack> savedRecords = new ArrayList<>();
        for (int index = 0; index < records.size() && savedRecords.size() < MAX_TRACKS; index++) {
            ItemStack stack = ItemStack.parseOptional(registries, records.getCompound(index));
            if (isRecord(registries, stack)) savedRecords.add(stack.copyWithCount(1));
        }
        recordPlaylist = List.copyOf(savedRecords);
        int[] savedOrder = tag.getIntArray("PlayOrder");
        playOrder = validOrder(savedOrder, selectedFile.isEmpty()
                ? recordPlaylist.size() : filePlaylist.size()) ? savedOrder.clone() : new int[0];
        playPosition = playOrder.length == 0 ? 0
                : Math.clamp(tag.getInt("PlayPosition"), 0, playOrder.length - 1);
        ItemStack savedActive = ItemStack.parseOptional(registries, tag.getCompound("ActiveRecord"));
        activeRecord = isRecord(registries, savedActive)
                ? savedActive.copyWithCount(1)
                : recordPlaylist.isEmpty() ? ItemStack.EMPTY : recordPlaylist.getFirst().copyWithCount(1);
        int activeIndex = sameRecordIndex(recordPlaylist, activeRecord);
        selectedRecordIndex = activeIndex >= 0 ? activeIndex
                : Math.clamp(tag.getInt("SelectedRecordIndex"), 0, Math.max(0, recordPlaylist.size() - 1));
        ArrayList<BlockPos> row = new ArrayList<>();
        Set<BlockPos> seenPositions = new HashSet<>();
        for (long packed : tag.getLongArray("ConnectedDolls")) {
            BlockPos pos = BlockPos.of(packed);
            if (row.size() >= DollVisualizerRows.MAX_DOLLS) break;
            if (seenPositions.add(pos) && pos.distSqr(worldPosition) <= 64.0D * 64.0D) row.add(pos);
        }
        connectedDolls = List.copyOf(row);
        if (level != null && level.isClientSide) updateClient();
    }

    private static boolean validOrder(int[] order, int size) {
        if (size <= 0 || order.length != size) return false;
        boolean[] seen = new boolean[size];
        for (int value : order) {
            if (value < 0 || value >= size || seen[value]) return false;
            seen[value] = true;
        }
        return true;
    }

    private boolean validCurrentOrder(int size) {
        if (playbackMode == DollPlaybackMode.SINGLE_LOOP) {
            return size > 0 && playOrder.length == 1 && playOrder[0] >= 0 && playOrder[0] < size;
        }
        return validOrder(playOrder, size);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.put("Record", record().saveOptional(registries));
        tag.put("ActiveRecord", activeRecord.saveOptional(registries));
        tag.putString("SelectedFile", selectedFile);
        tag.putString("AudioSha256", audioSha256);
        tag.putInt("Amplitude", amplitudeTenths);
        tag.putBoolean("Playing", playing);
        tag.putLong("StartedAt", startedAt);
        tag.putString("PlaybackMode", playbackMode.id());
        tag.putLongArray("ConnectedDolls", connectedDolls.stream().mapToLong(BlockPos::asLong).toArray());
        return tag;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    private void updateClient() {
        if (level != null && level.isClientSide && !isRemoved()) {
            dev.tiningdoll.client.DollVisualizerClient.update(this);
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide && playing) resumePlayback();
        updateClient();
    }

    private void resumePlayback() {
        if (!selectedFile.isEmpty()) {
            if (filePlaylist.contains(selectedFile) && validCurrentOrder(filePlaylist.size())
                    && filePlaylist.get(playOrder[playPosition]).equals(selectedFile)) {
                beginFileTrack(selectedFile);
            } else if (!startPlaying()) {
                stopPlaying();
            }
            return;
        }
        if (!recordPlaylist.isEmpty() && validCurrentOrder(recordPlaylist.size())
                && !activeRecord.isEmpty()) {
            preparation++;
            audioSha256 = "";
            rescanDolls();
            startedAt = level.getGameTime();
            playing = true;
            changed();
        } else if (!startPlaying()) {
            stopPlaying();
        }
    }

    @Override
    public void onChunkUnloaded() {
        if (level != null && level.isClientSide) dev.tiningdoll.client.DollVisualizerClient.stop(this);
        super.onChunkUnloaded();
    }

    @Override
    public void setRemoved() {
        preparation++;
        if (level != null && level.isClientSide) dev.tiningdoll.client.DollVisualizerClient.stop(this);
        super.setRemoved();
    }
}
