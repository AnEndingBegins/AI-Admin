package cn.iocoder.yudao.server.lifecycle;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/** Starts the ERP forecast and knowledge embedding services for the local backend. */
@Component
@Profile("local")
@ConditionalOnProperty(prefix = "yudao.local-services", name = "enabled", matchIfMissing = true)
@Slf4j
public class LocalCompanionServices implements SmartLifecycle {

    private final ObjectMapper mapper;
    private final List<Process> owned = new ArrayList<>();
    private volatile boolean running;

    @Value("${yudao.local-services.project-directory:${user.dir}}")
    private String projectDirectory;
    @Value("${yudao.local-services.node-executable:D:/nodejs/node.exe}")
    private String nodeExecutable;
    @Value("${yudao.local-services.embedding-runtime:E:/ERP-Forecast-Runtime/ai-embedding}")
    private String embeddingRuntime;
    @Value("${yudao.local-services.embedding-enabled:true}")
    private boolean embeddingEnabled;
    @Value("${yudao.erp.forecast.enabled:false}")
    private boolean forecastEnabled;
    @Value("${yudao.erp.forecast.url:http://127.0.0.1:18765}")
    private String forecastUrl;

    public LocalCompanionServices(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public synchronized void start() {
        if (running) {
            return;
        }
        Path root = locateProject();
        if (forecastEnabled) {
            URI forecast = URI.create(forecastUrl);
            if (isLocalHttp(forecast)) {
                Path directory = root.resolve("tools/erp-forecast");
                String python = System.getProperty("os.name").startsWith("Windows")
                        ? ".venv/Scripts/python.exe" : ".venv/bin/python";
                int port = forecast.getPort() < 0 ? 80 : forecast.getPort();
                startService(root, "ERP Forecast", "erp-forecast", port, directory,
                        new ProcessBuilder(directory.resolve(python).toString(), "-u", "-m", "uvicorn",
                                "forecast_service.api:app", "--host", "127.0.0.1", "--port", String.valueOf(port),
                                "--workers", "1", "--ws", "none", "--no-access-log"),
                        health -> health.path("engine").isTextual());
            }
        }
        if (embeddingEnabled && !Thread.currentThread().isInterrupted()) {
            Path script = root.resolve("script/ai-knowledge/local-embeddings.cjs");
            startService(root, "AI Embeddings", "ai-embeddings", 18766, root,
                    new ProcessBuilder(nodeExecutable, script.toString(), embeddingRuntime),
                    health -> "BAAI/bge-small-zh-v1.5".equals(health.path("model").asText()));
        }
        running = true;
    }

    private void startService(Path root, String name, String logName, int port, Path directory,
                              ProcessBuilder builder, Predicate<JsonNode> identity) {
        if (isHealthy(port, identity)) {
            log.info("{} 已就绪，复用 127.0.0.1:{}", name, port);
            return;
        }
        if (isListening(port)) {
            log.error("{} 无法启动，127.0.0.1:{} 上的进程未通过该服务的健康检查", name, port);
            return;
        }
        Path logDirectory = root.resolve("ai-admin-server/target/local-logs");
        Path stderr = logDirectory.resolve(logName + ".err.log");
        Process process = null;
        try {
            Files.createDirectories(logDirectory);
            process = builder.directory(directory.toFile())
                    .redirectOutput(ProcessBuilder.Redirect.appendTo(logDirectory.resolve(logName + ".out.log").toFile()))
                    .redirectError(ProcessBuilder.Redirect.appendTo(stderr.toFile()))
                    .start();
            long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
            while (process.isAlive() && System.nanoTime() < deadline) {
                if (isHealthy(port, identity)) {
                    owned.add(process);
                    log.info("{} 随主服务启动成功，地址 http://127.0.0.1:{}", name, port);
                    return;
                }
                Thread.sleep(250L);
            }
            log.error("{} 未通过启动健康检查，日志：{}", name, stderr);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("{} 启动等待被中断", name);
        } catch (IOException e) {
            log.error("{} 启动失败，日志：{}", name, stderr, e);
        }
        if (process != null) {
            stopProcess(process);
        }
    }

    private boolean isHealthy(int port, Predicate<JsonNode> identity) {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) URI.create("http://127.0.0.1:" + port + "/health")
                    .toURL().openConnection(java.net.Proxy.NO_PROXY);
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(400);
            connection.setReadTimeout(600);
            if (connection.getResponseCode() != 200) {
                return false;
            }
            try (InputStream body = connection.getInputStream()) {
                JsonNode health = mapper.readTree(body);
                return health != null && "ok".equals(health.path("status").asText()) && identity.test(health);
            }
        } catch (IOException e) {
            return false;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static boolean isListening(int port) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("127.0.0.1", port), 300);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static boolean isLocalHttp(URI uri) {
        return "http".equalsIgnoreCase(uri.getScheme())
                && ("127.0.0.1".equals(uri.getHost()) || "localhost".equalsIgnoreCase(uri.getHost()));
    }

    private Path locateProject() {
        Path configured = Paths.get(projectDirectory).toAbsolutePath().normalize();
        for (Path directory = configured; directory != null; directory = directory.getParent()) {
            if (Files.isRegularFile(directory.resolve("script/windows/start-local.ps1"))) {
                return directory;
            }
        }
        return configured;
    }

    @Override
    public synchronized void stop() {
        for (Process process : owned) {
            stopProcess(process);
        }
        owned.clear();
        running = false;
    }

    private static void stopProcess(Process process) {
        // A Windows virtualenv executable can relay to a separate Python process.
        List<ProcessHandle> descendants = process.descendants().collect(Collectors.toList());
        process.destroy();
        descendants.forEach(ProcessHandle::destroy);
        try {
            if (!process.waitFor(3, java.util.concurrent.TimeUnit.SECONDS)) {
                process.destroyForcibly();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
        } finally {
            descendants.stream().filter(ProcessHandle::isAlive).forEach(ProcessHandle::destroyForcibly);
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public int getPhase() {
        return -100;
    }
}
