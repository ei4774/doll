package dev.tiningdoll.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.tiningdoll.DollBlock;
import dev.tiningdoll.DollBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class DollRenderer implements BlockEntityRenderer<DollBlockEntity> {
    private final ItemRenderer itemRenderer;

    public DollRenderer(BlockEntityRendererProvider.Context context) {
        itemRenderer = context.getItemRenderer();
    }

    @Override
    public void render(DollBlockEntity doll, float partialTick, PoseStack pose,
            MultiBufferSource buffers, int light, int overlay) {
        float yaw = -doll.getBlockState().getValue(DollBlock.FACING).toYRot();
        pose.pushPose();
        pose.rotateAround(Axis.YP.rotationDegrees(yaw), 0.5F, 0.0F, 0.5F);
        pose.mulPose(DollVisualizerClient.transform(doll, partialTick));
        ItemStack stack = doll.createItemStack();
        DollVisual.renderBlock(itemRenderer, stack, doll.getDisplayedItem(), doll.getLevel(),
                pose, buffers, light, overlay);
        pose.popPose();
    }

    @Override
    public AABB getRenderBoundingBox(DollBlockEntity doll) {
        double radius = DollVisualizerClient.renderRadius(doll);
        Vec3 pivot = Vec3.atBottomCenterOf(doll.getBlockPos());
        return new AABB(pivot.x - radius, pivot.y - radius, pivot.z - radius,
                pivot.x + radius, pivot.y + radius, pivot.z + radius);
    }

    @Override
    public boolean shouldRender(DollBlockEntity doll, Vec3 camera) {
        return getRenderBoundingBox(doll).distanceToSqr(camera) <= getViewDistance() * getViewDistance();
    }
}
