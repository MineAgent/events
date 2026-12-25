// SPDX-License-Identifier: LGPL-3.0-only
// Copyright (C) 2026 MineAgent

package com.mineagent.mcevent;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundRemoveMobEffectPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateMobEffectPacket;
import net.minecraft.world.effect.MobEffectInstance;

/** 只采集本机玩家的服务端效果同步，不将逐 tick 倒计时作为更新。 */
public final class EffectTracker {
    private EffectTracker() {
    }

    public static void onUpdate(ClientboundUpdateMobEffectPacket packet, Minecraft minecraft) {
        if (minecraft.level == null || minecraft.player == null
                || packet.getEntityId() != minecraft.player.getId()) {
            return;
        }
        Map<String, Object> before = snapshot(minecraft.player.getEffect(packet.getEffect()));
        Map<String, Object> after = snapshot(packet.getEffectAmplifier(), packet.getEffectDurationTicks(),
                packet.isEffectAmbient(), packet.isEffectVisible(), packet.effectShowsIcon());
        if (after.equals(before)) {
            return;
        }
        report(BuiltInRegistries.MOB_EFFECT.getKey(packet.getEffect().value()).toString(),
                before == null ? "added" : "updated", before, after);
    }

    public static void onRemove(ClientboundRemoveMobEffectPacket packet, Minecraft minecraft) {
        if (minecraft.level == null || minecraft.player == null
                || packet.entityId() != minecraft.player.getId()) {
            return;
        }
        report(BuiltInRegistries.MOB_EFFECT.getKey(packet.effect().value()).toString(), "removed",
                snapshot(minecraft.player.getEffect(packet.effect())), null);
    }

    private static Map<String, Object> snapshot(MobEffectInstance effect) {
        return effect == null ? null : snapshot(effect.getAmplifier(), effect.getDuration(),
                effect.isAmbient(), effect.isVisible(), effect.showIcon());
    }

    private static Map<String, Object> snapshot(int amplifier, int duration, boolean ambient,
                                               boolean visible, boolean showIcon) {
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("amplifier", amplifier);
        state.put("duration_ticks", duration);
        state.put("ambient", ambient);
        state.put("visible", visible);
        state.put("show_icon", showIcon);
        return state;
    }

    private static void report(String effect, String action, Map<String, Object> before,
                               Map<String, Object> after) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("effect", effect);
        data.put("action", action);
        data.put("before", before);
        data.put("after", after);
        Events.report("effect_change", data);
    }
}
