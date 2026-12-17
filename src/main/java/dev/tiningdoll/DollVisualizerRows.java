package dev.tiningdoll;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

public final class DollVisualizerRows {
    public static final int SEARCH_RADIUS = 8;
    public static final int MAX_DOLLS = 128;
    public static final int MAX_STRETCH = 20;
    public static final int MIN_AMPLITUDE = 2;
    public static final int MAX_AMPLITUDE = 50;

    private DollVisualizerRows() {
    }

    public static List<BlockPos> find(Level level, BlockPos origin) {
        List<BlockPos> best = List.of();
        double bestDistance = Double.POSITIVE_INFINITY;
        Set<RowKey> examined = new HashSet<>();
        for (int y = -1; y <= 1; y++) {
            for (int x = -SEARCH_RADIUS; x <= SEARCH_RADIUS; x++) {
                for (int z = -SEARCH_RADIUS; z <= SEARCH_RADIUS; z++) {
                    BlockPos seed = origin.offset(x, y, z);
                    if (!isDoll(level, seed)) continue;
                    for (Direction axis : new Direction[] {Direction.EAST, Direction.SOUTH}) {
                        BlockPos first = seed;
                        while (isDoll(level, first.relative(axis.getOpposite()))) {
                            first = first.relative(axis.getOpposite());
                        }
                        if (!examined.add(new RowKey(first, axis))) continue;
                        List<BlockPos> completeRow = new ArrayList<>();
                        BlockPos current = first;
                        double distance = Double.POSITIVE_INFINITY;
                        int contactIndex = -1;
                        while (isDoll(level, current)) {
                            if (contactIndex < 0 && current.distSqr(origin) == 1.0D) {
                                contactIndex = completeRow.size();
                            }
                            completeRow.add(current.immutable());
                            distance = Math.min(distance, current.distSqr(origin));
                            current = current.relative(axis);
                        }
                        if (contactIndex < 0) continue;
                        int start = Math.clamp(contactIndex - MAX_DOLLS / 2, 0,
                                Math.max(0, completeRow.size() - MAX_DOLLS));
                        List<BlockPos> row = List.copyOf(completeRow.subList(start,
                                Math.min(completeRow.size(), start + MAX_DOLLS)));
                        if (distance < bestDistance || (distance == bestDistance && row.size() > best.size())) {
                            best = List.copyOf(row);
                            bestDistance = distance;
                        }
                    }
                }
            }
        }
        return best;
    }

    public static boolean isDoll(Level level, BlockPos pos) {
        return level.hasChunkAt(pos) && level.getBlockState(pos).getBlock() instanceof DollBlock;
    }

    private record RowKey(BlockPos start, Direction axis) {
    }
}
