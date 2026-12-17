package dev.tiningdoll.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import dev.tiningdoll.DollBlock;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.FastColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class DollParticles {
    private static final int[][] PANELS = {
            {0, 8, 32, 8, 32, 0}, {16, 20, 24, 12, 0, 16},
            {40, 20, 14, 12, 0, 16}, {32, 52, 14, 12, 16, 0},
            {0, 20, 16, 12, 0, 16}, {16, 52, 16, 12, -16, 0}
    };

    private DollParticles() {
    }

    static void destroy(BlockState state, ClientLevel level, BlockPos pos, ParticleEngine manager) {
        List<AABB> parts = partBoxes(state.getValue(DollBlock.FACING));
        ItemStack doll = level.getBlockEntity(pos) instanceof dev.tiningdoll.DollBlockEntity blockEntity
                ? blockEntity.createItemStack() : new ItemStack(dev.tiningdoll.ModBlocks.DOLL_ITEM.get());
        int[] pixels = DollSkinRenderer.pixels(doll);
        Random random = new Random();
        for (int part = 0; part < parts.size(); part++) {
            AABB box = parts.get(part);
            int count = part == 0 ? 30 : part == 1 ? 10 : 3;
            for (int i = 0; i < count; i++) {
                double x = box.minX + random.nextDouble() * (box.maxX - box.minX);
                double y = box.minY + random.nextDouble() * (box.maxY - box.minY);
                double z = box.minZ + random.nextDouble() * (box.maxZ - box.minZ);
                int color = sample(pixels, part, random);
                spawn(state, pos, manager, x, y, z, x - 0.5D, y - 0.5D, z - 0.5D, color, 1.0F);
            }
        }
    }

    static boolean hit(BlockState state, ClientLevel level, HitResult target, ParticleEngine manager) {
        if (!(target instanceof BlockHitResult blockHit)) return false;
        BlockPos pos = blockHit.getBlockPos();
        if (!(level.getBlockEntity(pos) instanceof dev.tiningdoll.DollBlockEntity blockEntity)) return true;
        Vec3 point = target.getLocation().subtract(pos.getX(), pos.getY(), pos.getZ());
        List<AABB> parts = partBoxes(state.getValue(DollBlock.FACING));
        for (int part = 0; part < parts.size(); part++) {
            if (!parts.get(part).inflate(1.0E-5D).contains(point)) continue;
            Direction side = blockHit.getDirection();
            Vec3 samplePoint = point.add(side.getStepX() * 0.02D, side.getStepY() * 0.02D, side.getStepZ() * 0.02D);
            int color = sample(DollSkinRenderer.pixels(blockEntity.createItemStack()), part, new Random());
            spawn(state, pos, manager, samplePoint.x, samplePoint.y, samplePoint.z,
                    0.0D, 0.0D, 0.0D, color, 0.6F);
            return true;
        }
        return true;
    }

    private static void spawn(BlockState state, BlockPos pos, ParticleEngine manager, double x, double y, double z,
            double vx, double vy, double vz, int color, float scale) {
        BlockParticleOption option = new BlockParticleOption(ParticleTypes.BLOCK, state).setPos(pos);
        Particle particle = manager.createParticle(option, pos.getX() + x, pos.getY() + y, pos.getZ() + z, vx, vy, vz);
        if (particle == null) return;
        if (color != 0) {
            particle.setColor(
                    FastColor.ABGR32.red(color) / 255.0F,
                    FastColor.ABGR32.green(color) / 255.0F,
                    FastColor.ABGR32.blue(color) / 255.0F);
        }
        if (scale != 1.0F) particle.scale(scale);
    }

    private static int sample(int[] pixels, int part, Random random) {
        if (pixels == null || pixels.length != 4096) return 0;
        int[] panel = PANELS[part < 2 ? part : 1 + part / 2];
        int x = panel[0] + random.nextInt(panel[2]);
        int y = panel[1] + random.nextInt(panel[3]);
        int outer = pixels[(y + panel[5]) * 64 + x + panel[4]];
        if ((outer >>> 24) >= 26) return outer;
        int base = pixels[y * 64 + x];
        return (base >>> 24) >= 26 ? base : 0;
    }

    private static List<AABB> partBoxes(Direction facing) {
        List<AABB> boxes = new ArrayList<>(List.of(
                box(3.43, 6.11, 2.41, 12.57, 15.25, 11.55),
                box(4.65, 1.52, 5.08, 11.35, 7.01, 8.89),
                box(2.55, 4.63, 7.347, 5.9, 7.24, 11.73),
                box(2.55, 2.014, 8.19, 5.9, 4.63, 12.574),
                box(10.1, 4.63, 7.347, 13.45, 7.24, 11.73),
                box(10.1, 2.014, 8.19, 13.45, 4.63, 12.574),
                box(3.23, 0, 5.404, 7.878, 2.95, 9.31),
                box(2.135, 0, 9.31, 6.78, 2.95, 13.225),
                box(8.122, 0, 5.404, 12.77, 2.95, 9.31),
                box(9.22, 0, 9.31, 13.865, 2.95, 13.225)));
        int turns = switch (facing) {
            case SOUTH -> 0;
            case WEST -> 1;
            case NORTH -> 2;
            case EAST -> 3;
            default -> 0;
        };
        for (int turn = 0; turn < turns; turn++) {
            for (int i = 0; i < boxes.size(); i++) {
                AABB box = boxes.get(i);
                boxes.set(i, new AABB(1 - box.maxZ, box.minY, box.minX,
                        1 - box.minZ, box.maxY, box.maxX));
            }
        }
        return boxes;
    }

    private static AABB box(double x1, double y1, double z1, double x2, double y2, double z2) {
        return new AABB(x1 / 16.0D, y1 / 16.0D, z1 / 16.0D,
                x2 / 16.0D, y2 / 16.0D, z2 / 16.0D);
    }
}
