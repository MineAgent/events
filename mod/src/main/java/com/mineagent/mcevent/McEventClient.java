// SPDX-License-Identifier: LGPL-3.0-only
// Copyright (C) 2026 MineAgent

package com.mineagent.mcevent;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.VersionParsingException;
import net.fabricmc.loader.api.metadata.version.VersionPredicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class McEventClient implements ClientModInitializer {
    private static final Logger LOGGER = LoggerFactory.getLogger("mc-event");
    private static final String SETTINGS_HUB_VERSION = ">=1.4.0";

    private static boolean baritoneAvailable;

    @Override
    public void onInitializeClient() {
        Reporter.init();

        if (FabricLoader.getInstance().isModLoaded("baritone")) {
            try {
                BaritoneHook.init();
                baritoneAvailable = true;
                LOGGER.info("mc-event: 已接入 Baritone 任务结束事件");
            } catch (Throwable throwable) {
                LOGGER.warn("mc-event: 接入 Baritone 失败，忽略该事件", throwable);
            }
        } else {
            LOGGER.info("mc-event: 未安装 Baritone，跳过任务结束事件");
        }

        if (FabricLoader.getInstance().isModLoaded("httpdprovider")) {
            try {
                EventHttpHook.register();
                LOGGER.info("mc-event: 已挂载 /evt 事件目录");
            } catch (Throwable throwable) {
                LOGGER.warn("mc-event: 挂载 /evt 失败，忽略该端点", throwable);
            }
            if (supportsSettingsHub()) {
                try {
                    EventSettingsHook.register();
                    LOGGER.info("mc-event: 已在 MineAgent 设置页登记「事件上报」");
                } catch (Throwable throwable) {
                    LOGGER.warn("mc-event: 登记 MineAgent 设置页失败，忽略该入口", throwable);
                }
            } else {
                LOGGER.info("mc-event: MGHttpdProvider 版本低于 1.4.0，跳过 MineAgent 设置页入口（/evt 不受影响）");
            }
        } else {
            LOGGER.info("mc-event: 未安装 MGHttpdProvider，跳过 /evt 事件目录");
        }
    }

    /** 1.4.0 起 provider 才提供共享设置主页；旧版本没有 MineAgentSettings。 */
    private static boolean supportsSettingsHub() {
        return FabricLoader.getInstance().getModContainer("httpdprovider")
                .map(container -> {
                    try {
                        return VersionPredicate.parse(SETTINGS_HUB_VERSION)
                                .test(container.getMetadata().getVersion());
                    } catch (VersionParsingException invalid) {
                        return false;
                    }
                })
                .orElse(false);
    }

    /** 每个客户端 tick 调用；没装 Baritone 时不会加载 BaritoneHook。 */
    public static void tickBaritone() {
        if (baritoneAvailable) {
            BaritoneHook.onEndTick();
        }
    }
}
