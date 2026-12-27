package de.opsuchtlager.mixin;

import de.opsuchtlager.LagerMod;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Im Auswahlmodus wird eine selbst angeklickte Kiste gelesen, ohne ihr Fenster zu zeigen. Klappt das Einhängen nicht, geht das Fenster einfach normal auf. */
@Mixin(ClientPacketListener.class)
abstract class MenueMixin {
	@Inject(method = "handleOpenScreen", cancellable = true, require = 0, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/gui/screens/MenuScreens;create(Lnet/minecraft/world/inventory/MenuType;Lnet/minecraft/client/Minecraft;ILnet/minecraft/network/chat/Component;)V"))
	private void opsuchtLager$still(ClientboundOpenScreenPacket paket, CallbackInfo ci) {
		LagerMod mod = LagerMod.get();
		if (mod != null && mod.still(paket.getType(), paket.getContainerId(), paket.getTitle())) ci.cancel();
	}
}
