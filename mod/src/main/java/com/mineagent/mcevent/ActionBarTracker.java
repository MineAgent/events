// SPDX-License-Identifier: LGPL-3.0-only
// Copyright (C) 2026 MineAgent

package com.mineagent.mcevent;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** 动作栏事件：每次设置非空提示时上报，不按帧采集，也不去重。 */
public final class ActionBarTracker {
    private ActionBarTracker() {
    }

    public static void onActionBar(Component content, Minecraft minecraft) {
        if (content == null || minecraft.level == null) {
            return;
        }
        String text = content.getString();
        if (text.isEmpty()) {
            return;
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("message", text);
        Events.report("action_bar", data);
    }
}
