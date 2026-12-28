package com.verlind.devassistant.scanner;

import io.modelcontextprotocol.json.McpJsonDefaults;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/** Asks a vision model running locally in Ollama what a picture shows. */
final class VisionService {
    private static final int MAX_SIDE = 768;

    private VisionService() { }

    static String describe(Path file) throws IOException {
        String model = System.getenv().getOrDefault("DEVASSISTANT_VISION_MODEL", "moondream");
        // Fixed to this computer, so pictures cannot be sent anywhere else.
        URI url = URI.create("http://127.0.0.1:11434/api/generate");
        String body = McpJsonDefaults.getMapper().writeValueAsString(Map.of(
                "model", model,
                "prompt", "Describe this image in one or two sentences.",
                "images", List.of(Base64.getEncoder().encodeToString(shrink(file))),
                "stream", false));
        HttpRequest request = HttpRequest.newBuilder(url)
                .timeout(Duration.ofSeconds(50))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        try {
            HttpResponse<String> response = HttpClient.newHttpClient()
                    .send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                return "(vision model error " + response.statusCode() + ", try: ollama pull " + model + ")";
            }
            Object answer = McpJsonDefaults.getMapper().readValue(response.body(), Map.class).get("response");
            return answer == null || answer.toString().isBlank() ? "(no description)" : answer.toString().strip();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "(description interrupted)";
        } catch (IOException e) {
            return "(vision model not reachable or too slow, is Ollama running?)";
        }
    }

    /** A smaller JPEG is faster for the model to process. */
    private static byte[] shrink(Path file) throws IOException {
        BufferedImage source = ImageIO.read(file.toFile());
        if (source == null) throw new IllegalArgumentException("This image format cannot be described.");
        double scale = Math.min(1.0, (double) MAX_SIDE / Math.max(source.getWidth(), source.getHeight()));
        int width = Math.max(1, (int) (source.getWidth() * scale));
        int height = Math.max(1, (int) (source.getHeight() * scale));
        BufferedImage small = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = small.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(source, 0, 0, width, height, Color.WHITE, null);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(small, "jpg", out);
        return out.toByteArray();
    }
}
