// SPDX-License-Identifier: LGPL-3.0-only
// Copyright (C) 2026 MineAgent

package com.mineagent.mcevent.mixin;

import com.mineagent.mcevent.ItemBreakTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 在原版实体事件处理前观察损坏事件，不取消或改变原版效果。 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    @Inject(method = "handleEntityEvent(B)V", at = @At("HEAD"))
    private void mcevent$onItemBreak(byte event, CallbackInfo callbackInfo) {
        ItemBreakTracker.onEntityEvent((LivingEntity) (Object) this, event, Minecraft.getInstance());
    }
}
