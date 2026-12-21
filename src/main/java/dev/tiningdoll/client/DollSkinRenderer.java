package dev.tiningdoll.client;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.platform.NativeImage;
import dev.tiningdoll.DollMod;
import java.io.File;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.HttpTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.Util;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.component.DataComponents;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

@OnlyIn(Dist.CLIENT)
final class DollSkinRenderer {
    static final ResourceLocation STEVE_TEXTURE =
            ResourceLocation.fromNamespaceAndPath(DollMod.MOD_ID, "textures/entity/steve.png");
    static final ModelResourceLocation BODY_MODEL =
            ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath(DollMod.MOD_ID, "block/doll_body"));
    private static final Direction[] DIRECTIONS = Direction.values();
    private static final Map<String, CompletableFuture<@Nullable SkinInfo>> SKINS = new ConcurrentHashMap<>();
    private static final Map<ResourceLocation, int[]> PIXELS = new ConcurrentHashMap<>();
    private static final Map<String, LocalSkinCache> LOCAL_SKINS = new ConcurrentHashMap<>();
    private static final Pattern SKIN_NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");
    private static final Field HTTP_TEXTURE_FILE = findHttpTextureFile();
    private static BakedModel cachedModel;
    private static Mesh cachedMesh;

    private DollSkinRenderer() {
    }

    static void render(ItemStack doll, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        SkinInfo skin = skin(doll);
        ResourceLocation texture = skin == null ? STEVE_TEXTURE : skin.texture();
        boolean slim = skin != null && skin.slim();
        BakedModel model = Minecraft.getInstance().getModelManager().getModel(BODY_MODEL);
        Mesh mesh = mesh(model);
        if (mesh.quads.isEmpty()) return;

        VertexConsumer consumer = buffers.getBuffer(RenderType.entityCutoutNoCull(texture));
        PoseStack.Pose last = pose.last();
        draw(consumer, last, mesh, slim, false, light, overlay);
        draw(consumer, last, mesh, slim, true, light, overlay);
    }

    static ResourceLocation texture(ItemStack doll) {
        SkinInfo skin = skin(doll);
        return skin == null ? STEVE_TEXTURE : skin.texture();
    }

    @Nullable
    static int[] pixels(ItemStack doll) {
        SkinInfo skin = skin(doll);
        if (skin != null && skin.pixels() != null) return skin.pixels();
        ResourceLocation location = skin == null ? STEVE_TEXTURE : skin.texture();
        return PIXELS.computeIfAbsent(location, DollSkinRenderer::loadPixels);
    }

    @Nullable
    private static SkinInfo skin(ItemStack doll) {
        ResolvableProfile component = doll.get(DataComponents.PROFILE);
        String name = component == null ? "" : component.name().orElse(component.gameProfile().getName());
        SkinInfo local = localSkin(name);
        if (local != null) return local;
        if (component == null) return null;
        String key = !name.isBlank() ? name.toLowerCase(Locale.ROOT)
                : component.id().map(Object::toString).orElse("");
        if (key.isEmpty()) return null;
        CompletableFuture<@Nullable SkinInfo> future = SKINS.computeIfAbsent(key, ignored -> resolve(component));
        try {
            return future.getNow(null);
        } catch (RuntimeException failed) {
            return null;
        }
    }

    private static CompletableFuture<@Nullable SkinInfo> resolve(ResolvableProfile component) {
        GameProfile embedded = component.gameProfile();
        if (embedded.getProperties().containsKey("textures")) {
            return loadSkin(embedded);
        }
        CompletableFuture<Optional<GameProfile>> lookup = component.id().filter(id -> !id.equals(Util.NIL_UUID))
                .<CompletableFuture<Optional<GameProfile>>>map(SkullBlockEntity::fetchGameProfile)
                .orElseGet(() -> component.name().map(SkullBlockEntity::fetchGameProfile)
                        .orElseGet(() -> CompletableFuture.completedFuture(Optional.empty())));
        return lookup.thenCompose(profile -> profile
                .filter(found -> found.getProperties().containsKey("textures"))
                .map(DollSkinRenderer::loadSkin)
                .orElseGet(() -> CompletableFuture.completedFuture(null)));
    }

    private static CompletableFuture<@Nullable SkinInfo> loadSkin(GameProfile profile) {
        return Minecraft.getInstance().getSkinManager().getOrLoad(profile)
                .thenApply(playerSkin -> new SkinInfo(playerSkin.texture(),
                        playerSkin.model() == PlayerSkin.Model.SLIM, null));
    }

    @Nullable
    private static SkinInfo localSkin(String name) {
        if (!SKIN_NAME.matcher(name).matches()) return null;
        long now = System.currentTimeMillis();
        LocalSkinCache cached = LOCAL_SKINS.get(name);
        if (cached != null && now - cached.checkedAt() < 1000L) return cached.skin();

        Path path = FMLPaths.CONFIGDIR.get().resolve(DollMod.MOD_ID).resolve("skins").resolve(name + ".png");
        long modified = -1L;
        long size = -1L;
        try {
            if (Files.isRegularFile(path)) {
                modified = Files.getLastModifiedTime(path).toMillis();
                size = Files.size(path);
            }
            if (cached != null && cached.modified() == modified && cached.size() == size) {
                LOCAL_SKINS.put(name, new LocalSkinCache(now, modified, size, cached.skin()));
                return cached.skin();
            }
            if (modified < 0L) {
                LOCAL_SKINS.put(name, new LocalSkinCache(now, modified, size, null));
                return null;
            }
            try (InputStream stream = Files.newInputStream(path)) {
                NativeImage image = NativeImage.read(stream);
                if (image.getWidth() != 64 || image.getHeight() != 64) {
                    image.close();
                    LOCAL_SKINS.put(name, new LocalSkinCache(now, modified, size, null));
                    return null;
                }
                int[] pixels = copyPixels(image);
                ResourceLocation texture = ResourceLocation.fromNamespaceAndPath(DollMod.MOD_ID,
                        "config_skin/" + name.toLowerCase(Locale.ROOT));
                Minecraft.getInstance().getTextureManager().register(texture, new DynamicTexture(image));
                SkinInfo result = new SkinInfo(texture, false, pixels);
                LOCAL_SKINS.put(name, new LocalSkinCache(now, modified, size, result));
                return result;
            }
        } catch (Exception invalidSkin) {
            LOCAL_SKINS.put(name, new LocalSkinCache(now, modified, size, null));
            return null;
        }
    }

    private static Mesh mesh(BakedModel model) {
        if (model == cachedModel && cachedMesh != null) return cachedMesh;
        List<QuadEntry> quads = new ArrayList<>();
        EnumMap<DollSkinLayerLayout.Part, Bounds> bounds = new EnumMap<>(DollSkinLayerLayout.Part.class);
        for (Direction direction : DIRECTIONS) {
            addQuads(quads, bounds, model.getQuads(null, direction, RandomSource.create(0L)));
        }
        addQuads(quads, bounds, model.getQuads(null, null, RandomSource.create(0L)));
        cachedModel = model;
        cachedMesh = new Mesh(Collections.unmodifiableList(quads), bounds);
        return cachedMesh;
    }

    private static void addQuads(List<QuadEntry> output, EnumMap<DollSkinLayerLayout.Part, Bounds> bounds,
            List<BakedQuad> source) {
        for (BakedQuad quad : source) {
            DollSkinLayerLayout.Part part = classify(quad);
            output.add(new QuadEntry(quad, part));
            if (DollSkinLayerLayout.hasOuterLayer(part)) {
                bounds.computeIfAbsent(part, ignored -> new Bounds()).include(quad);
            }
        }
    }

    private static DollSkinLayerLayout.Part classify(BakedQuad quad) {
        TextureAtlasSprite sprite = quad.getSprite();
        int[] data = quad.getVertices();
        float minU = Float.MAX_VALUE, maxU = -Float.MAX_VALUE;
        float minV = Float.MAX_VALUE, maxV = -Float.MAX_VALUE;
        for (int vertex = 0; vertex < 4; vertex++) {
            int offset = vertex * 8;
            float u = sprite.getUOffset(Float.intBitsToFloat(data[offset + 4])) * 16F;
            float v = sprite.getVOffset(Float.intBitsToFloat(data[offset + 5])) * 16F;
            minU = Math.min(minU, u);
            maxU = Math.max(maxU, u);
            minV = Math.min(minV, v);
            maxV = Math.max(maxV, v);
        }
        return DollSkinLayerLayout.classify(minU, maxU, minV, maxV);
    }

    private static void draw(VertexConsumer consumer, PoseStack.Pose pose, Mesh mesh, boolean slim,
            boolean overlay, int light, int overlayUv) {
        if (overlay && mesh.outerFaces == 0) return;
        for (QuadEntry entry : mesh.quads) {
            if (overlay && !DollSkinLayerLayout.hasOuterLayer(entry.part)) continue;
            Bounds box = mesh.bounds.get(entry.part);
            appendQuad(consumer, pose, entry, box, slim, overlay, light, overlayUv);
        }
    }

    private static void appendQuad(VertexConsumer consumer, PoseStack.Pose pose, QuadEntry entry, Bounds bounds,
            boolean slim, boolean overlay, int light, int overlayUv) {
        BakedQuad quad = entry.quad;
        TextureAtlasSprite sprite = quad.getSprite();
        int[] data = quad.getVertices();
        float scale = overlay && bounds != null ? bounds.outerScale() : 1F;
        Vec3 normal = Vec3.atLowerCornerOf(quad.getDirection().getNormal());
        for (int vertex = 0; vertex < 4; vertex++) {
            int offset = vertex * 8;
            float x = Float.intBitsToFloat(data[offset]);
            float y = Float.intBitsToFloat(data[offset + 1]);
            float z = Float.intBitsToFloat(data[offset + 2]);
            float u = sprite.getUOffset(Float.intBitsToFloat(data[offset + 4]));
            float v = sprite.getVOffset(Float.intBitsToFloat(data[offset + 5]));
            if (slim) {
                x = DollSkinLayerLayout.slimArmX(x, entry.part);
                if (!overlay) u = DollSkinLayerLayout.baseU(u * 16F, entry.part, true) / 16F;
            }
            if (overlay) {
                u = DollSkinLayerLayout.layerU(u * 16F, entry.part, slim) / 16F;
                v = DollSkinLayerLayout.layerV(v * 16F, entry.part) / 16F;
                if (bounds != null) {
                    x = bounds.centerX + (x - bounds.centerX) * scale;
                    y = bounds.centerY + (y - bounds.centerY) * scale;
                    z = bounds.centerZ + (z - bounds.centerZ) * scale;
                }
            }
            consumer.addVertex(pose, x, y, z)
                    .setColor(255, 255, 255, 255)
                    .setUv(u, v)
                    .setOverlay(overlayUv)
                    .setLight(light)
                    .setNormal(pose, (float)normal.x, (float)normal.y, (float)normal.z);
        }
    }

    @Nullable
    private static int[] loadPixels(ResourceLocation location) {
        try {
            Minecraft minecraft = Minecraft.getInstance();
            AbstractTexture texture = minecraft.getTextureManager().getTexture(location);
            if (texture instanceof HttpTexture http && HTTP_TEXTURE_FILE != null) {
                Object value = HTTP_TEXTURE_FILE.get(http);
                if (value instanceof File file && file.isFile()) {
                    try (InputStream stream = Files.newInputStream(file.toPath());
                            NativeImage image = NativeImage.read(stream)) {
                        return copyPixels(image);
                    }
                }
            }
            if (location.equals(STEVE_TEXTURE)) {
                try (InputStream stream = minecraft.getResourceManager().getResourceOrThrow(location).open();
                        NativeImage image = NativeImage.read(stream)) {
                    return copyPixels(image);
                }
            }
        } catch (Exception unavailable) {
            return null;
        }
        return null;
    }

    private static int[] copyPixels(NativeImage image) {
        if (image.getWidth() != 64 || image.getHeight() != 64) return null;
        int[] result = new int[64 * 64];
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) result[y * 64 + x] = image.getPixelRGBA(x, y);
        }
        return result;
    }

    private static Field findHttpTextureFile() {
        try {
            Field field = HttpTexture.class.getDeclaredField("file");
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            for (Field field : HttpTexture.class.getDeclaredFields()) {
                if (File.class.isAssignableFrom(field.getType())) {
                    try {
                        field.setAccessible(true);
                        return field;
                    } catch (RuntimeException ignored) {
                        return null;
                    }
                }
            }
            return null;
        }
    }

    private record SkinInfo(ResourceLocation texture, boolean slim, @Nullable int[] pixels) {}

    private record LocalSkinCache(long checkedAt, long modified, long size, @Nullable SkinInfo skin) {}

    private record QuadEntry(BakedQuad quad, DollSkinLayerLayout.Part part) {}

    private static final class Mesh {
        private final List<QuadEntry> quads;
        private final EnumMap<DollSkinLayerLayout.Part, Bounds> bounds;
        private final int outerFaces;

        private Mesh(List<QuadEntry> quads, EnumMap<DollSkinLayerLayout.Part, Bounds> bounds) {
            this.quads = quads;
            this.bounds = bounds;
            this.outerFaces = (int)quads.stream().filter(quad -> DollSkinLayerLayout.hasOuterLayer(quad.part)).count();
        }
    }

    private static final class Bounds {
        private float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, minZ = Float.MAX_VALUE;
        private float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
        private float centerX, centerY, centerZ;

        private void include(BakedQuad quad) {
            int[] data = quad.getVertices();
            for (int vertex = 0; vertex < 4; vertex++) {
                int offset = vertex * 8;
                minX = Math.min(minX, Float.intBitsToFloat(data[offset]));
                minY = Math.min(minY, Float.intBitsToFloat(data[offset + 1]));
                minZ = Math.min(minZ, Float.intBitsToFloat(data[offset + 2]));
                maxX = Math.max(maxX, Float.intBitsToFloat(data[offset]));
                maxY = Math.max(maxY, Float.intBitsToFloat(data[offset + 1]));
                maxZ = Math.max(maxZ, Float.intBitsToFloat(data[offset + 2]));
            }
            centerX = (minX + maxX) * 0.5F;
            centerY = (minY + maxY) * 0.5F;
            centerZ = (minZ + maxZ) * 0.5F;
        }

        private float outerScale() {
            float extent = Math.max(maxX - minX, Math.max(maxY - minY, maxZ - minZ));
            return DollSkinLayerLayout.shellScale(extent);
        }
    }
}
