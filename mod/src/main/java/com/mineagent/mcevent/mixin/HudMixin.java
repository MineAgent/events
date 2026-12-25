// SPDX-License-Identifier: LGPL-3.0-only
// Copyright (C) 2026 MineAgent

package com.mineagent.mcevent.mixin;

import com.mineagent.mcevent.ActionBarTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Hud;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 统一采集服务器和本地经 HUD 设置的动作栏提示，不影响原版显示。 */
@Mixin(Hud.class)
public abstract class HudMixin {
    @Inject(method = "setOverlayMessage(Lnet/minecraft/network/chat/Component;Z)V", at = @At("HEAD"))
    private void mcevent$onActionBar(Component content, boolean animateColor, CallbackInfo callbackInfo) {
        ActionBarTracker.onActionBar(content, Minecraft.getInstance());
    }
}
