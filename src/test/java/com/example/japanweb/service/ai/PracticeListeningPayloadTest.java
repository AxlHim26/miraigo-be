package com.example.japanweb.service.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PracticeListeningPayloadTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final PracticeAiService service = new PracticeAiService(null, mapper);

    private JsonNode raw(String questions) throws Exception {
        return mapper.readTree("""
            {"title":"週末の予定","lines":[
              {"speaker":"A","text":"週末(しゅうまつ)は何をしますか。","translationVi":"Cuối tuần bạn làm gì?"},
              {"speaker":"b","text":"友達と映画を見に行きます。","translationVi":"Tôi đi xem phim với bạn."}
            ],"questions":[%s]}
            """.formatted(questions));
    }

    @Test
    void keepsAValidScriptAndShufflesTheRightAnswerTracked() throws Exception {
        var result = service.listeningPayload(raw("""
            {"question":"女の人は週末何をしますか。","options":["映画を見る","買い物をする","勉強する","寝る"],"answerIndex":0,"explanationVi":"Cô ấy nói đi xem phim."}
            """), "N5", "daily", 1);

        assertThat(result).isNotNull();
        assertThat(result.path("level").asText()).isEqualTo("N5");
        assertThat(result.path("lines")).hasSize(2);
        // Reading aids in brackets are removed from what is read aloud.
        assertThat(result.path("lines").get(0).path("text").asText()).isEqualTo("週末は何をしますか。");
        assertThat(result.path("lines").get(1).path("speaker").asText()).isEqualTo("B");
        JsonNode question = result.path("questions").get(0);
        String correct = question.path("correctOptionId").asText();
        String correctText = "";
        for (JsonNode option : question.path("options")) {
            if (option.path("id").asText().equals(correct)) correctText = option.path("text").asText();
        }
        assertThat(correctText).isEqualTo("映画を見る");
    }

    @Test
    void rejectsTooFewOrDuplicateOptions() throws Exception {
        assertThat(service.listeningPayload(raw("""
            {"question":"何をしますか。","options":["映画","映画","勉強","寝る"],"answerIndex":0,"explanationVi":"..."}
            """), "N5", null, 1)).isNull();
        assertThat(service.listeningPayload(raw(""), "N5", null, 1)).isNull();
    }
}
