package dev.warband.mixin;

import dev.warband.Warband;
import dev.warband.bot.BotPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Optional: bots stop pushing things, which is costly when many stand together. */
@Mixin(LivingEntity.class)
public abstract class PushMixin {
    @Inject(method = "pushEntities", at = @At("HEAD"), cancellable = true, require = 0)
    private void warband$noPush(CallbackInfo ci) {
        if ((Object) this instanceof BotPlayer && !Warband.config().botCollision) ci.cancel();
    }
}
