package dev.tiningdoll.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.tiningdoll.DollItem;
import dev.tiningdoll.DollMotion;
import dev.tiningdoll.DollSettings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Draws live rotation, deform-range and doll previews from unsaved configuration-machine drafts. */
final class DollConfigPreview {
    private static final int PANEL_HEADER = 14;
    private static final int AXIS_COLOR = 0xFFFFD36A;
    private static final int AXIS_NEGATIVE_COLOR = 0xFF806B38;
    private static final int RING_POSITIVE_COLOR = 0xFF7FE7D9;
    private static final int RING_NEGATIVE_COLOR = 0xFFFF9A76;
    private static final int RING_STOPPED_COLOR = 0xFF9AA8AD;
    private static final int SPINDLE_COLOR = 0xFFF2F2F2;
    private static final double VIBRATION_AMPLITUDE = 2.6D;

    private DollConfigPreview() {
    }

    static void renderRotation(GuiGraphics graphics, Font font, int x, int y, int width, int height,
            DollSettings settings) {
        renderPanel(graphics, font, x, y, width, height, Component.translatable("gui.doll.config.preview_rotation"));
        renderMotionLayer(graphics, x, y, width, height, settings);
    }

    static void renderDoll(GuiGraphics graphics, Font font, int x, int y, int width, int height,
            DollSettings settings, ItemStack source, String skinName, float viewYaw, float viewPitch) {
        renderPanel(graphics, font, x, y, width, height, Component.translatable("gui.doll.config.preview_doll"));
        Component hint = Component.translatable("gui.doll.config.preview_drag_hint");
        graphics.drawString(font, hint, x + width - font.width(hint) - 6, y + 3, 0xFFADB5BD, false);
        if (!renderDollModel(graphics, x, y, width, height, settings, source, skinName,
                false, viewYaw, viewPitch, true)) {
            renderPlaceholder(graphics, font, x, y, width, height);
        }
    }

    /** Main-page preview: only the live animated doll, without editing guides. */
    static void renderAnimatedDoll(GuiGraphics graphics, Font font, int x, int y, int width, int height,
            DollSettings settings, ItemStack source, String skinName) {
        renderPanel(graphics, font, x, y, width, height, Component.translatable("gui.doll.config.preview_doll"));
        if (!renderDollModel(graphics, x, y, width, height, settings, source, skinName,
                true, -33.0F, 25.0F, false)) {
            renderPlaceholder(graphics, font, x, y, width, height);
        }
    }

    private static void renderMotionLayer(GuiGraphics graphics, int x, int y, int width, int height,
            DollSettings settings) {
        int centerX = x + width / 2;
        int centerY = y + PANEL_HEADER + (height - PANEL_HEADER) / 2;
        int extent = Math.min(width - 32, height - PANEL_HEADER - 16);
        double axisLength = Math.clamp(extent * 0.49D, 14.0D, 30.0D);
        double baseRingRadius = Math.clamp(extent * 0.40D, 11.0D, 25.0D);

        long ticks = Minecraft.getInstance().level == null ? 0L : Minecraft.getInstance().level.getGameTime();
        float partialTick = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true);
        double timeSeconds = (ticks + partialTick) / 20.0D;
        double deformationSpeed = settings.deformationSpeed() / 10.0D;
        double vibration = deformationSpeed <= 0.0D ? 0.0D
                : Math.sin(timeSeconds * (4.0D + deformationSpeed * 2.8D)) * VIBRATION_AMPLITUDE;
        double ringRadius = baseRingRadius + vibration;

        Vec3 axis = axisVector(settings);
        Vec3 reference = Math.abs(axis.y()) < 0.9D ? new Vec3(0.0D, 1.0D, 0.0D) : new Vec3(1.0D, 0.0D, 0.0D);
        Vec3 first = normalize(cross(axis, reference));
        Vec3 second = normalize(cross(axis, first));

        drawSpindle(graphics, centerX, centerY, extent, settings);
        drawProjectedLine(graphics, centerX, centerY, scale(axis, axisLength, -1.0D), AXIS_NEGATIVE_COLOR, 1);
        drawProjectedLine(graphics, centerX, centerY, scale(axis, axisLength, 1.0D), AXIS_COLOR, 2);
        int ringColor = settings.rotationSpeed() > 0 ? RING_POSITIVE_COLOR
                : settings.rotationSpeed() < 0 ? RING_NEGATIVE_COLOR : RING_STOPPED_COLOR;
        double[] previous = project(ringPoint(first, second, 0.0D, ringRadius));
        for (int segment = 1; segment <= 56; segment++) {
            double angle = Math.PI * 2.0D * segment / 56.0D;
            double[] current = project(ringPoint(first, second, angle, ringRadius));
            drawLine(graphics, centerX + (int)Math.round(previous[0]), centerY - (int)Math.round(previous[1]),
                    centerX + (int)Math.round(current[0]), centerY - (int)Math.round(current[1]), ringColor, 1);
            previous = current;
        }

        int direction = settings.rotationSpeed() < 0 ? -1 : 1;
        double markerAngle = settings.rotationSpeed() == 0 ? Math.toRadians(28.0D)
                : Math.toRadians(DollMotion.configuredYawDegrees(ticks, partialTick, settings.rotationSpeed()));
        double[] tip = project(ringPoint(first, second, markerAngle, ringRadius));
        double[] ahead = project(ringPoint(first, second, markerAngle + direction * 0.12D, ringRadius));
        double tangentX = ahead[0] - tip[0];
        double tangentY = -(ahead[1] - tip[1]);
        double length = Math.hypot(tangentX, tangentY);
        if (length > 0.001D) {
            tangentX /= length;
            tangentY /= length;
            double normalX = -tangentY;
            double normalY = tangentX;
            double tipX = centerX + tip[0];
            double tipY = centerY - tip[1];
            double backX = tipX - tangentX * 6.0D;
            double backY = tipY - tangentY * 6.0D;
            drawLine(graphics, (int)Math.round(tipX), (int)Math.round(tipY),
                    (int)Math.round(backX + normalX * 3.2D), (int)Math.round(backY + normalY * 3.2D),
                    ringColor, 2);
            drawLine(graphics, (int)Math.round(tipX), (int)Math.round(tipY),
                    (int)Math.round(backX - normalX * 3.2D), (int)Math.round(backY - normalY * 3.2D),
                    ringColor, 2);
        }
        graphics.fill(centerX - 1, centerY - 1, centerX + 2, centerY + 2, 0xFFFFFFFF);
    }

    /**
     * Neutral length is 1.0. Forward stretch extends the upper half; compression extends the lower half.
     * The full taper goes from a thick upper end to a thin lower end, and collapses to a dot at 1.0/1.0.
     */
    private static void drawSpindle(GuiGraphics graphics, int centerX, int centerY, int extent,
            DollSettings settings) {
        double maxHalf = Math.clamp(extent * 0.44D, 12.0D, 24.0D);
        double stretchAmount = Math.clamp((settings.stretch() - 100) / 100.0D, 0.0D, 1.0D);
        double compressionAmount = Math.clamp((100 - settings.compression()) / 90.0D, 0.0D, 1.0D);
        int upper = (int)Math.round(stretchAmount * maxHalf);
        int lower = (int)Math.round(compressionAmount * maxHalf);
        if (upper == 0 && lower == 0) {
            graphics.fill(centerX - 1, centerY - 1, centerX + 2, centerY + 2, SPINDLE_COLOR);
            return;
        }
        int top = centerY - upper;
        int bottom = centerY + lower;
        int total = Math.max(1, bottom - top);
        for (int row = top; row <= bottom; row++) {
            double progress = (row - top) / (double)total;
            int halfWidth = (int)Math.round(3.5D - progress * 3.0D);
            graphics.fill(centerX - halfWidth, row, centerX + halfWidth + 1, row + 1, SPINDLE_COLOR);
        }
        graphics.fill(centerX - 1, centerY - 1, centerX + 2, centerY + 2, 0xFFFFD36A);
    }

    private static boolean renderDollModel(GuiGraphics graphics, int x, int y, int width, int height,
            DollSettings settings, ItemStack source, String skinName, boolean animated,
            float viewYaw, float viewPitch, boolean showAxes) {
        if (source.isEmpty() || !(source.getItem() instanceof DollItem)) return false;
        ItemStack preview = source.copyWithCount(1);
        DollSettings.apply(preview, settings);
        String resolvedSkin = skinName == null ? "" : skinName;
        var profile = preview.get(DataComponents.PROFILE);
        // Keep a UUID-only profile intact until the player explicitly commits an empty skin name.
        if (!resolvedSkin.isEmpty() || profile == null || profile.name().isPresent()) {
            DollItem.setSkin(preview, resolvedSkin);
        }

        Minecraft minecraft = Minecraft.getInstance();
        long ticks = minecraft.level == null ? 0L : minecraft.level.getGameTime();
        float partialTick = minecraft.getTimer().getGameTimeDeltaPartialTick(true);
        double radius = DollVisual.renderRadius(preview);
        int contentHeight = height - PANEL_HEADER;
        float pixelsPerBlock = (float)Math.min(26.0D,
                Math.max(1.25D, (contentHeight - 7.0D) / (radius * 1.35D)));
        float centerX = x + width / 2.0F;
        float axisCenterY = y + PANEL_HEADER + contentHeight / 2.0F;
        float centerY = axisCenterY + pixelsPerBlock * 0.55F;
        float degrees = animated ? DollMotion.configuredYawDegrees(ticks, partialTick, settings.rotationSpeed()) : 0.0F;
        double stretch = animated ? DollMotion.configuredStretch(ticks, partialTick, settings) : 0.0D;
        PoseStack pose = graphics.pose();
        graphics.flush();
        pose.pushPose();
        try {
            pose.translate(centerX, centerY, 150.0F);
            pose.scale(pixelsPerBlock, -pixelsPerBlock, pixelsPerBlock);
            pose.mulPose(Axis.XP.rotationDegrees(viewPitch));
            pose.mulPose(Axis.YP.rotationDegrees(viewYaw));
            pose.translate(-0.5D, 0.0D, -0.5D);
            pose.mulPose(DollMotion.configuredTransform(settings, degrees, stretch));
            Lighting.setupFor3DItems();
            DollVisual.renderBlock(minecraft.getItemRenderer(), preview, DollItem.held(preview), minecraft.level,
                    pose, graphics.bufferSource(), 0xF000F0, OverlayTexture.NO_OVERLAY);
            graphics.flush();
        } finally {
            pose.popPose();
            Lighting.setupFor3DItems();
        }
            if (showAxes) {
                renderOrientationAxes(graphics, centerX, axisCenterY, viewYaw, viewPitch,
                        contentHeight / 2.0F - 2.0F);
        }
        return true;
    }

    /**
     * Absolute world XYZ axes anchored on the doll center. They follow the observer view but deliberately ignore
     * the doll's configured tilt/longitude. The gizmo sits at z+100, behind the doll at z+150.
     */
    private static void renderOrientationAxes(GuiGraphics graphics, float centerX, float centerY,
            float viewYaw, float viewPitch, float halfLength) {
        Matrix4f orientation = new Matrix4f()
                .scale(1.0F, -1.0F, 1.0F)
                .rotateX((float)Math.toRadians(viewPitch))
                .rotateY((float)Math.toRadians(viewYaw));
        float length = Math.max(8.0F, halfLength);
        PoseStack pose = graphics.pose();
        pose.pushPose();
        try {
            pose.translate(centerX, centerY, 100.0F);
            drawFullAxis(graphics, orientation, length, new Vector3f(1.0F, 0.0F, 0.0F),
                    0xFFFF4040, 0xFF7A2020);
            drawFullAxis(graphics, orientation, length, new Vector3f(0.0F, 1.0F, 0.0F),
                    0xFF40FF40, 0xFF207A20);
            drawFullAxis(graphics, orientation, length, new Vector3f(0.0F, 0.0F, 1.0F),
                    0xFF4C8DFF, 0xFF244A88);
            graphics.fill(-2, -2, 3, 3, 0xFFFFFFFF);
        } finally {
            pose.popPose();
        }
    }

    private static void drawFullAxis(GuiGraphics graphics, Matrix4f orientation, float length, Vector3f direction,
            int positiveColor, int negativeColor) {
        Vector3f positive = orientation.transformPosition(direction.mul(length, new Vector3f()));
        Vector3f negative = orientation.transformPosition(direction.mul(-length, new Vector3f()));
        drawLine(graphics, 0, 0, Math.round(negative.x), Math.round(negative.y), negativeColor, 2);
        drawLine(graphics, 0, 0, Math.round(positive.x), Math.round(positive.y), positiveColor, 2);
    }

    private static void renderPlaceholder(GuiGraphics graphics, Font font, int x, int y, int width, int height) {
        Component placeholder = Component.translatable("gui.doll.config.preview_placeholder");
        graphics.drawString(font, placeholder, x + (width - font.width(placeholder)) / 2,
                y + height - 14, 0xFF9AA0A8, false);
    }

    private static void renderPanel(GuiGraphics graphics, Font font, int x, int y, int width, int height,
            Component title) {
        graphics.fill(x - 1, y - 1, x + width + 1, y + height + 1, 0xFF252525);
        graphics.fill(x, y, x + width, y + height, 0xFF4A4D52);
        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, 0xFF25282D);
        graphics.fill(x + 1, y + 1, x + width - 1, y + PANEL_HEADER, 0xFF343941);
        graphics.drawString(font, title, x + 6, y + 3, 0xFFE6E6E6, false);
    }

    private static Vec3 axisVector(DollSettings settings) {
        double tilt = Math.toRadians(settings.tilt() / 10.0D);
        double longitude = Math.toRadians(settings.longitude() / 10.0D);
        return new Vec3(Math.sin(tilt) * Math.cos(longitude), Math.cos(tilt),
                Math.sin(tilt) * Math.sin(longitude));
    }

    private static Vec3 ringPoint(Vec3 first, Vec3 second, double angle, double radius) {
        double cosine = Math.cos(angle) * radius;
        double sine = Math.sin(angle) * radius;
        return new Vec3(first.x() * cosine + second.x() * sine,
                first.y() * cosine + second.y() * sine,
                first.z() * cosine + second.z() * sine);
    }

    private static Vec3 cross(Vec3 first, Vec3 second) {
        return new Vec3(first.y() * second.z() - first.z() * second.y(),
                first.z() * second.x() - first.x() * second.z(),
                first.x() * second.y() - first.y() * second.x());
    }

    private static Vec3 scale(Vec3 value, double factor, double sign) {
        return new Vec3(value.x() * factor * sign, value.y() * factor * sign, value.z() * factor * sign);
    }

    private static Vec3 normalize(Vec3 value) {
        double length = Math.sqrt(value.x() * value.x() + value.y() * value.y() + value.z() * value.z());
        return length < 1.0E-6D ? value : new Vec3(value.x() / length, value.y() / length, value.z() / length);
    }

    /** Project the configured axis using the same fixed yaw/pitch as the doll preview. */
    private static double[] project(Vec3 value) {
        double yaw = Math.toRadians(35.0D);
        double pitch = Math.toRadians(24.0D);
        double x = value.x() * Math.cos(yaw) - value.z() * Math.sin(yaw);
        double z = value.x() * Math.sin(yaw) + value.z() * Math.cos(yaw);
        double y = value.y() * Math.cos(pitch) - z * Math.sin(pitch);
        return new double[] {x, y};
    }

    private static void drawProjectedLine(GuiGraphics graphics, int centerX, int centerY, Vec3 point, int color,
            int thickness) {
        double[] projected = project(point);
        drawLine(graphics, centerX, centerY, centerX + (int)Math.round(projected[0]),
                centerY - (int)Math.round(projected[1]), color, thickness);
    }

    private static void drawLine(GuiGraphics graphics, int x0, int y0, int x1, int y1, int color, int thickness) {
        int dx = Math.abs(x1 - x0);
        int dy = Math.abs(y1 - y0);
        int steps = Math.max(dx, dy);
        if (steps == 0) {
            graphics.fill(x0, y0, x0 + thickness, y0 + thickness, color);
            return;
        }
        for (int step = 0; step <= steps; step++) {
            int x = (int)Math.round(x0 + (x1 - x0) * (step / (double)steps));
            int y = (int)Math.round(y0 + (y1 - y0) * (step / (double)steps));
            graphics.fill(x, y, x + thickness, y + thickness, color);
        }
    }

    private record Vec3(double x, double y, double z) {
    }
}
