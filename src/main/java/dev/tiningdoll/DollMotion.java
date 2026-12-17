package dev.tiningdoll;

import org.joml.Quaternionf;
import org.joml.Matrix4f;

public final class DollMotion {
    public static final int STRETCH_PERIOD_TICKS = 10;
    public static final int SPIN_PERIOD_TICKS = 40;
    private static final double VERTICAL_AMPLITUDE = 0.44D;
    private static final double SQUASH_BIAS = 0.045D;
    private static final double HORIZONTAL_AMPLITUDE = 0.08D;
    public static final double TOP_OVERHANG = VERTICAL_AMPLITUDE - SQUASH_BIAS;
    public static final double SIDE_OVERHANG = Math.sqrt(0.5D) * (1.0D + HORIZONTAL_AMPLITUDE) - 0.5D;

    private DollMotion() {
    }

    public static double singleStretch(double elapsedTicks) {
        if (elapsedTicks <= 0.0D || elapsedTicks >= STRETCH_PERIOD_TICKS) return 0.0D;
        double edge = Math.min(1.0D, Math.min(elapsedTicks, STRETCH_PERIOD_TICKS - elapsedTicks));
        double envelope = edge * edge * (3.0D - 2.0D * edge);
        return -stretchCycle(elapsedTicks) * envelope;
    }

    public static double poweredStretch(long elapsedTicks, float partialTick) {
        return stretchCycle(phase(elapsedTicks, partialTick, STRETCH_PERIOD_TICKS));
    }

    public static float poweredYawDegrees(long elapsedTicks, float partialTick) {
        return (float)(phase(elapsedTicks, partialTick, SPIN_PERIOD_TICKS) * 360.0D / SPIN_PERIOD_TICKS);
    }

    public static float verticalScale(double stretch, boolean powered) {
        return damp(1.0D + VERTICAL_AMPLITUDE * stretch - SQUASH_BIAS * stretch * stretch, stretch, powered);
    }

    public static float horizontalScale(double stretch, boolean powered) {
        return damp(1.0D - HORIZONTAL_AMPLITUDE * stretch, stretch, powered);
    }

    public static float configuredYawDegrees(long elapsedTicks, float partialTick, int speedTenths) {
        // Integer tenths make every configured rotation repeat within 400 ticks.
        double elapsed = Math.floorMod(elapsedTicks, 400L) + partialTick;
        return (float)((elapsed * speedTenths * 0.9D) % 360.0D);
    }

    public static double configuredStretch(long elapsedTicks, float partialTick, DollSettings settings) {
        if (settings.deformationSpeed() == 0) return 0.0D;
        double elapsed = Math.floorMod(elapsedTicks, 100L) + partialTick;
        double cycles = elapsed * settings.deformationSpeed() / 100.0D;
        return Math.sin(2.0D * Math.PI * cycles);
    }

    public static float configuredVerticalScale(double phase, DollSettings settings) {
        if (phase < 0.0D) {
            return (float)(1.0D + phase * (1.0D - settings.compression() / 100.0D));
        }
        return (float)(1.0D + phase * (settings.stretch() / 100.0D - 1.0D));
    }

    public static float configuredHorizontalScale(double phase, DollSettings settings) {
        float legacy = (float)(1.0D - HORIZONTAL_AMPLITUDE * phase);
        if (phase < 0.0D) {
            double compressionStrength = (1.0D - settings.compression() / 100.0D) / (1.0D - 0.52D);
            return (float)(1.0D + (legacy - 1.0D) * compressionStrength);
        }
        double stretchStrength = (settings.stretch() / 100.0D - 1.0D) / (1.40D - 1.0D);
        return (float)(1.0D + (legacy - 1.0D) * stretchStrength);
    }

    public static Quaternionf configuredSpin(DollSettings settings, float degrees) {
        double tilt = Math.toRadians(settings.tilt() / 10.0D);
        double longitude = Math.toRadians(settings.longitude() / 10.0D);
        float x = (float)(Math.sin(tilt) * Math.cos(longitude));
        float y = (float)Math.cos(tilt);
        float z = (float)(Math.sin(tilt) * Math.sin(longitude));
        return new Quaternionf().rotationAxis((float)Math.toRadians(degrees), x, y, z);
    }

    public static Matrix4f configuredTransform(DollSettings settings, float degrees, double stretch) {
        float horizontal = configuredHorizontalScale(stretch, settings);
        return new Matrix4f().translation(0.5F, 0.0F, 0.5F)
                .rotate(configuredSpin(settings, degrees))
                .rotateY((float)Math.toRadians(settings.dollLongitude() / 10.0D))
                .rotateX((float)Math.toRadians(settings.dollTilt() / 10.0D))
                .scale(horizontal * settings.sizeX() / 10.0F,
                        configuredVerticalScale(stretch, settings) * settings.sizeY() / 10.0F,
                        horizontal * settings.sizeZ() / 10.0F)
                .translate(-0.5F, 0.0F, -0.5F);
    }

    private static float damp(double scale, double stretch, boolean powered) {
        return (float)(!powered && stretch > 0.0D ? 1.0D + (scale - 1.0D) / 3.0D : scale);
    }

    private static double stretchCycle(double ticks) {
        return Math.sin(2.0D * Math.PI * ticks / STRETCH_PERIOD_TICKS);
    }

    private static double phase(long elapsedTicks, float partialTick, int period) {
        return (Math.floorMod(elapsedTicks, (long)period) + partialTick) % period;
    }
}
