package com.onion.onionshopcoins.mixin;

import com.onion.onionshopcoins.OnionsShopCoins;
import java.util.Map;
import net.createmod.ponder.foundation.registration.PonderLocalization;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = PonderLocalization.class, remap = false)
abstract class PonderLocalizationMixin {
    @Shadow @Final
    public Map<ResourceLocation, Map<String, String>> specific;

    // Use the scene's registered English text if its translation is missing.
    @Inject(method = "getSpecific(Lnet/minecraft/resources/ResourceLocation;Ljava/lang/String;)Ljava/lang/String;",
            at = @At("RETURN"), cancellable = true, require = 1)
    private void onionsshopcoins$useSceneFallback(ResourceLocation scene, String entry,
                                                  CallbackInfoReturnable<String> result) {
        if (!OnionsShopCoins.MODID.equals(scene.getNamespace())
                || !result.getReturnValue().equals(OnionsShopCoins.MODID + ".ponder." + scene.getPath() + "." + entry)) {
            return;
        }
        var entries = specific.get(scene);
        if (entries != null && entries.containsKey(entry)) {
            result.setReturnValue(entries.get(entry));
        }
    }
}
