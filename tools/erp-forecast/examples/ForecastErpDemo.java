import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;

/** Java 11 example for submitting and polling one ERP forecast job. */
public class ForecastErpDemo {
    private static final Pattern STATUS = Pattern.compile("\"status\"\\s*:\\s*\"([^\"]+)\"");

    public static void main(String[] args) throws Exception {
        if (args.length != 3) {
            throw new IllegalArgumentException("Usage: java ForecastErpDemo.java BASE_URL REQUEST.json RESULT.json");
        }
        URI server = URI.create(args[0]);
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        HttpResponse<String> accepted = client.send(
            HttpRequest.newBuilder(server.resolve("/v1/tasks")).timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .POST(HttpRequest.BodyPublishers.ofFile(Path.of(args[1]))).build(),
            HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
        );
        requireStatus(accepted, 202);
        URI statusUri = server.resolve(accepted.headers().firstValue("Location").orElseThrow());
        Instant deadline = Instant.now().plus(Duration.ofMinutes(20));
        while (Instant.now().isBefore(deadline)) {
            HttpResponse<String> state = get(client, statusUri);
            var match = STATUS.matcher(state.body());
            if (!match.find()) {
                throw new IllegalStateException("Unexpected status response: " + state.body());
            }
            String status = match.group(1);
            if (status.equals("succeeded")) {
                String result = get(client, URI.create(statusUri + "/result")).body();
                Files.writeString(Path.of(args[2]), result, StandardCharsets.UTF_8);
                System.out.println(state.body());
                return;
            }
            if (status.equals("failed") || status.equals("timed_out")) {
                throw new IllegalStateException("Forecast job ended: " + state.body());
            }
            Thread.sleep(1_000);
        }
        throw new IllegalStateException("Polling deadline elapsed: " + statusUri);
    }

    private static HttpResponse<String> get(HttpClient client, URI uri) throws Exception {
        var response = client.send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10)).GET().build(),
                                   HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        requireStatus(response, 200);
        return response;
    }

    private static void requireStatus(HttpResponse<String> response, int expected) {
        if (response.statusCode() != expected) {
            throw new IllegalStateException("HTTP " + response.statusCode() + ": " + response.body());
        }
    }
}
