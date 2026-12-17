package dev.tiningdoll.client;

final class DollSkinLayerLayout {
    private DollSkinLayerLayout() {
    }

    static Part classify(float minU, float maxU, float minV, float maxV) {
        if (inside(minU, maxU, minV, maxV, 4F, 10F, 4F, 8F)) return Part.TORSO;
        if (inside(minU, maxU, minV, maxV, 10F, 14F, 4F, 8F)) return Part.RIGHT_ARM;
        if (inside(minU, maxU, minV, maxV, 0F, 4F, 4F, 8F)) return Part.RIGHT_LEG;
        if (inside(minU, maxU, minV, maxV, 8F, 12F, 12F, 16F)) return Part.LEFT_ARM;
        if (inside(minU, maxU, minV, maxV, 4F, 8F, 12F, 16F)) return Part.LEFT_LEG;
        return Part.NONE;
    }

    static float baseU(float u, Part part, boolean slim) {
        if (!slim) return u;
        if (part == Part.RIGHT_ARM) return slimRightU(u);
        if (part == Part.LEFT_ARM) return slimLeftU(u);
        return u;
    }

    static float layerU(float u, Part part, boolean slim) {
        return switch (part) {
            case LEFT_ARM -> (slim ? slimLeftU(u) : u) + 4F;
            case LEFT_LEG -> u - 4F;
            case RIGHT_ARM -> slim ? slimRightU(u) : u;
            default -> baseU(u, part, slim);
        };
    }

    static float layerV(float v, Part part) {
        return part == Part.TORSO || part == Part.RIGHT_ARM || part == Part.RIGHT_LEG ? v + 4F : v;
    }

    static float slimArmX(float x, Part part) {
        if (part == Part.RIGHT_ARM) return shrinkAround(x, 4.225F / 16F);
        if (part == Part.LEFT_ARM) return shrinkAround(x, 11.775F / 16F);
        return x;
    }

    static float shellScale(float extent) {
        return extent <= 0F ? 1F : 1F + (0.36F / 16F) / extent;
    }

    static boolean hasOuterLayer(Part part) {
        return part != Part.NONE;
    }

    private static float shrinkAround(float value, float center) {
        return center + (value - center) * 0.75F;
    }

    private static float slimRightU(float value) {
        if (value <= 11F) return value;
        if (value <= 12F) return 11F + (value - 11F) * 0.75F;
        if (value <= 13F) return 11.75F + (value - 12F);
        return 12.75F + (value - 13F) * 0.75F;
    }

    private static float slimLeftU(float value) {
        if (value <= 9F) return value;
        if (value <= 10F) return 9F + (value - 9F) * 0.75F;
        if (value <= 11F) return 9.75F + (value - 10F);
        return 10.75F + (value - 11F) * 0.75F;
    }

    private static boolean inside(float minU, float maxU, float minV, float maxV,
            float left, float right, float top, float bottom) {
        return minU >= left - 0.02F && maxU <= right + 0.02F
                && minV >= top - 0.02F && maxV <= bottom + 0.02F;
    }

    enum Part {
        NONE, TORSO, RIGHT_ARM, LEFT_ARM, RIGHT_LEG, LEFT_LEG
    }
}
