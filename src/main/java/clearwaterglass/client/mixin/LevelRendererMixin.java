package clearwaterglass.client.mixin;

import clearwaterglass.client.ClearGlassRenderer;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
abstract class LevelRendererMixin {
    @Redirect(method = "renderChunkLayer", at = @At(value = "INVOKE", remap = false,
            target = "Lcom/mojang/blaze3d/systems/RenderSystem;getShader()Lnet/minecraft/client/renderer/ShaderInstance;"))
    private ShaderInstance clearWaterGlass$selectShader(RenderType layer, PoseStack poseStack,
            double cameraX, double cameraY, double cameraZ, Matrix4f projection) {
        ShaderInstance vanilla = RenderSystem.getShader();
        if (layer != RenderType.translucent()) {
            return vanilla;
        }
        return ClearGlassRenderer.selectShader(vanilla, poseStack.last().pose(), projection, cameraX, cameraY, cameraZ);
    }

    @Inject(method = "blockChanged", at = @At("HEAD"))
    private void clearWaterGlass$onBlockChanged(BlockGetter level, BlockPos pos, BlockState oldState,
            BlockState newState, int flags, CallbackInfo callback) {
        ClearGlassRenderer.onBlockChanged(level, pos, oldState, newState);
    }
}
