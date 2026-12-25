// SPDX-License-Identifier: LGPL-3.0-only
// Copyright (C) 2026 MineAgent

package com.mineagent.mcevent;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** 本机玩家的装备损坏事件，以原版实体事件为准，不推断背包变化。 */
public final class ItemBreakTracker {
    private ItemBreakTracker() {
    }

    public static void onEntityEvent(LivingEntity entity, byte event, Minecraft minecraft) {
        if (minecraft.player == null || minecraft.level == null || entity != minecraft.player) {
            return;
        }

        EquipmentSlot slot = switch (event) {
            case EntityEvent.MAINHAND_BREAK -> EquipmentSlot.MAINHAND;
            case EntityEvent.OFFHAND_BREAK -> EquipmentSlot.OFFHAND;
            case EntityEvent.HEAD_BREAK -> EquipmentSlot.HEAD;
            case EntityEvent.CHEST_BREAK -> EquipmentSlot.CHEST;
            case EntityEvent.LEGS_BREAK -> EquipmentSlot.LEGS;
            case EntityEvent.FEET_BREAK -> EquipmentSlot.FEET;
            case EntityEvent.BODY_BREAK -> EquipmentSlot.BODY;
            case EntityEvent.SADDLE_BREAK -> EquipmentSlot.SADDLE;
            default -> null;
        };
        if (slot == null) {
            return;
        }

        // 在原版播放损坏效果前读取；若装备同步已清空该槽位，仍上报损坏事实。
        ItemStack stack = entity.getItemBySlot(slot);
        String item = null;
        if (!stack.isEmpty()) {
            Identifier key = BuiltInRegistries.ITEM.getKey(stack.getItem());
            item = key != null ? key.toString() : null;
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("item", item);
        data.put("slot", slot.getName());
        Events.report("item_break", data);
    }
}
