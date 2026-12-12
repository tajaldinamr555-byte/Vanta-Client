package com.vanta.client.mixin;

import com.vanta.client.modules.PlayerModules;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public class GameRendererMixin {
    // require = 0: if this signature changes, only zoom stops working instead of the game failing to start.
    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true, require = 0)
    private void vanta$zoom(Camera camera, float partialTick, boolean useFovSetting,
                            CallbackInfoReturnable<Float> cir) {
        float divisor = PlayerModules.zoomDivisor();
        // The hand is rendered with useFovSetting = false and should not zoom.
        if (useFovSetting && divisor > 1.001f) cir.setReturnValue(cir.getReturnValueF() / divisor);
    }
}
