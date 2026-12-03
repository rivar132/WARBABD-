package dev.warband.mixin;

import dev.warband.Warband;
import dev.warband.bot.BotPlayer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.PlayerChunkSender;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Nobody reads a bot's chunk data, so do not build it. */
@Mixin(PlayerChunkSender.class)
public abstract class ChunkSenderMixin {
    @Inject(method = "sendNextChunks", at = @At("HEAD"), cancellable = true, require = 0)
    private void warband$skipBots(ServerPlayer player, CallbackInfo ci) {
        if (player instanceof BotPlayer && Warband.config().skipBotChunkData) ci.cancel();
    }
}
