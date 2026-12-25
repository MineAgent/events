// SPDX-License-Identifier: LGPL-3.0-only
// Copyright (C) 2026 MineAgent

package com.mineagent.mcevent.mixin;

import com.mineagent.mcevent.EffectTracker;
import com.mineagent.mcevent.HurtTracker;
import com.mineagent.mcevent.LifecycleTracker;
import com.mineagent.mcevent.PickupTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundTakeItemEntityPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateMobEffectPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveMobEffectPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
    // 在原版线程检查之后、效果变更之前取快照，避免网络线程重复报告。
    @Inject(method = "handleUpdateMobEffect", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;forceAddEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)V"))
    private void mcevent$onEffectUpdate(ClientboundUpdateMobEffectPacket packet, CallbackInfo callbackInfo) {
        EffectTracker.onUpdate(packet, Minecraft.getInstance());
    }

    @Inject(method = "handleRemoveMobEffect", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;removeEffectNoUpdate(Lnet/minecraft/core/Holder;)Lnet/minecraft/world/effect/MobEffectInstance;"))
    private void mcevent$onEffectRemove(ClientboundRemoveMobEffectPacket packet, CallbackInfo callbackInfo) {
        EffectTracker.onRemove(packet, Minecraft.getInstance());
    }

    @Inject(method = "handleDamageEvent", at = @At("HEAD"))
    private void mcevent$onDamage(ClientboundDamageEventPacket packet, CallbackInfo callbackInfo) {
        HurtTracker.onDamage(packet, Minecraft.getInstance());
    }

    @Inject(method = "handleTakeItemEntity", at = @At("HEAD"))
    private void mcevent$onTakeItem(ClientboundTakeItemEntityPacket packet, CallbackInfo callbackInfo) {
        PickupTracker.onTakeItem(packet, Minecraft.getInstance());
    }

    @Inject(method = "handlePlayerCombatKill", at = @At("HEAD"))
    private void mcevent$onDeath(ClientboundPlayerCombatKillPacket packet, CallbackInfo callbackInfo) {
        LifecycleTracker.onDeath(packet, Minecraft.getInstance());
    }

    @Inject(method = "handleRespawn", at = @At("TAIL"))
    private void mcevent$onRespawn(ClientboundRespawnPacket packet, CallbackInfo callbackInfo) {
        LifecycleTracker.onRespawn(packet, Minecraft.getInstance());
    }
}
