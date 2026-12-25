// SPDX-License-Identifier: LGPL-3.0-only
// Copyright (C) 2026 MineAgent

package com.mineagent.mcevent;

import com.example.httpd.MineAgentSettings;
import net.minecraft.network.chat.Component;

/**
 * 把「事件上报」页登记到 MGHttpdProvider 1.4.0+ 的 MineAgent 设置主页。
 *
 * <p>这个类只在确认 provider 版本支持设置主页后才会被加载；旧 provider 没有
 * {@code MineAgentSettings} 时不会触发任何相关类。
 */
final class EventSettingsHook {
    private EventSettingsHook() {
    }

    static void register() {
        MineAgentSettings.register("mc-event:reporting", Component.literal("事件上报"),
                EventSettingsScreen::new);
    }
}
