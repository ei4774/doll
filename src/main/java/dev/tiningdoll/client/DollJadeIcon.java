package dev.tiningdoll.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.tiningdoll.DollBlock;
import dev.tiningdoll.DollBlockEntity;
import dev.tiningdoll.DollItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec2;
import snownee.jade.api.ui.Element;

final class DollJadeIcon extends Element {
    private static final float MAX_VIEWPORT = 72.0F;
    private final DollBlockEntity doll;
    private final ItemStack stack;
    private final float viewport;
    private final float pixelsPerBlock;

    DollJadeIcon(DollBlockEntity doll) {
        this.doll = doll;
        stack = doll.createItemStack();
        double radius = DollVisualizerClient.renderRadius(doll);
        viewport = (float)Math.clamp(Math.ceil(radius * 20.0D + 4.0D), 18.0D, MAX_VIEWPORT);
        pixelsPerBlock = (float)Math.min(10.0D, (viewport - 4.0D) / (radius * 2.0D));
    }

    @Override
    public Vec2 getSize() {
        return new Vec2(viewport, viewport);
    }

    @Override
    public void render(GuiGraphics graphics, float x, float y, float maxX, float maxY) {
        if (doll.isRemoved() || doll.getLevel() == null) return;
        Minecraft minecraft = Minecraft.getInstance();
        float partialTick = minecraft.getTimer().getGameTimeDeltaPartialTick(true);
        PoseStack pose = graphics.pose();
        graphics.flush();
        pose.pushPose();
        try {
            // Keep small and normal dolls at a common pixel scale; fit oversized or nested dolls inside the icon.
            pose.translate(x + viewport / 2.0F, y + viewport / 2.0F, 150.0F);
            pose.scale(pixelsPerBlock, -pixelsPerBlock, pixelsPerBlock);
            pose.mulPose(Axis.XP.rotationDegrees(25.0F));
            pose.mulPose(Axis.YP.rotationDegrees(-33.0F));
            pose.translate(-0.5D, 0.0D, -0.5D);
            pose.rotateAround(Axis.YP.rotationDegrees(-doll.getBlockState().getValue(DollBlock.FACING).toYRot()),
                    0.5F, 0.0F, 0.5F);
            pose.mulPose(DollVisualizerClient.transform(doll, partialTick));
            Lighting.setupFor3DItems();
            DollVisual.renderBlock(minecraft.getItemRenderer(), stack, DollItem.held(stack), doll.getLevel(),
                    pose, graphics.bufferSource(), 15728880, OverlayTexture.NO_OVERLAY);
            graphics.flush();
        } finally {
            pose.popPose();
            Lighting.setupFor3DItems();
        }
    }

    @Override
    public String getMessage() {
        return stack.getHoverName().getString();
    }
}
