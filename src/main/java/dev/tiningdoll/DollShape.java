package dev.tiningdoll;

import java.util.EnumMap;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

final class DollShape {
    private static final EnumMap<Direction, VoxelShape> SHAPES = new EnumMap<>(Direction.class);

    static {
        VoxelShape[] parts = {
                Block.box(3.43, 6.11, 2.41, 12.57, 15.25, 11.55),
                Block.box(4.65, 1.52, 5.08, 11.35, 7.01, 8.89),
                Block.box(2.55, 4.63, 7.347, 5.9, 7.24, 11.73),
                Block.box(2.55, 2.014, 8.19, 5.9, 4.63, 12.574),
                Block.box(3.23, 0, 5.404, 7.878, 2.95, 9.31),
                Block.box(2.135, 0, 9.31, 6.78, 2.95, 13.225),
                Block.box(10.1, 4.63, 7.347, 13.45, 7.24, 11.73),
                Block.box(10.1, 2.014, 8.19, 13.45, 4.63, 12.574),
                Block.box(8.122, 0, 5.404, 12.77, 2.95, 9.31),
                Block.box(9.22, 0, 9.31, 13.865, 2.95, 13.225)
        };
        SHAPES.put(Direction.SOUTH, Shapes.or(Shapes.empty(), parts));
        for (Direction facing = Direction.WEST; facing != Direction.SOUTH; facing = facing.getClockWise()) {
            for (int i = 0; i < parts.length; i++) {
                var box = parts[i].bounds();
                parts[i] = Shapes.box(1 - box.maxZ, box.minY, box.minX, 1 - box.minZ, box.maxY, box.maxX);
            }
            SHAPES.put(facing, Shapes.or(Shapes.empty(), parts));
        }
    }

    private DollShape() {
    }

    static VoxelShape facing(Direction direction) {
        return SHAPES.get(direction);
    }
}
