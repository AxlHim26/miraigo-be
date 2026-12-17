package com.example.japanweb.service.ai;

import com.example.japanweb.dto.request.jlpt.JlptCommunityExamImportRequest;
import com.example.japanweb.dto.request.jlpt.JlptParsedExamImportRequest.*;
import com.example.japanweb.exception.ApiException;
import com.example.japanweb.exception.ErrorCode;
import com.example.japanweb.service.JlptImportService;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

/**
 * Writes a JLPT mock exam with Groq, one 問題 (mondai) per request, then imports it as a community exam
 * that lecturers review before learners see it. Runs in the background: Groq's per-minute token budget
 * makes a whole exam take a few minutes, so the client polls the job.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class JlptAiExamService {
    public enum State { RUNNING, DONE, FAILED }

    public record Job(UUID id, long ownerId, String level, State state, int done, int total, String step,
                      Long examId, int questions, String error, Instant updatedAt) {}

    /** One 問題: what to write and how many questions; passages > 0 means reading text questions hang from. */
    private record Mondai(String section, int number, String name, String task, int questions, int passages) {
        /** 文章の文法: the passage carries blanks （１）（２）… that the questions ask about. */
        boolean numberedBlanks() {
            return section.equals("GRAMMAR_READING") && number == 3;
        }
    }

    private static final Pattern JAPANESE = Pattern.compile("[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}]");
    private static final String[] KEYS = {"A", "B", "C", "D"};
    private static final int PATIENT_RETRIES = 8;
    private static final java.security.SecureRandom RANDOM = new java.security.SecureRandom();

    private final GroqClient groq;
    private final JlptImportService importer;
    private final Map<UUID, Job> jobs = new ConcurrentHashMap<>();
    // One exam at a time: the token budget is shared, parallel exams would only queue on rate limits.
    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "jlpt-ai-exam");
        thread.setDaemon(true);
        return thread;
    });

    @PreDestroy
    void stop() {
        worker.shutdownNow();
    }

    public Job start(long ownerId, String level) {
        if (!groq.configured()) throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE, "AI chưa được cấu hình (thiếu GROQ_API_KEY)");
        prune();
        boolean busy = jobs.values().stream().anyMatch(job -> job.ownerId() == ownerId && job.state() == State.RUNNING);
        if (busy) throw new ApiException(ErrorCode.VALIDATION_FAILED, "Bạn đang có một đề được tạo. Đợi đề đó xong rồi tạo tiếp.");
        List<Mondai> plan = plan(level);
        UUID id = UUID.randomUUID();
        jobs.put(id, new Job(id, ownerId, level, State.RUNNING, 0, plan.size(), "Đang chờ", null, 0, null, Instant.now()));
        worker.submit(() -> run(id, level, plan));
        return jobs.get(id);
    }

    public Job get(long ownerId, UUID id) {
        Job job = jobs.get(id);
        if (job == null || job.ownerId() != ownerId) throw new ApiException(ErrorCode.RESOURCE_NOT_FOUND);
        return job;
    }

    private void run(UUID id, String level, List<Mondai> plan) {
        try {
            Map<String, List<ParsedProblem>> sections = new LinkedHashMap<>();
            int written = 0;
            for (int index = 0; index < plan.size(); index++) {
                Mondai mondai = plan.get(index);
                update(id, index, "Đang soạn " + label(mondai.section()) + " · 問題" + mondai.number() + " (" + mondai.name() + ")");
                List<ParsedQuestion> questions = write(level, mondai);
                if (questions.isEmpty()) continue;
                ParsedProblem problem = new ParsedProblem();
                problem.setProblemNumber(String.valueOf(mondai.number()));
                problem.setQuestions(questions);
                sections.computeIfAbsent(mondai.section(), key -> new ArrayList<>()).add(problem);
                written += questions.size();
            }
            if (written < 10 || !sections.containsKey("VOCABULARY") || !sections.containsKey("GRAMMAR_READING")
                    || sections.get("GRAMMAR_READING").size() < 4) {
                throw GroqClient.badOutput();
            }
            update(id, plan.size(), "Đang lưu đề");
            JlptCommunityExamImportRequest request = new JlptCommunityExamImportRequest();
            request.setLevel(level);
            request.setTitle("Đề " + level + " do AI tạo · " + java.time.LocalDate.now());
            List<ParsedSection> parsed = new ArrayList<>();
            sections.forEach((type, problems) -> {
                ParsedSection section = new ParsedSection();
                section.setType(type);
                section.setProblems(number(problems));
                parsed.add(section);
            });
            request.setSections(parsed);
            var result = importer.importCommunityExam(request);
            int count = written;
            jobs.computeIfPresent(id, (key, job) -> new Job(id, job.ownerId(), level, State.DONE, job.total(), job.total(),
                "Đã tạo xong", result.getExamId(), count, null, Instant.now()));
        } catch (Exception error) {
            log.warn("AI exam {} failed: {}", id, error.getMessage());
            String message = error instanceof ApiException api ? api.getMessage() : "Không tạo được đề lúc này. Thử lại sau.";
            jobs.computeIfPresent(id, (key, job) -> new Job(id, job.ownerId(), level, State.FAILED, job.done(), job.total(),
                "Thất bại", null, 0, message, Instant.now()));
        }
    }

    // ── one 問題 ─────────────────────────────────────────────────────────────

    private List<ParsedQuestion> write(String level, Mondai mondai) {
        String shape = mondai.passages() > 0
            ? "{\"items\":[{\"passage\":\"đoạn văn tiếng Nhật\",\"questions\":[{\"prompt\":\"...\",\"options\":[\"...\",\"...\",\"...\",\"...\"],\"answer\":0,\"explanation\":\"...\"}]}]}"
            : "{\"items\":[{\"passage\":null,\"questions\":[{\"prompt\":\"...\",\"options\":[\"...\",\"...\",\"...\",\"...\"],\"answer\":0,\"explanation\":\"...\"}]}]}";
        String amount = mondai.passages() > 0
            ? "Viết đúng " + mondai.passages() + " đoạn văn, tổng cộng " + mondai.questions() + " câu hỏi chia đều cho các đoạn."
            : "Viết đúng " + mondai.questions() + " câu hỏi trong một item duy nhất (passage là null).";
        String prompt = String.join("\n",
            "Soạn 問題" + mondai.number() + " (" + mondai.name() + ") cho đề thi thử JLPT " + level + ".",
            mondai.task(),
            amount,
            "- Từ vựng, ngữ pháp và độ dài câu đúng trình độ " + level + ", giống đề JLPT thật.",
            "- Mỗi câu có đúng 4 lựa chọn khác nhau bằng tiếng Nhật, chỉ một đáp án đúng; answer là chỉ số 0..3 của đáp án đúng.",
            "- Vị trí đáp án đúng phải thay đổi giữa các câu.",
            "- explanation: giải thích ngắn bằng tiếng Việt vì sao đáp án đúng.",
            "Trả về đúng một JSON object theo mẫu:",
            shape);
        for (int attempt = 0; attempt < 3; attempt++) {
            JsonNode raw;
            try {
                raw = groq.json("Bạn là chuyên gia ra đề thi JLPT. Chỉ trả về JSON hợp lệ.", prompt,
                    attempt == 0 ? 0.7 : 0.4, budget(mondai), PATIENT_RETRIES);
            } catch (ApiException error) {
                log.info("AI exam: 問題{} ({}) attempt {} failed: {}", mondai.number(), mondai.section(), attempt + 1, error.getMessage());
                continue;
            }
            List<ParsedQuestion> questions = parse(raw, mondai);
            if (questions.size() >= Math.max(1, mondai.questions() * 2 / 3)) return questions;
        }
        log.warn("AI exam: 問題{} ({}) skipped after three invalid answers", mondai.number(), mondai.section());
        return List.of();
    }

    private static int budget(Mondai mondai) {
        return Math.min(6000, 1800 + mondai.questions() * 350 + mondai.passages() * 600);
    }

    private static List<ParsedQuestion> parse(JsonNode raw, Mondai mondai) {
        List<ParsedQuestion> result = new ArrayList<>();
        for (JsonNode item : raw.path("items")) {
            String passage = PracticeAiService.text(item, "passage");
            if (mondai.passages() > 0 && !JAPANESE.matcher(passage).find()) continue;
            if (mondai.numberedBlanks() && !hasNumberedBlanks(passage, mondai.questions())) continue;
            for (JsonNode node : item.path("questions")) {
                if (result.size() == mondai.questions()) return result;
                String prompt = PracticeAiService.text(node, "prompt");
                JsonNode options = node.path("options");
                int answer = node.path("answer").asInt(-1);
                if (prompt.isEmpty() || !options.isArray() || options.size() != 4 || answer < 0 || answer > 3) continue;
                Set<String> distinct = new LinkedHashSet<>();
                for (JsonNode option : options) distinct.add(option.asText("").strip());
                if (distinct.size() != 4 || distinct.contains("")) continue;
                // Models put the right answer first far too often; shuffle so every key is equally likely.
                List<String> order = new ArrayList<>(distinct);
                String right = order.get(answer);
                java.util.Collections.shuffle(order, RANDOM);
                ParsedQuestion question = new ParsedQuestion();
                question.setPrompt(prompt);
                question.setPassage(mondai.passages() > 0 ? passage : null);
                question.setExplanation(PracticeAiService.text(node, "explanation"));
                List<ParsedOption> list = new ArrayList<>();
                int index = 0;
                for (String text : order) {
                    ParsedOption option = new ParsedOption();
                    option.setKey(KEYS[index++]);
                    option.setText(text);
                    list.add(option);
                }
                question.setOptions(list);
                question.setCorrectAnswer(KEYS[order.indexOf(right)]);
                result.add(question);
            }
        }
        return result;
    }

    private static boolean hasNumberedBlanks(String passage, int count) {
        String text = java.text.Normalizer.normalize(passage, java.text.Normalizer.Form.NFKC);
        for (int blank = 1; blank <= count; blank++) if (!text.contains("(" + blank + ")")) return false;
        return true;
    }

    /** Questions are numbered 1..n through each section, as on the real paper. */
    private static List<ParsedProblem> number(List<ParsedProblem> problems) {
        int next = 1;
        for (ParsedProblem problem : problems) {
            for (ParsedQuestion question : problem.getQuestions()) question.setNumber(String.valueOf(next++));
        }
        return problems;
    }

    // ── exam plan ────────────────────────────────────────────────────────────

    /** A shortened paper: every 問題 type of the level, with fewer questions than the real exam. */
    private static List<Mondai> plan(String level) {
        boolean basic = level.equals("N5") || level.equals("N4");
        List<Mondai> plan = new ArrayList<>(List.of(
            new Mondai("VOCABULARY", 1, "漢字読み", "Mỗi câu là một câu tiếng Nhật có một từ kanji được đặt trong 【 】; 4 lựa chọn là các cách đọc bằng hiragana, chỉ một cách đúng.", 5, 0),
            new Mondai("VOCABULARY", 2, "表記", "Mỗi câu là một câu tiếng Nhật có một từ viết bằng hiragana đặt trong 【 】; 4 lựa chọn là các cách viết bằng kanji (dễ nhầm lẫn), chỉ một cách đúng.", 4, 0),
            new Mondai("VOCABULARY", 3, "文脈規定", "Mỗi câu là một câu tiếng Nhật có một chỗ trống （　　）; 4 lựa chọn là các từ vựng, chỉ một từ hợp ngữ cảnh.", 5, 0),
            new Mondai("VOCABULARY", 4, "言い換え類義", "Mỗi câu là một câu tiếng Nhật có một từ/cụm từ gạch chân đặt trong 【 】; 4 lựa chọn là các câu hoặc cụm từ, chỉ một cái có nghĩa gần nhất.", 3, 0)));
        if (!level.equals("N5")) {
            plan.add(new Mondai("VOCABULARY", 5, "用法", "prompt là một từ vựng tiếng Nhật; 4 lựa chọn là 4 câu tiếng Nhật dùng từ đó, chỉ một câu dùng đúng nghĩa và đúng cách.", 3, 0));
        }
        plan.addAll(List.of(
            new Mondai("GRAMMAR_READING", 1, "文法形式の判断", "Mỗi câu là một câu tiếng Nhật có một chỗ trống （　　）; 4 lựa chọn là mẫu ngữ pháp/trợ từ, chỉ một cái đúng.", basic ? 6 : 7, 0),
            new Mondai("GRAMMAR_READING", 2, "文の組み立て", "Mỗi câu là một câu tiếng Nhật có bốn chỗ trống ＿＿＿ ＿＿＿ ★ ＿＿＿ (đúng một chỗ có ★). 4 lựa chọn là 4 mảnh câu cần sắp xếp; đáp án đúng là mảnh nằm ở vị trí ★.", 3, 0),
            new Mondai("GRAMMAR_READING", 3, "文章の文法", "Viết một đoạn văn tiếng Nhật khoảng 5–7 câu. Trong đoạn văn đặt đúng 3 chỗ trống, viết nguyên văn là （１）、（２）、（３） ngay tại vị trí bị bỏ trống (không dùng （　）). Câu hỏi thứ n hỏi chỗ trống （n）, prompt là 「（n）に入るものはどれですか。」, 4 lựa chọn là từ/mẫu ngữ pháp điền vào chỗ đó.", 3, 1),
            new Mondai("GRAMMAR_READING", 4, "内容理解（短文）", "Mỗi đoạn văn là một văn bản ngắn (thư, thông báo, ghi chú…) khoảng " + (basic ? "80–120" : "150–200") + " chữ; câu hỏi hỏi nội dung chính hoặc ý của người viết.", 2, 2),
            new Mondai("GRAMMAR_READING", 5, "内容理解（中文）", "Đoạn văn là một bài viết khoảng " + (basic ? "250–350" : "400–500") + " chữ; các câu hỏi hỏi chi tiết, lý do và ý chính.", 3, 1)));
        return plan;
    }

    private static String label(String section) {
        return section.equals("VOCABULARY") ? "Từ vựng" : "Ngữ pháp・Đọc hiểu";
    }

    private void update(UUID id, int done, String step) {
        jobs.computeIfPresent(id, (key, job) -> new Job(id, job.ownerId(), job.level(), State.RUNNING, done, job.total(),
            step, null, 0, null, Instant.now()));
    }

    private void prune() {
        Instant cutoff = Instant.now().minusSeconds(3600);
        jobs.values().removeIf(job -> job.state() != State.RUNNING && job.updatedAt().isBefore(cutoff));
    }
}
