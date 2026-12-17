package com.example.japanweb.service.ai;

import com.example.japanweb.exception.ApiException;
import com.example.japanweb.exception.ErrorCode;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

/** Groq chat completions (OpenAI-compatible API). Configured with GROQ_API_KEY and GROQ_MODEL. */
@Slf4j
@Component
public class GroqClient {
    public record Message(String role, String content) {}

    private static final int RATE_LIMIT_RETRIES = 2;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final ObjectMapper mapper;
    private final String apiKey;
    private final String model;
    private final URI completions;

    public GroqClient(ObjectMapper mapper,
                      @Value("${GROQ_API_KEY:}") String apiKey,
                      @Value("${GROQ_MODEL:openai/gpt-oss-120b}") String model,
                      @Value("${GROQ_BASE_URL:https://api.groq.com/openai/v1}") String baseUrl) {
        this.mapper = mapper;
        this.apiKey = apiKey.strip();
        this.model = model.isBlank() ? "openai/gpt-oss-120b" : model.strip();
        this.completions = URI.create(baseUrl.strip().replaceAll("/+$", "") + "/chat/completions");
    }

    public boolean configured() {
        return !apiKey.isEmpty();
    }

    /** One completion in JSON mode, parsed. Throws 502 when the model does not return a JSON object. */
    public JsonNode json(String system, String user, double temperature, int maxTokens) {
        return json(system, user, temperature, maxTokens, RATE_LIMIT_RETRIES);
    }

    /** As {@link #json(String, String, double, int)}, waiting out up to {@code retries} rate limits (background jobs). */
    public JsonNode json(String system, String user, double temperature, int maxTokens, int retries) {
        ObjectNode body = body(List.of(new Message("system", system), new Message("user", user)), temperature, maxTokens, false);
        // Writing exercises needs more thought than chatting; low effort produced broken blanks and repeated options.
        if (body.has("reasoning_effort")) body.put("reasoning_effort", "medium");
        body.putObject("response_format").put("type", "json_object");
        HttpResponse<String> response = send(body, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8), retries);
        try {
            String content = mapper.readTree(response.body()).path("choices").path(0).path("message").path("content").asText("");
            JsonNode parsed = mapper.readTree(stripFence(content));
            if (parsed == null || !parsed.isObject()) throw badOutput();
            return parsed;
        } catch (IOException error) {
            throw badOutput();
        }
    }

    /**
     * Streams the reply as server-sent events, one JSON string per chunk ({@code data: "..."}),
     * then {@code data: [DONE]}; {@code data: [ERROR]} if Groq breaks off mid-reply.
     */
    public HttpResponse<InputStream> openStream(List<Message> messages, double temperature, int maxTokens) {
        return send(body(messages, temperature, maxTokens, true), HttpResponse.BodyHandlers.ofInputStream(), RATE_LIMIT_RETRIES);
    }

    /** Copies an opened stream to the client (see {@link #openStream}). */
    public void pipe(HttpResponse<InputStream> response, OutputStream output) throws IOException {
        try (var reader = new BufferedReader(new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.startsWith("data:")) continue;
                String data = line.substring(5).trim();
                if (data.equals("[DONE]")) break;
                String text = mapper.readTree(data).path("choices").path(0).path("delta").path("content").asText("");
                if (text.isEmpty()) continue;
                output.write(("data: " + mapper.writeValueAsString(text) + "\n\n").getBytes(StandardCharsets.UTF_8));
                output.flush();
            }
            output.write("data: [DONE]\n\n".getBytes(StandardCharsets.UTF_8));
        } catch (IOException error) {
            output.write("data: [ERROR]\n\n".getBytes(StandardCharsets.UTF_8));
        }
        output.flush();
    }

    private ObjectNode body(List<Message> messages, double temperature, int maxTokens, boolean stream) {
        ObjectNode body = mapper.createObjectNode();
        body.put("model", model);
        body.put("temperature", temperature);
        body.put("max_completion_tokens", maxTokens);
        body.put("stream", stream);
        // Groq reserves max tokens against the per-minute budget; low reasoning keeps replies inside it.
        if (model.contains("gpt-oss")) body.put("reasoning_effort", "low");
        ArrayNode list = body.putArray("messages");
        for (Message message : messages) list.addObject().put("role", message.role()).put("content", message.content());
        return body;
    }

    private <T> HttpResponse<T> send(ObjectNode body, HttpResponse.BodyHandler<T> handler, int retries) {
        if (!configured()) throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE, "AI chưa được cấu hình (thiếu GROQ_API_KEY)");
        try {
            HttpRequest request = HttpRequest.newBuilder(completions)
                .timeout(Duration.ofSeconds(90))
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(mapper.writeValueAsBytes(body)))
                .build();
            for (int attempt = 0; ; attempt++) {
                HttpResponse<T> response = http.send(request, handler);
                if (response.statusCode() == 200) return response;
                String detail = errorText(response.body());
                if (response.statusCode() == 400 && detail.contains("json_validate_failed")) {
                    log.info("Groq output failed JSON validation");
                    throw badOutput();
                }
                if (response.statusCode() == 429 && attempt < retries) {
                    double wait = response.headers().firstValue("retry-after").map(GroqClient::seconds).orElse(1.2 * (attempt + 1));
                    Thread.sleep((long) (Math.min(wait, retries > RATE_LIMIT_RETRIES ? 60 : 10) * 1000));
                    continue;
                }
                log.warn("Groq answered {} for model {}: {}", response.statusCode(), model, detail);
                throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE, response.statusCode() == 429
                    ? "AI đang quá tải. Đợi vài giây rồi thử lại."
                    : "AI tạm thời không phản hồi. Thử lại sau.");
            }
        } catch (IOException error) {
            log.warn("Groq request failed: {}", error.getMessage());
            throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE, "Không kết nối được tới AI. Thử lại sau.");
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE, "Yêu cầu AI bị ngắt.");
        }
    }

    /** Groq's error message (never contains the key), for logs and retry decisions. */
    private static String errorText(Object body) {
        try {
            String text = body instanceof InputStream stream
                ? new String(stream.readNBytes(2000), StandardCharsets.UTF_8)
                : String.valueOf(body);
            if (body instanceof InputStream stream) stream.close();
            return text.length() > 500 ? text.substring(0, 500) : text;
        } catch (IOException error) {
            return "";
        }
    }

    private static double seconds(String value) {
        try {
            return Math.max(0.2, Double.parseDouble(value));
        } catch (NumberFormatException error) {
            return 1.2;
        }
    }

    private static String stripFence(String raw) {
        String text = raw.strip();
        if (text.startsWith("```")) text = text.replaceFirst("^```(?:json)?\\s*", "").replaceFirst("\\s*```$", "");
        return text;
    }

    public static ApiException badOutput() {
        return new ApiException(ErrorCode.SERVICE_UNAVAILABLE, "AI trả về nội dung không hợp lệ. Hãy thử lại.");
    }
}
