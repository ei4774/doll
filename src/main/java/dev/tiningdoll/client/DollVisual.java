package dev.tiningdoll.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.tiningdoll.DollMotion;
import dev.tiningdoll.DollSettings;
import dev.tiningdoll.DollItem;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

final class DollVisual {
    private static final float ITEM_SCALE = 0.35F;
    private static final float HEAD_SCALE = 0.625F;
    private static final double HEAD_LAYER_CLEARANCE = 0.03125D;

    private DollVisual() {
    }

    static void onHead(PoseStack pose) {
        pose.translate(0.5D, 0.5D, 0.5D);
        pose.scale(1.6F, -1.6F, -1.6F);
        pose.translate(0.0D, -0.25D - HEAD_LAYER_CLEARANCE, 0.0D);
        pose.mulPose(Axis.YP.rotationDegrees(180.0F));
        pose.scale(HEAD_SCALE, -HEAD_SCALE, -HEAD_SCALE);
        pose.translate(-0.5D, 0D, -0.5D);
    }

    static void render(ItemRenderer renderer, ItemStack doll, ItemStack held, @Nullable Level level,
            PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        render(renderer, doll, held, level, pose, buffers, light, overlay, 1, true);
    }

    static void renderBlock(ItemRenderer renderer, ItemStack doll, ItemStack held, @Nullable Level level,
            PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        render(renderer, doll, held, level, pose, buffers, light, overlay, 1, false);
    }

    private static void render(ItemRenderer renderer, ItemStack doll, ItemStack held, @Nullable Level level,
            PoseStack pose, MultiBufferSource buffers, int light, int overlay, int layer, boolean applyPose) {
        if (applyPose) {
            pose.pushPose();
            DollSettings settings = DollSettings.from(doll);
            boolean animate = level != null && !settings.requiresRedstone();
            long time = level == null ? 0L : level.getGameTime();
            float partialTick = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true);
            float degrees = animate ? DollMotion.configuredYawDegrees(time, partialTick, settings.rotationSpeed()) : 0.0F;
            double stretch = animate ? DollMotion.configuredStretch(time, partialTick, settings) : 0.0D;
            pose.mulPose(DollMotion.configuredTransform(settings, degrees, stretch));
        }
        DollSkinRenderer.render(doll, pose, buffers, light, overlay);
        if (held.isEmpty()) {
            if (applyPose) pose.popPose();
            return;
        }

        pose.pushPose();
        pose.translate(8.0D / 16.0D, 4.05D / 16.0D, 12.35D / 16.0D);
        pose.scale(ITEM_SCALE, ITEM_SCALE, ITEM_SCALE);
        if (held.getItem() instanceof DollItem) {
            if (layer < DollItem.MAX_LAYERS) {
                pose.translate(-0.5D, -0.5D, -0.5D);
                render(renderer, held, DollItem.held(held), level,
                        pose, buffers, light, overlay, layer + 1, true);
            }
        } else {
            renderer.renderStatic(held, ItemDisplayContext.NONE, light, overlay, pose, buffers, level, 0);
        }
        pose.popPose();
        if (applyPose) pose.popPose();
    }

    static double renderRadius(ItemStack doll) {
        return renderRadius(doll, 1);
    }

    private static double renderRadius(ItemStack doll, int layer) {
        DollSettings settings = DollSettings.from(doll);
        double radius = 1.35D;
        ItemStack held = DollItem.held(doll);
        if (!held.isEmpty()) {
            double heldRadius = held.getItem() instanceof DollItem && layer < DollItem.MAX_LAYERS
                    ? renderRadius(held, layer + 1) : 1.5D;
            // The held doll's bottom pivot is offset from its parent's bottom pivot.
            radius = Math.max(radius, 0.5D + ITEM_SCALE * heldRadius);
        }
        double horizontal = DollMotion.configuredHorizontalScale(-1.0D, settings);
        double maxScale = Math.max(horizontal * Math.max(settings.sizeX(), settings.sizeZ()) / 10.0D,
                settings.stretch() / 100.0D * settings.sizeY() / 10.0D);
        return radius * maxScale;
    }
}
