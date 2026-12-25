// SPDX-License-Identifier: LGPL-3.0-only
// Copyright (C) 2026 MineAgent

package com.mineagent.mcevent;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * MineAgent 设置主页里的「事件上报」页。默认关闭；点“开始上报”后输入一次本机接收端口，
 * 运行中只显示“停止上报”。开关、地址和端口都不持久化，返回时回到 MineAgent 主页。
 */
final class EventSettingsScreen extends Screen {
    private final Screen parent;
    private EditBox portBox;
    private StringWidget statusWidget;
    private Button primaryButton;
    private Button secondaryButton;
    private String localMessage;
    private boolean localError;
    private boolean enteringPort;
    private boolean updatingPortText;

    EventSettingsScreen(Screen parent) {
        super(Component.literal("事件上报"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int center = width / 2;
        boolean running = Reporter.isRunning();

        addCenteredText(36, "事件上报");

        statusWidget = addCenteredText(68, "");
        statusWidget.setMaxWidth(Math.max(40, width - 20));

        if (enteringPort) {
            portBox = new EditBox(font, center - 60, 104, 120, 20, Component.literal("端口"));
            portBox.setMaxLength(5);
            portBox.setValue(Integer.toString(Reporter.port()));
            portBox.setResponder(this::onPortEdited);
            addRenderableWidget(portBox);
            setInitialFocus(portBox);

            primaryButton = Button.builder(Component.literal("开始上报"), button -> confirmStart())
                    .bounds(center - 100, 140, 200, 20).build();
            addRenderableWidget(primaryButton);

            secondaryButton = Button.builder(Component.literal("取消"), button -> cancelPortEntry())
                    .bounds(center - 100, 166, 200, 20).build();
            addRenderableWidget(secondaryButton);
        } else {
            portBox = null;
            primaryButton = Button.builder(Component.literal(running ? "停止上报" : "开始上报"),
                            button -> onPrimaryPressed())
                    .bounds(center - 100, 140, 200, 20).build();
            addRenderableWidget(primaryButton);

            secondaryButton = Button.builder(Component.literal("返回"), button -> onClose())
                    .bounds(center - 100, 166, 200, 20).build();
            addRenderableWidget(secondaryButton);
        }

        refreshUi();
    }

    private StringWidget addCenteredText(int y, String text) {
        Component message = Component.literal(text);
        StringWidget widget = new StringWidget(0, y, font.width(message), 20, message, font);
        centerText(widget);
        addRenderableWidget(widget);
        return widget;
    }

    private void centerText(StringWidget widget) {
        widget.setX(Math.max(4, (width - widget.getWidth()) / 2));
    }

    private void onPortEdited(String value) {
        if (updatingPortText) {
            return;
        }
        String digits = value.replaceAll("[^0-9]", "");
        if (digits.length() > 5) {
            digits = digits.substring(0, 5);
        }
        if (!digits.equals(value)) {
            updatingPortText = true;
            try {
                portBox.setValue(digits);
            } finally {
                updatingPortText = false;
            }
        }
    }

    /** @return the entered port, or null after showing why it is not usable */
    private Integer readPort() {
        String text = portBox.getValue().trim();
        if (text.isEmpty()) {
            localMessage = "请输入 1–65535 之间的端口";
            localError = true;
            return null;
        }
        try {
            int value = Integer.parseInt(text);
            if (value < 1 || value > 65535) {
                localMessage = "端口必须在 1 到 65535 之间";
                localError = true;
                return null;
            }
            localMessage = null;
            return value;
        } catch (NumberFormatException e) {
            localMessage = "端口必须是整数";
            localError = true;
            return null;
        }
    }

    private void onPrimaryPressed() {
        localMessage = null;
        localError = false;
        if (Reporter.isRunning()) {
            Reporter.stop();
            rebuildWidgets();
            return;
        }
        enteringPort = true;
        rebuildWidgets();
    }

    private void confirmStart() {
        localMessage = null;
        localError = false;
        Integer requested = readPort();
        if (requested == null) {
            refreshUi();
            return;
        }
        if (Reporter.start(requested)) {
            enteringPort = false;
            rebuildWidgets();
            return;
        }
        localMessage = "无法开启上报";
        localError = true;
        refreshUi();
    }

    private void cancelPortEntry() {
        enteringPort = false;
        localMessage = null;
        localError = false;
        rebuildWidgets();
    }

    private void refreshUi() {
        String status;
        ChatFormatting color;
        if (localMessage != null) {
            status = localMessage;
            color = localError ? ChatFormatting.RED : ChatFormatting.GREEN;
        } else if (enteringPort) {
            status = "请输入本机接收端口（1–65535）";
            color = ChatFormatting.GRAY;
        } else if (Reporter.isRunning()) {
            status = "状态：正在上报 " + Reporter.endpoint();
            color = ChatFormatting.GREEN;
        } else {
            status = "状态：未开启上报";
            color = ChatFormatting.GRAY;
        }
        statusWidget.setMessage(Component.literal(status).withStyle(color));
        centerText(statusWidget);
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreenAndShow(parent);
        }
    }
}
