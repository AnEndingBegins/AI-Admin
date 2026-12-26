package cn.iocoder.yudao.module.ai1.service.mcp;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;


import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;

/** Starts the colocated analytics MCP process together with the main application. */
@Component
@Slf4j
public class AiMcpProcessLifecycle implements SmartLifecycle {

    @Value("${yudao.ai1.mcp-process.enabled:true}")
    private boolean enabled;
    @Value("${yudao.ai1.mcp-process.project-directory:}")
    private String configuredProjectDirectory;
    @Value("${yudao.ai1.mcp-process.python-executable:}")
    private String configuredPythonExecutable;
    @Value("${yudao.ai1.mcp-process.port:18787}")
    private int port;
    @Value("${yudao.ai1.mcp-process.tenant-id:173}")
    private long tenantId;
    @Value("${yudao.ai1.mcp-process.startup-timeout-seconds:20}")
    private int startupTimeoutSeconds;

    private volatile boolean running;
    private volatile Process managedProcess;

    @Override
    public synchronized void start() {
        if (!enabled) {
            log.info("[AiMcpProcessLifecycle][MCP 子进程自动启动已关闭]");
            running = true;
            return;
        }
        if (isPortListening()) {
            log.info("[AiMcpProcessLifecycle][MCP 已在 127.0.0.1:{} 监听，复用现有进程]", port);
            running = true;
            return;
        }

        try {
            Path projectRoot = locateProjectRoot();
            Path script = projectRoot.resolve("tools").resolve("primate-analytics-mcp").resolve("server.py");
            if (!Files.isRegularFile(script)) {
                log.error("[AiMcpProcessLifecycle][未找到 MCP 服务脚本：{}]", script);
                running = true;
                return;
            }
            String python = resolvePythonExecutable(projectRoot);
            Path mcpDirectory = script.getParent();
            Path stdout = mcpDirectory.resolve("server.log");
            Path stderr = mcpDirectory.resolve("server-error.log");
            ProcessBuilder builder = new ProcessBuilder(python, script.toString())
                    .directory(projectRoot.toFile())
                    .redirectOutput(ProcessBuilder.Redirect.appendTo(stdout.toFile()))
                    .redirectError(ProcessBuilder.Redirect.appendTo(stderr.toFile()));
            builder.environment().put("MCP_PORT", String.valueOf(port));
            builder.environment().put("PRIMATE_TENANT_ID", String.valueOf(tenantId));
            managedProcess = builder.start();

            long deadline = System.currentTimeMillis() + Math.max(1, startupTimeoutSeconds) * 1000L;
            while (System.currentTimeMillis() < deadline) {
                if (isPortListening()) {
                    log.info("[AiMcpProcessLifecycle][MCP 自动启动成功，地址 http://127.0.0.1:{}/mcp]", port);
                    running = true;
                    return;
                }
                if (!managedProcess.isAlive()) {
                    log.error("[AiMcpProcessLifecycle][MCP 子进程已退出，退出码({})，错误日志：{}]",
                            managedProcess.exitValue(), stderr);
                    managedProcess = null;
                    running = true;
                    return;
                }
                Thread.sleep(300L);
            }
            log.error("[AiMcpProcessLifecycle][等待 MCP 在端口 {} 启动超时，错误日志：{}]", port, stderr);
            stopManagedProcess();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("[AiMcpProcessLifecycle][等待 MCP 启动时被中断]");
            stopManagedProcess();
        } catch (Exception e) {
            log.error("[AiMcpProcessLifecycle][启动 MCP 子进程失败]", e);
            stopManagedProcess();
        } finally {
            running = true;
        }
    }

    private Path locateProjectRoot() {
        if (configuredProjectDirectory != null && !configuredProjectDirectory.trim().isEmpty()) {
            return Paths.get(configuredProjectDirectory).toAbsolutePath().normalize();
        }
        Path current = Paths.get(System.getProperty("user.dir")).toAbsolutePath().normalize();
        Path found = findProjectRoot(current);
        if (found != null) {
            return found;
        }
        try {
            Path artifact = Paths.get(getClass().getProtectionDomain().getCodeSource().getLocation().toURI())
                    .toAbsolutePath().normalize();
            found = findProjectRoot(Files.isDirectory(artifact) ? artifact : artifact.getParent());
            if (found != null) {
                return found;
            }
        } catch (Exception e) {
            log.debug("[AiMcpProcessLifecycle][无法从应用制品路径定位项目目录]", e);
        }
        return current;
    }

    private Path findProjectRoot(Path start) {
        Path current = start;
        while (current != null) {
            if (Files.isRegularFile(current.resolve("tools/primate-analytics-mcp/server.py"))) {
                return current;
            }
            current = current.getParent();
        }
        return null;
    }

    private String resolvePythonExecutable(Path projectRoot) {
        if (configuredPythonExecutable != null && !configuredPythonExecutable.trim().isEmpty()) {
            return configuredPythonExecutable;
        }
        List<Path> candidates = Arrays.asList(
                projectRoot.resolve("tools/primate-analytics-mcp/.venv/Scripts/python.exe"),
                projectRoot.resolve("tools/primate-analytics-mcp/.venv/bin/python"));
        for (Path candidate : candidates) {
            if (Files.isRegularFile(candidate)) {
                return candidate.toString();
            }
        }
        return isWindows() ? "python" : "python3";
    }

    private boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase().contains("win");
    }

    private boolean isPortListening() {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("127.0.0.1", port), 250);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    @Override
    public synchronized void stop() {
        stopManagedProcess();
        running = false;
    }

    private void stopManagedProcess() {
        Process process = managedProcess;
        managedProcess = null;
        if (process == null || !process.isAlive()) {
            return;
        }
        process.destroy();
        try {
            if (!process.waitFor(3, java.util.concurrent.TimeUnit.SECONDS)) {
                process.destroyForcibly();
            }
            log.info("[AiMcpProcessLifecycle][已停止主服务启动的 MCP 子进程]");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public boolean isAutoStartup() {
        return true;
    }

    @Override
    public int getPhase() {
        return -100;
    }
}
