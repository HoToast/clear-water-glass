package clearwaterglass.client;

import clearwaterglass.ClearWaterGlass;
import com.mojang.blaze3d.systems.RenderSystem;
import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

@Mod.EventBusSubscriber(modid = ClearWaterGlass.MOD_ID, value = Dist.CLIENT)
public final class ClearGlassRenderer {
    private static final GlassDepthMask MASK = new GlassDepthMask();
    private static ShaderInstance shader;
    private static ClientLevel cachedLevel;
    private static volatile boolean dirty = true;
    private static boolean spritesBound;
    private static boolean renderFailed;
    private static boolean loggedApplication;
    private static int sectionX;
    private static int sectionY;
    private static int sectionZ;

    private ClearGlassRenderer() {}

    @Mod.EventBusSubscriber(modid = ClearWaterGlass.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class ShaderEvents {
        private ShaderEvents() {}

        @SubscribeEvent
        public static void registerShaders(RegisterShadersEvent event) {
            shader = null;
            spritesBound = false;
            renderFailed = false;
            loggedApplication = false;
            if (ModList.get().isLoaded("embeddium") || ModList.get().isLoaded("rubidium") || ModList.get().isLoaded("oculus")) {
                ClearWaterGlass.LOGGER.info("Clear Water Glass uses the original render path under alternate terrain renderers");
                return;
            }
            try {
                var candidate = WaterShader.create(event.getResourceProvider());
                if (candidate.isPresent()) {
                    event.registerShader(candidate.get(), loaded -> shader = loaded);
                } else {
                    ClearWaterGlass.LOGGER.info("Clear Water Glass uses the original render path for a custom terrain shader");
                }
            } catch (IOException | RuntimeException error) {
                ClearWaterGlass.LOGGER.warn("Clear Water Glass could not load its water shader. Using vanilla rendering.", error);
            }
        }
    }

    public static ShaderInstance selectShader(ShaderInstance original, Matrix4f modelView, Matrix4f projection,
            double cameraX, double cameraY, double cameraZ) {
        if (shader == null || renderFailed || original != GameRenderer.getRendertypeTranslucentShader() ||
                !ClearWaterGlass.ENABLED.get()) {
            return original;
        }

        float opacity = ClearWaterGlass.WATER_OPACITY.get().floatValue();
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || opacity >= 1.0F || minecraft.gameRenderer.getMainCamera().getFluidInCamera() != FogType.NONE ||
                (minecraft.player != null && minecraft.player.isEyeInFluid(FluidTags.WATER))) {
            return original;
        }

        minecraft.getProfiler().push("clear_water_glass");
        try {
            int x = SectionPos.posToSectionCoord(cameraX);
            int y = SectionPos.posToSectionCoord(cameraY);
            int z = SectionPos.posToSectionCoord(cameraZ);
            if (dirty || cachedLevel != level || x != sectionX || y != sectionY || z != sectionZ) {
                dirty = false;
                cachedLevel = level;
                sectionX = x;
                sectionY = y;
                sectionZ = z;
                MASK.upload(WindowGeometry.collect(level, x, y, z));
            }

            float offsetX = (float) (cameraX - SectionPos.sectionToBlockCoord(x));
            float offsetY = (float) (cameraY - SectionPos.sectionToBlockCoord(y));
            float offsetZ = (float) (cameraZ - SectionPos.sectionToBlockCoord(z));
            if (!MASK.render(modelView, projection, -offsetX, -offsetY, -offsetZ)) {
                return original;
            }

            if (!spritesBound) {
                IClientFluidTypeExtensions water = IClientFluidTypeExtensions.of(Fluids.WATER);
                setSprite(minecraft, "WaterStillUV", water.getStillTexture());
                setSprite(minecraft, "WaterFlowUV", water.getFlowingTexture());
                setSprite(minecraft, "WaterOverlayUV", water.getOverlayTexture());
                spritesBound = true;
            }
            shader.setSampler("GlassDepth", MASK.depthTexture());
            shader.setSampler("WetPaneCell", MASK.wetPaneTexture());
            shader.getUniform("GlassViewportOrigin").set((float) MASK.originX(), (float) MASK.originY());
            shader.getUniform("AnchorOffset").set(offsetX, offsetY, offsetZ);
            shader.getUniform("WindowWaterOpacity").set(opacity);
            if (!loggedApplication) {
                ClearWaterGlass.LOGGER.info("Clear Water Glass enabled the window-water pass (opacity {})", opacity);
                loggedApplication = true;
            }
            return shader;
        } catch (RuntimeException error) {
            renderFailed = true;
            MASK.close();
            ClearWaterGlass.LOGGER.warn("Clear Water Glass mask failed. Using vanilla rendering.", error);
            return original;
        } finally {
            minecraft.getProfiler().pop();
        }
    }

    private static void setSprite(Minecraft minecraft, String uniform, ResourceLocation texture) {
        if (texture == null) {
            return;
        }
        TextureAtlasSprite sprite = minecraft.getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(texture);
        if (sprite.contents().name().equals(texture)) {
            shader.getUniform(uniform).set(sprite.getU0(), sprite.getV0(), sprite.getU1(), sprite.getV1());
        }
    }

    public static void onBlockChanged(BlockGetter level, BlockPos pos, BlockState oldState, BlockState newState) {
        if (!dirty && level == cachedLevel && nearbyColumn(pos.getX() >> 4, pos.getZ() >> 4) &&
                Math.abs((pos.getY() >> 4) - sectionY) <= WindowGeometry.SECTION_RADIUS &&
                (WindowGeometry.isWindow(oldState) || WindowGeometry.isWindow(newState))) {
            dirty = true;
        }
    }

    @SubscribeEvent
    public static void onChunkLoaded(ChunkEvent.Load event) {
        onChunkChanged(event);
    }

    @SubscribeEvent
    public static void onChunkUnloaded(ChunkEvent.Unload event) {
        onChunkChanged(event);
    }

    private static void onChunkChanged(ChunkEvent event) {
        ChunkPos pos = event.getChunk().getPos();
        if (event.getLevel() == cachedLevel && nearbyColumn(pos.x, pos.z)) {
            dirty = true;
        }
    }

    private static boolean nearbyColumn(int x, int z) {
        return Math.abs(x - sectionX) <= WindowGeometry.SECTION_RADIUS &&
                Math.abs(z - sectionZ) <= WindowGeometry.SECTION_RADIUS;
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        if (RenderSystem.isOnRenderThread()) {
            clearWorld();
        } else {
            RenderSystem.recordRenderCall(ClearGlassRenderer::clearWorld);
        }
    }

    private static void clearWorld() {
        MASK.close();
        cachedLevel = null;
        dirty = true;
    }
}
