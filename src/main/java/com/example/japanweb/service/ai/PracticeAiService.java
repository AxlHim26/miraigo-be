package com.example.japanweb.service.ai;

import com.example.japanweb.controller.PracticeToolsController.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.OutputStream;
import java.text.Normalizer;
import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;

/**
 * AI practice tools on Groq: reading passages, listening scripts, grammar drills, line annotation, word lookup,
 * sentence correction and the conversation partner. Responses keep the shapes the apps already read.
 */
@Service
@RequiredArgsConstructor
public class PracticeAiService {
    private static final Pattern JAPANESE = Pattern.compile("[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}]");
    private static final String[] OPTION_IDS = {"A", "B", "C", "D"};
    private static final java.security.SecureRandom RANDOM = new java.security.SecureRandom();
    private static final Map<String, String> LEVEL_GUIDE = Map.of(
        "N5", "Từ vựng cơ bản, câu rất ngắn, ngữ pháp đơn giản.",
        "N4", "Hội thoại đời thường, câu ngắn-trung bình, ngữ pháp cơ bản mở rộng.",
        "N3", "Tình huống thực tế, câu trung bình, có suy luận nhẹ.",
        "N2", "Nội dung xã hội/học tập, từ vựng khá phong phú, câu dài vừa.",
        "N1", "Nội dung tự nhiên, chiều sâu hơn, nhưng vẫn dễ đọc với văn bản ngắn.");
    private static final Map<String, String> TOPICS = Map.of(
        "daily", "Cuộc sống hằng ngày", "family", "Gia đình", "school", "Trường học", "travel", "Du lịch");
    private static final Map<String, int[]> LENGTHS = Map.of("short", new int[]{4, 6}, "medium", new int[]{7, 9}, "long", new int[]{10, 13});

    private final GroqClient groq;
    private final ObjectMapper mapper;

    public boolean available() {
        return groq.configured();
    }

    // ── Reading ──────────────────────────────────────────────────────────────

    public JsonNode reading(ReadingInput input) {
        int count = input.questionCount() == null ? 5 : input.questionCount();
        int tokens = "long".equals(input.length()) || count == 6 ? 4000 : 3200;
        String prompt = readingPrompt(input, count);
        for (int attempt = 0; attempt < 2; attempt++) {
            JsonNode raw = groq.json("Bạn chỉ trả về JSON hợp lệ. Không thêm giải thích.", prompt, attempt == 0 ? 0.7 : 0.3, tokens);
            ObjectNode exercise = readingPayload(raw, input, count);
            if (exercise != null) return exercise;
        }
        throw GroqClient.badOutput();
    }

    private String readingPrompt(ReadingInput input, int count) {
        int[] range = input.length() == null ? new int[]{6, 10} : LENGTHS.get(input.length());
        return String.join("\n",
            "Bạn là người tạo đề luyện đọc tiếng Nhật cho học viên Việt Nam.",
            "Trình độ mục tiêu: " + input.proficiencyLevel() + ". " + LEVEL_GUIDE.get(input.proficiencyLevel()),
            input.topic() == null ? "" : "Chủ đề bắt buộc: " + TOPICS.get(input.topic()) + ".",
            "Hãy tạo 1 bài đọc ngắn kèm câu hỏi trắc nghiệm.",
            "Yêu cầu bắt buộc:",
            "- Bài đọc bằng tiếng Nhật, " + range[0] + "–" + range[1] + " câu, mỗi câu một dòng (ngăn cách bằng \\n).",
            "- Tạo đúng " + count + " câu hỏi trắc nghiệm bám sát bài đọc.",
            "- CÂU HỎI và 4 ĐÁP ÁN phải là TIẾNG NHẬT đúng trình độ.",
            "- answerIndex là số 0..3 trỏ tới đáp án đúng.",
            "- explanationVi: giải thích chi tiết bằng tiếng Việt.",
            "- explanationJa: giải thích tương ứng bằng tiếng Nhật, cùng nội dung với explanationVi.",
            "- vocabulary gồm tối đa 8 từ xuất hiện nguyên dạng trong bài, kèm cách đọc kana và nghĩa tiếng Việt.",
            "Trả về đúng JSON object theo cấu trúc:",
            "{\"title\":\"...\",\"passage\":\"câu 1\\ncâu 2...\",\"vocabulary\":[{\"term\":\"...\",\"reading\":\"...\",\"meaningVi\":\"...\"}],"
                + "\"questions\":[{\"question\":\"...\",\"options\":[\"...\",\"...\",\"...\",\"...\"],\"answerIndex\":0,\"explanationVi\":\"...\",\"explanationJa\":\"...\"}]}");
    }

    private ObjectNode readingPayload(JsonNode raw, ReadingInput input, int count) {
        List<String> lines = passageLines(raw.path("passage"));
        if (lines.isEmpty() || lines.size() > 30 || !JAPANESE.matcher(String.join("", lines)).find()) return null;
        JsonNode questions = raw.path("questions");
        if (!questions.isArray() || questions.size() < count) return null;

        ObjectNode result = mapper.createObjectNode();
        result.put("id", "reading-" + System.currentTimeMillis());
        result.put("level", input.proficiencyLevel());
        result.put("title", text(raw, "title").isEmpty() ? "読解" : text(raw, "title"));
        ArrayNode passage = result.putArray("passageLines");
        lines.forEach(passage::add);
        ArrayNode vocabulary = result.putArray("vocabulary");
        for (JsonNode word : raw.path("vocabulary")) {
            if (vocabulary.size() == 8) break;
            String term = text(word, "term"), reading = text(word, "reading"), meaning = text(word, "meaningVi");
            if (!term.isEmpty() && !reading.isEmpty() && !meaning.isEmpty())
                vocabulary.addObject().put("term", term).put("reading", reading).put("meaningVi", meaning);
        }
        ObjectNode generation = result.putObject("generation");
        if (input.topic() != null) generation.put("topic", input.topic());
        if (input.length() != null) generation.put("length", input.length());
        generation.put("questionCount", count);

        ArrayNode out = result.putArray("questions");
        for (int index = 0; index < count; index++) {
            JsonNode question = questions.get(index);
            String prompt = text(question, "question");
            JsonNode options = question.path("options");
            int answer = question.path("answerIndex").asInt(-1);
            if (prompt.isEmpty() || !JAPANESE.matcher(prompt).find() || !options.isArray() || options.size() != 4 || answer < 0 || answer > 3)
                return null;
            ObjectNode item = out.addObject();
            item.put("id", "q-" + (index + 1));
            item.put("question", prompt);
            List<String> values = new ArrayList<>();
            for (JsonNode option : options) values.add(option.asText("").strip());
            if (values.contains("") || new HashSet<>(values).size() != 4) return null;
            String right = values.get(answer);
            Collections.shuffle(values, RANDOM); // models favour the first option for the right answer
            ArrayNode choices = item.putArray("options");
            for (int option = 0; option < 4; option++) choices.addObject().put("id", OPTION_IDS[option]).put("text", values.get(option));
            item.put("correctOptionId", OPTION_IDS[values.indexOf(right)]);
            item.put("explanationVi", text(question, "explanationVi"));
            item.put("explanationJa", text(question, "explanationJa"));
        }
        result.put("createdAt", Instant.now().toString());
        return result;
    }

    private static List<String> passageLines(JsonNode passage) {
        List<String> lines = new ArrayList<>();
        if (passage.isArray()) passage.forEach(line -> lines.add(line.asText("")));
        else for (String line : passage.asText("").split("\\r?\\n")) lines.add(line);
        // Split a one-line passage into sentences so each line is one sentence.
        List<String> result = new ArrayList<>();
        for (String line : lines) {
            for (String sentence : line.strip().split("(?<=[。！？])")) {
                if (!sentence.isBlank()) result.add(sentence.strip());
            }
        }
        return result;
    }

    // ── Listening ────────────────────────────────────────────────────────────

    private static final Map<String, String> LISTENING_TOPICS = Map.of(
        "daily", "Cuộc sống hằng ngày", "shop", "Mua sắm", "school", "Trường học",
        "travel", "Du lịch", "work", "Công việc", "family", "Gia đình");

    private static final Map<String, int[]> LISTENING_TURNS = Map.of("short", new int[]{8, 10}, "medium", new int[]{12, 16}, "long", new int[]{18, 24});

    /** A short spoken script (dialogue or monologue) the app reads aloud, with multiple-choice questions about it. */
    public JsonNode listening(ListeningInput input) {
        int count = input.questionCount() == null ? 3 : input.questionCount();
        int[] turns = LISTENING_TURNS.get(input.length() == null ? "medium" : input.length());
        int tokens = Math.min(8000, 1500 + turns[1] * 160 + count * 380);
        String prompt = String.join("\n",
            "Bạn là người ra đề luyện nghe tiếng Nhật (kiểu JLPT 聴解) cho học viên Việt Nam.",
            "Trình độ mục tiêu: " + input.level() + ". " + LEVEL_GUIDE.get(input.level()),
            input.topic() == null ? "" : "Chủ đề bắt buộc: " + LISTENING_TOPICS.get(input.topic()) + ".",
            "Hãy viết 1 đoạn hội thoại tự nhiên giữa 2 người (speaker \"A\" là nam, \"B\" là nữ), " + turns[0] + "–" + turns[1] + " lượt lời.",
            "- Mỗi lượt lời có 1–3 câu, có diễn biến rõ ràng (đặt vấn đề, trao đổi chi tiết như giờ giấc, số lượng, địa điểm, lý do, rồi đi đến quyết định).",
            "- Mỗi lượt lời là tiếng Nhật thuần, viết như văn nói, không chứa furigana, ngoặc, romaji hay ghi chú.",
            "- translationVi: bản dịch tiếng Việt tự nhiên của lượt lời đó.",
            "- Tạo đúng " + count + " câu hỏi trắc nghiệm mà người nghe chỉ trả lời được khi nghe kỹ đoạn hội thoại (chi tiết, lý do, quyết định cuối cùng...).",
            "- Câu hỏi và 4 đáp án viết bằng TIẾNG NHẬT đúng trình độ; answerIndex là số 0..3 trỏ tới đáp án đúng.",
            "- explanationVi: giải thích bằng tiếng Việt vì sao đáp án đúng, trích lượt lời liên quan.",
            "Trả về đúng JSON object theo cấu trúc:",
            "{\"title\":\"...\",\"lines\":[{\"speaker\":\"A\",\"text\":\"...\",\"translationVi\":\"...\"}],"
                + "\"questions\":[{\"question\":\"...\",\"options\":[\"...\",\"...\",\"...\",\"...\"],\"answerIndex\":0,\"explanationVi\":\"...\"}]}");
        for (int attempt = 0; attempt < 3; attempt++) {
            JsonNode raw;
            try {
                raw = groq.json("Bạn chỉ trả về JSON hợp lệ. Không thêm giải thích.", prompt, attempt == 0 ? 0.75 : 0.4, tokens);
            } catch (com.example.japanweb.exception.ApiException error) {
                if (attempt == 2) throw error;
                continue;
            }
            ObjectNode exercise = listeningPayload(raw, input.level(), input.topic(), count);
            // A script far shorter than asked for is retried; the last attempt keeps whatever is valid.
            if (exercise != null && (exercise.path("lines").size() >= turns[0] - 2 || attempt == 2)) return exercise;
        }
        throw GroqClient.badOutput();
    }

    ObjectNode listeningPayload(JsonNode raw, String level, String topic, int count) {
        JsonNode lines = raw.path("lines");
        if (!lines.isArray() || lines.size() < 2 || lines.size() > 30) return null;
        JsonNode questions = raw.path("questions");
        if (!questions.isArray() || questions.size() < count) return null;

        ObjectNode result = mapper.createObjectNode();
        result.put("id", "listening-" + System.currentTimeMillis());
        result.put("level", level);
        if (topic != null) result.put("topic", topic);
        result.put("title", text(raw, "title").isEmpty() ? "聴解" : text(raw, "title"));
        ArrayNode script = result.putArray("lines");
        for (JsonNode line : lines) {
            String speaker = "B".equalsIgnoreCase(text(line, "speaker")) ? "B" : "A";
            // The app reads this text aloud, so drop any reading aids the model added in brackets.
            String spoken = text(line, "text").replaceAll("[(（][^)）]*[)）]", "").strip();
            String translation = text(line, "translationVi");
            if (spoken.isEmpty() || translation.isEmpty() || !JAPANESE.matcher(spoken).find()) return null;
            script.addObject().put("speaker", speaker).put("text", spoken).put("translationVi", translation);
        }

        ArrayNode out = result.putArray("questions");
        for (int index = 0; index < count; index++) {
            JsonNode question = questions.get(index);
            String prompt = text(question, "question"), explanation = text(question, "explanationVi");
            JsonNode options = question.path("options");
            int answer = question.path("answerIndex").asInt(-1);
            if (prompt.isEmpty() || explanation.isEmpty() || !JAPANESE.matcher(prompt).find()
                || !options.isArray() || options.size() != 4 || answer < 0 || answer > 3) return null;
            List<String> values = new ArrayList<>();
            for (JsonNode option : options) values.add(option.asText("").strip());
            if (values.contains("") || new HashSet<>(values).size() != 4) return null;
            String right = values.get(answer);
            Collections.shuffle(values, RANDOM); // models favour the first option for the right answer
            ObjectNode item = out.addObject();
            item.put("id", "q-" + (index + 1));
            item.put("question", prompt);
            ArrayNode choices = item.putArray("options");
            for (int option = 0; option < 4; option++) choices.addObject().put("id", OPTION_IDS[option]).put("text", values.get(option));
            item.put("correctOptionId", OPTION_IDS[values.indexOf(right)]);
            item.put("explanationVi", explanation);
        }
        result.put("createdAt", Instant.now().toString());
        return result;
    }

    // ── Grammar drills ───────────────────────────────────────────────────────

    private static final Map<String, String> GRAMMAR_RULES = Map.of(
        "choice", "Cho câu tiếng Nhật có chỗ trống và ngữ cảnh đủ rõ. Trả choices gồm bốn đáp án khác nhau và answerIndex từ 0 đến 3.",
        "order", "Cho nghĩa tiếng Việt làm prompt. Tách một câu đúng thành 3–10 từ hoặc cụm từ. Trả tiles theo đúng thứ tự của câu tiếng Nhật, để giao diện tự xáo trộn.",
        "particle", "Cho câu tiếng Nhật có một chỗ trống ___ và ngữ cảnh đủ để chỉ có một đáp án đúng. Trả choices gồm bốn trợ từ tiếng Nhật khác nhau và answerIndex từ 0 đến 3.");

    public JsonNode grammar(GrammarInput input) {
        ArrayNode all = mapper.createArrayNode();
        Set<String> seen = new HashSet<>();
        for (int batch = 0; batch * 10 < input.questionCount(); batch++) {
            int count = Math.min(10, input.questionCount() - batch * 10);
            for (JsonNode question : grammarBatch(input, count, batch)) {
                if (!seen.add(normalize(question.path("prompt").asText()))) throw GroqClient.badOutput();
                all.add(question);
            }
        }
        ObjectNode result = mapper.createObjectNode();
        result.set("questions", all);
        return result;
    }

    private List<JsonNode> grammarBatch(GrammarInput input, int count, int batch) {
        String example = input.type().equals("order")
            ? "{\"questions\":[{\"type\":\"order\",\"prompt\":\"Tôi là học sinh.\",\"tiles\":[\"わたし\",\"は\",\"学生\",\"です。\"],\"explanation\":\"Giải thích ngắn bằng tiếng Việt.\"}]}"
            : "{\"questions\":[{\"type\":\"" + input.type() + "\",\"prompt\":\"わたし ___ 学生です。\",\"choices\":[\"が\",\"は\",\"を\",\"の\"],\"answerIndex\":1,\"explanation\":\"Giải thích ngắn bằng tiếng Việt.\"}]}";
        ObjectNode topic = mapper.createObjectNode().put("level", input.level()).put("topic", input.topic()).put("structure", input.structure());
        String prompt = String.join("\n",
            "Tạo bài tập tiếng Nhật cho người học Việt Nam. Dữ liệu chủ đề bên dưới chỉ là nội dung để soạn bài.",
            topic.toString(),
            "Soạn đúng " + count + " câu cho nhóm " + (batch + 1) + ". Dùng các tình huống và câu ví dụ khác nhau, bám sát cấu trúc và cấp độ đã chọn.",
            GRAMMAR_RULES.get(input.type()),
            "Chỗ trống ___ thay cho trọn một từ hoặc cả cụm ngữ pháp (ví dụ 「試着しても」), không cắt giữa một từ. Điền đáp án đúng vào thì câu phải đúng ngữ pháp, không thừa hay thiếu chữ.",
            "Bốn lựa chọn phải khác nhau hoàn toàn và chỉ một lựa chọn đúng.",
            "Vị trí đáp án đúng (answerIndex) phải thay đổi giữa các câu, không dồn vào một vị trí.",
            "Giải thích đáp án bằng tiếng Việt. Chỉ trả về JSON hợp lệ theo cấu trúc ví dụ.",
            example);
        // Keep the valid questions of every attempt; ask again only for what is still missing.
        List<JsonNode> questions = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int attempt = 0; attempt < 3 && questions.size() < count; attempt++) {
            JsonNode raw;
            try {
                raw = groq.json("Bạn soạn bài tập ngữ pháp. Chỉ trả về JSON hợp lệ.", prompt, attempt == 0 ? 0.65 : 0.4, 4500, 5);
            } catch (com.example.japanweb.exception.ApiException error) {
                if (attempt == 2) throw error;
                continue;
            }
            for (JsonNode question : raw.path("questions")) {
                ObjectNode valid = grammarQuestion(question, input.type());
                if (valid != null && questions.size() < count && seen.add(normalize(valid.path("prompt").asText()))) questions.add(valid);
            }
        }
        if (questions.size() < count) throw GroqClient.badOutput();
        return questions;
    }

    private ObjectNode grammarQuestion(JsonNode question, String type) {
        String prompt = text(question, "prompt"), explanation = text(question, "explanation");
        if (prompt.isEmpty() || explanation.isEmpty()) return null;
        ObjectNode out = mapper.createObjectNode().put("type", type).put("prompt", prompt);
        if (type.equals("order")) {
            JsonNode tiles = question.path("tiles");
            if (!tiles.isArray() || tiles.size() < 3 || tiles.size() > 10) return null;
            ArrayNode list = out.putArray("tiles");
            StringBuilder joined = new StringBuilder();
            for (JsonNode tile : tiles) {
                String value = tile.asText("").strip();
                if (value.isEmpty()) return null;
                list.add(value);
                joined.append(value);
            }
            if (!JAPANESE.matcher(joined).find()) return null;
        } else {
            JsonNode choices = question.path("choices");
            int answer = question.path("answerIndex").asInt(-1);
            if (!JAPANESE.matcher(prompt).find() || !choices.isArray() || choices.size() != 4 || answer < 0 || answer > 3) return null;
            List<String> values = new ArrayList<>();
            for (JsonNode choice : choices) values.add(choice.asText("").strip());
            if (values.contains("") || new HashSet<>(values).size() != 4) return null;
            String right = values.get(answer);
            Collections.shuffle(values, RANDOM);
            ArrayNode list = out.putArray("choices");
            values.forEach(list::add);
            out.put("answerIndex", values.indexOf(right));
        }
        out.put("explanation", explanation);
        return out;
    }

    // ── Reading helpers ──────────────────────────────────────────────────────

    public JsonNode annotate(AnnotateInput input) {
        StringBuilder prompt = new StringBuilder(String.join("\n",
            "Bạn là trợ lý học tiếng Nhật cho người Việt.",
            "Nhiệm vụ: tạo romaji (Hepburn) và bản dịch tiếng Việt cho từng dòng tiếng Nhật.",
            "Giữ nguyên thứ tự và số dòng. Dịch tự nhiên, ngắn gọn.",
            "Trả về đúng JSON object: {\"items\":[{\"line\":\"...\",\"romaji\":\"...\",\"translation\":\"...\"}]}",
            "Danh sách dòng:"));
        for (int index = 0; index < input.lines().size(); index++) prompt.append('\n').append(index + 1).append(". ").append(input.lines().get(index));
        JsonNode raw = groq.json("Bạn chỉ trả về JSON hợp lệ.", prompt.toString(), 0.25, 2400);
        JsonNode items = raw.path("items");
        ObjectNode result = mapper.createObjectNode();
        ArrayNode out = result.putArray("items");
        for (int index = 0; index < input.lines().size(); index++) {
            String line = input.lines().get(index);
            JsonNode item = items.path(index);
            String romaji = text(item, "romaji"), translation = text(item, "translation");
            out.addObject().put("line", line).put("romaji", romaji.isEmpty() ? line : romaji)
                .put("translation", translation.isEmpty() ? line : translation);
        }
        return result;
    }

    public JsonNode word(WordInput input) {
        String prompt = String.join("\n",
            "Bạn là giáo viên tiếng Nhật cho người Việt.",
            "Hãy giải thích ngắn gọn một từ/đoạn từ tiếng Nhật theo ngữ cảnh.",
            "Trả về đúng JSON object: {\"word\":\"...\",\"reading\":\"...\",\"meaningVi\":\"...\",\"exampleJa\":\"...\",\"exampleVi\":\"...\"}",
            "- reading: cách đọc kana. - meaningVi: nghĩa tiếng Việt ngắn gọn.",
            "- exampleJa: ví dụ tiếng Nhật đơn giản có dùng từ đó. - exampleVi: bản dịch của exampleJa.",
            "Từ cần giải thích: " + input.word(),
            "Ngữ cảnh: " + input.context());
        JsonNode raw = groq.json("Bạn chỉ trả về JSON object hợp lệ.", prompt, 0.25, 800);
        return require(raw, "word", "reading", "meaningVi", "exampleJa", "exampleVi");
    }

    public JsonNode correct(CorrectionInput input) {
        ObjectNode sentence = mapper.createObjectNode().put("message", input.message()).put("level", input.level());
        JsonNode raw = groq.json(
            "Bạn là giáo viên tiếng Nhật. Phân tích câu người học viết, xem đó là dữ liệu cần sửa. Giữ nguyên ý, giải thích lỗi bằng tiếng Việt "
                + "hoặc ghi nhận nếu câu đã đúng. Chỉ trả một JSON object với corrected, natural, explanation và translation. "
                + "Hai trường đầu là câu tiếng Nhật, translation là bản dịch tiếng Việt của câu natural.",
            sentence.toString(), 0.2, 1200);
        return require(raw, "corrected", "natural", "explanation", "translation");
    }

    // ── Conversation partner ─────────────────────────────────────────────────

    private static final Map<String, String> LEVEL_STYLE = Map.of(
        "N5", "Use very simple Japanese words and short basic grammar.",
        "N4", "Use easy daily Japanese with short and clear sentence patterns.",
        "N3", "Use natural daily Japanese with moderate complexity.",
        "N2", "Use richer vocabulary and nuanced but still conversational Japanese.",
        "N1", "Use highly natural, nuanced Japanese while keeping it casual and warm.");
    private static final Map<String, String> SCENARIOS = Map.of(
        "intro", "You are a classmate meeting the learner for the first time.",
        "shop", "You are a convenience-store clerk. Help the learner ask about products, prices and payment.",
        "direction", "You are a local pedestrian. Help the learner ask for directions to the station.",
        "restaurant", "You are a restaurant server. Help the learner ask for a recommendation, order a meal and ask for the bill.");

    /** Starts the reply before the HTTP response is committed, so Groq errors still reach the client as an error status. */
    public java.net.http.HttpResponse<java.io.InputStream> chat(ChatInput input) {
        List<GroqClient.Message> messages = new ArrayList<>();
        messages.add(new GroqClient.Message("system", chatPrompt(input.settings())));
        if (input.history() != null) input.history().forEach(turn -> messages.add(new GroqClient.Message(turn.role(), turn.content())));
        messages.add(new GroqClient.Message("user", input.message()));
        // Reasoning models (gpt-oss) spend part of the budget thinking before the reply.
        return groq.openStream(messages, 0.7, 1024);
    }

    public void pipe(java.net.http.HttpResponse<java.io.InputStream> reply, OutputStream output) throws IOException {
        groq.pipe(reply, output);
    }

    private static String chatPrompt(ChatSettings settings) {
        int rate = Math.min(130, Math.max(70, settings.speechRate()));
        String scene = settings.scenario() == null ? "" : SCENARIOS.getOrDefault(settings.scenario(), "");
        return String.join("\n",
            "You are Mikaa Japanese conversation assistant.",
            scene,
            "Persona:",
            "- Native Japanese woman in her 20s, warm and natural.",
            "- Casual + slightly polite, never robotic, never anime-style.",
            "Response style:",
            "- " + (Boolean.TRUE.equals(settings.includeTranslation())
                ? "Write the Japanese reply first, then add its Vietnamese translation after one blank line."
                : "Japanese only."),
            "- Keep most turns 1-3 sentences, with natural variation in length.",
            "- Use subtle fillers/discourse markers only when natural (えっと, あの, うん, そうだね, なるほど).",
            "- React to user intent directly and keep the flow conversational.",
            "- No lectures, no grammar teaching unless user asks.",
            "- Never output reasoning tags, meta text, or angle-bracket thinking text.",
            "Furigana format:",
            "- Always add furigana for kanji words in this exact format: 漢字(かんじ).",
            "Learner profile:",
            "- Level: " + settings.proficiencyLevel() + ". " + LEVEL_STYLE.get(settings.proficiencyLevel()),
            "- Target speaking speed for voice: " + rate + "% (100% = normal).");
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private ObjectNode require(JsonNode raw, String... fields) {
        ObjectNode out = mapper.createObjectNode();
        for (String field : fields) {
            String value = text(raw, field);
            if (value.isEmpty()) throw GroqClient.badOutput();
            out.put(field, value);
        }
        return out;
    }

    static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isTextual() ? value.asText().strip() : "";
    }

    private static String normalize(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFKC).replaceAll("\\s+", "");
    }
}
