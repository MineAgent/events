// SPDX-License-Identifier: LGPL-3.0-only
// Copyright (C) 2026 MineAgent

package com.mineagent.mcevent;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 后台把 JSON 事件 POST 到本机接收端。
 *
 * <p>启动后默认不发送，由玩家在 MineAgent 设置页手动开启并输入本机端口，运行中可以停止；
 * 端口和开关都不持久化。显式设置 {@code -Dmcevent.endpoint=<http(s) URI>} 时，本次启动
 * 直接以上述地址开始上报（旧的启动覆盖行为）。游戏线程只负责入队，网络读写全部在工作线程
 * 完成，不会卡帧。
 */
public final class Reporter {
    private static final Logger LOGGER = LoggerFactory.getLogger("mc-event");
    private static final String ENDPOINT_PROPERTY = "mcevent.endpoint";
    private static final String HOST = "127.0.0.1";
    static final int DEFAULT_PORT = 3422;
    private static final URI DEFAULT_ENDPOINT =
            URI.create("http://" + HOST + ":" + DEFAULT_PORT + "/");
    private static final int QUEUE_CAPACITY = 1024;

    private static BlockingQueue<String> queue;
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(1))
            .build();
    private static final AtomicBoolean FAILURE_LOGGED = new AtomicBoolean();
    private static final Object STATE = new Object();

    private static URI endpoint = DEFAULT_ENDPOINT;
    private static boolean running;
    private static int lastPort = DEFAULT_PORT;
    private static Thread worker;

    private Reporter() {
    }

    /** 启动时调用一次；没有显式地址参数时保持默认关闭。 */
    static void init() {
        String configured = System.getProperty(ENDPOINT_PROPERTY);
        if (configured == null) {
            LOGGER.info("mc-event: 事件上报默认关闭；在 MineAgent 设置页手动开启，或用 -D{}=... 启动",
                    ENDPOINT_PROPERTY);
            return;
        }
        URI target = parseEndpoint(configured);
        if (target == null) {
            LOGGER.warn("mc-event: 忽略无效的 -D{}=\"{}\"；事件上报保持关闭",
                    ENDPOINT_PROPERTY, configured);
            return;
        }
        LOGGER.info("mc-event: -D{}={}，本次启动直接开始上报", ENDPOINT_PROPERTY, configured);
        start(target);
    }

    /** 设置页调用：开启上报到 127.0.0.1 的指定端口。端口非法时返回 false。 */
    static boolean start(int port) {
        if (port < 1 || port > 65535) {
            return false;
        }
        return start(URI.create("http://" + HOST + ":" + port + "/"));
    }

    /** 开启或切换上报目标（本次启动有效，不持久化）。 */
    static boolean start(URI target) {
        if (target == null) {
            return false;
        }
        synchronized (STATE) {
            endpoint = target;
            running = true;
            FAILURE_LOGGED.set(false);
            // A stopped worker must never take events from a later session.
            BlockingQueue<String> session = new LinkedBlockingQueue<>(QUEUE_CAPACITY);
            queue = session;
            int port = target.getPort();
            if (port < 1) {
                port = "https".equalsIgnoreCase(target.getScheme()) ? 443 : 80;
            }
            lastPort = port;

            Thread previous = worker;
            worker = null;
            if (previous != null) {
                previous.interrupt();
            }
            Thread next = new Thread(() -> run(session, target), "mc-event-http");
            next.setDaemon(true);
            worker = next;
            next.start();
        }
        LOGGER.info("mc-event: 开始上报，目标 {}", target);
        return true;
    }

    /** 设置页调用：停止上报并丢弃还没发出的队列，之后可以再次开启。 */
    static void stop() {
        Thread previous;
        boolean wasRunning;
        synchronized (STATE) {
            wasRunning = running;
            running = false;
            queue = null;
            previous = worker;
            worker = null;
        }
        if (previous != null) {
            previous.interrupt();
        }
        if (wasRunning) {
            LOGGER.info("mc-event: 已停止上报");
        }
    }

    static boolean isRunning() {
        synchronized (STATE) {
            return running;
        }
    }

    static URI endpoint() {
        synchronized (STATE) {
            return endpoint;
        }
    }

    /** 本次会话最近一次使用的端口，仅用于设置页预填，不持久化。 */
    static int port() {
        synchronized (STATE) {
            return lastPort;
        }
    }

    /** 游戏线程调用：未开启上报时直接丢弃；队列满时丢弃最旧的一条。 */
    static void post(String json) {
        synchronized (STATE) {
            if (!running) {
                return;
            }
            if (!queue.offer(json)) {
                queue.poll();
                queue.offer(json);
            }
        }
    }

    private static URI parseEndpoint(String text) {
        try {
            URI uri = URI.create(text.trim());
            String scheme = uri.getScheme();
            if (!uri.isAbsolute() || uri.getHost() == null || scheme == null
                    || uri.getPort() == 0 || uri.getPort() > 65535) {
                return null;
            }
            if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
                return null;
            }
            return uri;
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    private static void run(BlockingQueue<String> session, URI target) {
        while (true) {
            String body;
            try {
                body = session.take();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return;
            }

            synchronized (STATE) {
                if (queue != session) {
                    return;
                }
            }

            HttpRequest request = HttpRequest.newBuilder(target)
                    .timeout(Duration.ofSeconds(3))
                    .header("Content-Type", "application/json; charset=utf-8")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();

            try {
                HttpResponse<Void> response = CLIENT.send(request, HttpResponse.BodyHandlers.discarding());
                if (response.statusCode() >= 300) {
                    LOGGER.debug("mc-event: 服务器返回 {}", response.statusCode());
                }
            } catch (IOException exception) {
                if (FAILURE_LOGGED.compareAndSet(false, true)) {
                    LOGGER.warn("mc-event: 无法连接 {}（后续失败只记录 debug）", target, exception);
                } else {
                    LOGGER.debug("mc-event: POST 失败", exception);
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }
}
