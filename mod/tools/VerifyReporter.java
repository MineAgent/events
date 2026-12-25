// SPDX-License-Identifier: LGPL-3.0-only
// Copyright (C) 2026 MineAgent

package com.mineagent.mcevent;

import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 脱离游戏的 Reporter 自检：默认关闭、手动端口开关、停止/重启、无效端口、启动参数覆盖。
 *
 * <pre>
 * javac --release 25 -encoding UTF-8 -cp "$SLF4J" -d /tmp/mcevent-verify \
 *   src/main/java/com/mineagent/mcevent/Reporter.java tools/VerifyReporter.java
 * java -cp "/tmp/mcevent-verify:$SLF4J" com.mineagent.mcevent.VerifyReporter
 * </pre>
 */
public final class VerifyReporter {
    private VerifyReporter() {
    }

    public static void main(String[] args) throws Exception {
        check(!Reporter.isRunning(), "初始状态应关闭");

        // 1. 无参数启动：默认关闭，不向旧的 3422 发送。
        try (Receiver legacy = bindDefaultOrSkip()) {
            System.clearProperty("mcevent.endpoint");
            Reporter.init();
            check(!Reporter.isRunning(), "无参数启动应保持关闭");
            Reporter.post("{\"type\":\"default_off\"}");
            Thread.sleep(600);
            check(legacy.count() == 0, "默认关闭时不应发送任何事件");
        }

        // 2. 设置页开关：按端口开启 -> 发送 -> 停止 -> 不再发送 -> 再次开启。
        try (Receiver receiver = new Receiver(0)) {
            int port = receiver.port();
            URI expected = URI.create("http://127.0.0.1:" + port + "/");
            check(Reporter.start(port), "开启上报应成功");
            check(Reporter.isRunning(), "开启后应处于上报状态");
            check(Reporter.endpoint().equals(expected), "手动端口应对应 127.0.0.1 地址");
            check(Reporter.port() == port, "port() 应返回本次输入的端口");

            Reporter.post("{\"type\":\"manual_on\"}");
            check(receiver.awaitCount(1, 3000), "开启后应收到事件");
            check(receiver.bodies().get(0).contains("manual_on"), "应收到原始 JSON");

            Reporter.stop();
            check(!Reporter.isRunning(), "停止后应处于关闭状态");
            int before = receiver.count();
            Reporter.post("{\"type\":\"after_stop\"}");
            Thread.sleep(400);
            check(receiver.count() == before, "停止后不应再发送事件");

            check(Reporter.start(port), "停止后应能再次开启");
            Thread.sleep(300);
            check(receiver.count() == before, "再次开启不应补发停止期间产生的事件");
            Reporter.post("{\"type\":\"manual_again\"}");
            check(receiver.awaitCount(before + 1, 3000), "再次开启后应恢复发送");

            int runningCount = receiver.count();
            check(!Reporter.start(0), "端口 0 应被拒绝");
            check(!Reporter.start(65536), "端口 65536 应被拒绝");
            check(Reporter.isRunning(), "非法端口不应关闭当前上报");
            Reporter.post("{\"type\":\"still_running\"}");
            check(receiver.awaitCount(runningCount + 1, 3000), "非法端口尝试后原上报应继续");
            Reporter.stop();
        }

        // 3. 显式 -Dmcevent.endpoint：本次启动直接开始上报，路径原样保留。
        try (Receiver receiver = new Receiver(0)) {
            URI target = URI.create("http://127.0.0.1:" + receiver.port() + "/legacy/path");
            System.setProperty("mcevent.endpoint", target.toString());
            Reporter.init();
            check(Reporter.isRunning(), "显式启动参数应立即开启上报");
            check(Reporter.endpoint().equals(target), "启动参数地址应原样生效");
            check(Reporter.port() == receiver.port(), "启动参数的端口应可预填到设置页");

            Reporter.post("{\"type\":\"legacy_override\"}");
            check(receiver.awaitCount(1, 3000), "启动参数指定时应自动发送");
            check(receiver.paths().get(0).equals("/legacy/path"), "应保留启动参数里的路径");
            Reporter.stop();
        }

        // 4. 非法或非 http(s) 的启动参数：只降级为关闭，不抛异常。
        System.setProperty("mcevent.endpoint", "not a uri");
        Reporter.init();
        check(!Reporter.isRunning(), "非法启动参数应保持关闭");

        System.setProperty("mcevent.endpoint", "ftp://127.0.0.1:1234/");
        Reporter.init();
        check(!Reporter.isRunning(), "非 http(s) 启动参数应保持关闭");

        System.clearProperty("mcevent.endpoint");
        Reporter.stop();
        System.out.println("VerifyReporter OK");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static Receiver bindDefaultOrSkip() throws IOException {
        try {
            return new Receiver(3422);
        } catch (IOException busy) {
            throw new AssertionError("端口 3422 被占用，请先停掉接收端再运行自检", busy);
        }
    }

    private static final class Receiver implements AutoCloseable {
        private final HttpServer server;
        private final List<String> bodies = new CopyOnWriteArrayList<>();
        private final List<String> paths = new CopyOnWriteArrayList<>();

        private Receiver(int port) throws IOException {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
            server.createContext("/", exchange -> {
                try {
                    byte[] body = exchange.getRequestBody().readAllBytes();
                    bodies.add(new String(body, StandardCharsets.UTF_8));
                    paths.add(exchange.getRequestURI().toString());
                    exchange.sendResponseHeaders(200, -1);
                } finally {
                    exchange.close();
                }
            });
            server.start();
        }

        private int port() {
            return server.getAddress().getPort();
        }

        private int count() {
            return bodies.size();
        }

        private List<String> bodies() {
            return bodies;
        }

        private List<String> paths() {
            return paths;
        }

        private boolean awaitCount(int expected, long timeoutMillis) throws InterruptedException {
            long deadline = System.nanoTime() + timeoutMillis * 1_000_000L;
            while (System.nanoTime() < deadline) {
                if (bodies.size() >= expected) {
                    return true;
                }
                Thread.sleep(20);
            }
            return bodies.size() >= expected;
        }

        @Override
        public void close() {
            server.stop(0);
        }
    }
}
