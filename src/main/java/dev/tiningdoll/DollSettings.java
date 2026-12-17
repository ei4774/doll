package dev.tiningdoll;

import java.util.random.RandomGenerator;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

public record DollSettings(int rotationSpeed, int tilt, int longitude, int compression,
        int stretch, int deformationSpeed, int sizeX, int sizeY, int sizeZ,
        int dollTilt, int dollLongitude, boolean requiresRedstone) {
    public static final int COUNT = 12;
    public static final DollSettings DEFAULT = new DollSettings(10, 0, 0, 52, 140, 10,
            10, 10, 10, 0, 0, true);
    private static final String TAG = "DollSettings";

    public enum Group {
        ALL, ROTATION, DOLL;

        public boolean includes(int index) {
            if (index < 0 || index >= COUNT) return false;
            return switch (this) {
                case ALL -> true;
                case ROTATION -> index <= 5 || index == 7;
                case DOLL -> index == 6 || index >= 8;
            };
        }
    }

    public DollSettings {
        rotationSpeed = clamp(rotationSpeed, -100, 100);
        tilt = clamp(tilt, -1800, 1800);
        longitude = clamp(longitude, -1800, 1800);
        compression = clamp(compression, 10, 100);
        stretch = clamp(stretch, 100, 200);
        deformationSpeed = clamp(deformationSpeed, 0, 100);
        sizeX = clamp(sizeX, 2, 100);
        sizeY = clamp(sizeY, 2, 100);
        sizeZ = clamp(sizeZ, 2, 100);
        dollTilt = clamp(dollTilt, -1800, 1800);
        dollLongitude = clamp(dollLongitude, -1800, 1800);
    }

    public DollSettings(int rotationSpeed, int tilt, int longitude, int compression,
            int stretch, int deformationSpeed, int size, boolean requiresRedstone) {
        this(rotationSpeed, tilt, longitude, compression, stretch, deformationSpeed,
                size, size, size, 0, 0, requiresRedstone);
    }

    public static DollSettings from(ItemStack stack) {
        return from(stack.get(DataComponents.CUSTOM_DATA));
    }

    public static DollSettings from(CustomData data) {
        if (data == null) return DEFAULT;
        CompoundTag root = data.copyTag();
        return root.contains(TAG, CompoundTag.TAG_COMPOUND) ? fromTag(root.getCompound(TAG)) : DEFAULT;
    }

    static DollSettings fromTag(CompoundTag tag) {
        int oldSize = tag.contains("Size") ? tag.getInt("Size") : DEFAULT.sizeX();
        int longitude = tag.getInt("Longitude");
        if (tag.getInt("SchemaVersion") < 2) {
            int wrapped = Math.floorMod(longitude, 3600);
            longitude = wrapped > 1800 ? wrapped - 3600 : wrapped;
        }
        return new DollSettings(tag.contains("RotationSpeed") ? tag.getInt("RotationSpeed") : DEFAULT.rotationSpeed(),
                tag.getInt("Tilt"), longitude,
                tag.contains("Compression") ? tag.getInt("Compression") : DEFAULT.compression(),
                tag.contains("Stretch") ? tag.getInt("Stretch") : DEFAULT.stretch(),
                tag.contains("DeformationSpeed") ? tag.getInt("DeformationSpeed") : DEFAULT.deformationSpeed(),
                tag.contains("SizeX") ? tag.getInt("SizeX") : oldSize,
                tag.contains("SizeY") ? tag.getInt("SizeY") : oldSize,
                tag.contains("SizeZ") ? tag.getInt("SizeZ") : oldSize,
                tag.getInt("DollTilt"), tag.getInt("DollLongitude"),
                !tag.contains("RequiresRedstone") || tag.getBoolean("RequiresRedstone"));
    }

    public static void apply(ItemStack stack, DollSettings settings) {
        CompoundTag root = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        root.put(TAG, settings.toTag());
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(root));
    }

    public CustomData customData() {
        CompoundTag root = new CompoundTag();
        root.put(TAG, toTag());
        return CustomData.of(root);
    }

    CompoundTag toTag() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("SchemaVersion", 2);
        tag.putInt("RotationSpeed", rotationSpeed);
        tag.putInt("Tilt", tilt);
        tag.putInt("Longitude", longitude);
        tag.putInt("Compression", compression);
        tag.putInt("Stretch", stretch);
        tag.putInt("DeformationSpeed", deformationSpeed);
        tag.putInt("SizeX", sizeX);
        tag.putInt("SizeY", sizeY);
        tag.putInt("SizeZ", sizeZ);
        tag.putInt("DollTilt", dollTilt);
        tag.putInt("DollLongitude", dollLongitude);
        tag.putBoolean("RequiresRedstone", requiresRedstone);
        return tag;
    }

    public int value(int index) {
        return switch (index) {
            case 0 -> rotationSpeed;
            case 1 -> tilt;
            case 2 -> longitude;
            case 3 -> compression;
            case 4 -> stretch;
            case 5 -> deformationSpeed;
            case 6 -> sizeX;
            case 7 -> requiresRedstone ? 1 : 0;
            case 8 -> dollTilt;
            case 9 -> dollLongitude;
            case 10 -> sizeY;
            case 11 -> sizeZ;
            default -> throw new IndexOutOfBoundsException(index);
        };
    }

    public DollSettings withValue(int index, int value) {
        if (index < 0 || index >= COUNT) throw new IndexOutOfBoundsException(index);
        int[] values = values();
        values[index] = value;
        return fromValues(values);
    }

    public DollSettings mergeFrom(DollSettings source, Group group) {
        int[] values = values();
        for (int index = 0; index < COUNT; index++) {
            if (group.includes(index)) values[index] = source.value(index);
        }
        return fromValues(values);
    }

    public DollSettings randomize(Group group, RandomGenerator random) {
        int[] values = values();
        for (int index = 0; index < COUNT; index++) {
            if (index != 7 && group.includes(index)) {
                values[index] = random.nextInt(minValue(index), maxValue(index) + 1);
            }
        }
        return fromValues(values);
    }

    public static int minValue(int index) {
        return switch (index) {
            case 0 -> -100;
            case 1, 2, 8, 9 -> -1800;
            case 3 -> 10;
            case 4 -> 100;
            case 5, 7 -> 0;
            case 6, 10, 11 -> 2;
            default -> throw new IndexOutOfBoundsException(index);
        };
    }

    public static int maxValue(int index) {
        return switch (index) {
            case 1, 2, 8, 9 -> 1800;
            case 4 -> 200;
            case 7 -> 1;
            case 0, 3, 5, 6, 10, 11 -> 100;
            default -> throw new IndexOutOfBoundsException(index);
        };
    }

    public static int scale(int index) {
        return switch (index) {
            case 3, 4 -> 100;
            case 7 -> 1;
            case 0, 1, 2, 5, 6, 8, 9, 10, 11 -> 10;
            default -> throw new IndexOutOfBoundsException(index);
        };
    }

    public boolean isDefault() {
        return equals(DEFAULT);
    }

    private int[] values() {
        int[] values = new int[COUNT];
        for (int index = 0; index < COUNT; index++) values[index] = value(index);
        return values;
    }

    private static DollSettings fromValues(int[] values) {
        return new DollSettings(values[0], values[1], values[2], values[3], values[4], values[5],
                values[6], values[10], values[11], values[8], values[9], values[7] != 0);
    }

    private static int clamp(int value, int min, int max) {
        return Math.clamp(value, min, max);
    }
}
