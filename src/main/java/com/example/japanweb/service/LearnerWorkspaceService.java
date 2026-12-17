package com.example.japanweb.service;

import com.example.japanweb.dto.request.learning.WorkspaceRequests.*;
import com.example.japanweb.dto.request.learning.WorkspaceRequests.Thread;
import com.example.japanweb.entity.User;
import com.example.japanweb.exception.ApiException;
import com.example.japanweb.exception.ErrorCode;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional
public class LearnerWorkspaceService {
    private final JdbcTemplate db;
    private final ObjectMapper mapper;
    private static final String ATTEMPTS = """
        SELECT a.*,count(ans.question_key) AS question_count,
        count(ans.question_key) FILTER (WHERE ans.is_correct) AS correct_count
        FROM practice_attempts a LEFT JOIN practice_answers ans ON ans.attempt_id=a.id
        """;

    private static ApiException invalid(String message) { return new ApiException(ErrorCode.VALIDATION_FAILED, message); }
    private static ApiException missing() { return new ApiException(ErrorCode.RESOURCE_NOT_FOUND); }
    private String json(Object value) {
        try {
            String text = mapper.writeValueAsString(value);
            if (text.length() > 200000) throw invalid("Content exceeds 200000 characters");
            return text;
        } catch (JsonProcessingException e) { throw invalid("Invalid JSON content"); }
    }
    private List<Map<String,Object>> rows(String sql, Object... args) {
        return db.query(sql, (rs, index) -> {
            var row = new LinkedHashMap<String,Object>();
            for (int col = 1; col <= rs.getMetaData().getColumnCount(); col++) {
                Object value = rs.getObject(col);
                String type = rs.getMetaData().getColumnTypeName(col);
                if (value != null && (type.equals("jsonb") || type.equals("json"))) {
                    try { value = mapper.readTree(value.toString()); }
                    catch (JsonProcessingException e) { throw new IllegalStateException(e); }
                } else if (value instanceof java.sql.Array array) value = Arrays.stream((Object[]) array.getArray()).map(v -> v instanceof Short n ? n.intValue() : v).toList();
                else if (value instanceof java.sql.Timestamp time) value = time.toInstant();
                else if (value instanceof java.sql.Date date) value = date.toLocalDate();
                row.put(rs.getMetaData().getColumnLabel(col), value);
            }
            return row;
        }, args);
    }
    private Map<String,Object> one(String sql, Object... args) {
        var result = rows(sql, args);
        if (result.isEmpty()) throw missing();
        return result.getFirst();
    }
    private void resource(Long user, UUID id) {
        one("SELECT id FROM learning_resources WHERE id=? AND (owner_id IS NULL OR owner_id=?) FOR SHARE", id, user);
    }
    private void thread(Long user, UUID id) {
        one("SELECT id FROM ai_threads WHERE id=? AND user_id=? FOR UPDATE", id, user);
    }
    private void playlist(Long user, UUID id) {
        one("SELECT id FROM learning_playlists WHERE id=? AND user_id=? FOR UPDATE", id, user);
    }
    public Map<String,Object> profile(Long user) {
        return one("""
            SELECT (p.user_id IS NOT NULL) AS initialized, coalesce(p.full_name,'') AS "name", coalesce(p.display_name,'') AS "displayName",
            p.birth_date AS "birthDate", coalesce(p.gender,'Không công khai') AS "gender", coalesce(u.avatar_url,'') AS "avatar",
            coalesce(s.current_level,'N5') AS "currentLevel", coalesce(s.target_level,'N3') AS "goal",
            coalesce(s.daily_minutes,30) AS "minutes", coalesce(s.streak_goal,7) AS "streakGoal",
            coalesce(s.theme,'Theo hệ thống') AS "theme", coalesce(s.reminder_enabled,false) AS "reminderEnabled",
            coalesce(to_char(s.reminder_time,'HH24:MI'),'20:00') AS "reminderTime",
            coalesce(s.reminder_days,ARRAY[1,2,3,4,5,6,7]::smallint[]) AS "reminderDays",
            coalesce(s.time_zone,'Asia/Ho_Chi_Minh') AS "timeZone"
            FROM users u LEFT JOIN learner_profiles p ON p.user_id=u.id
            LEFT JOIN learner_preferences s ON s.user_id=u.id WHERE u.id=?
            """, user);
    }
    public Map<String,Object> profile(Long user, Profile p) {
        try { ZoneId.of(p.timeZone()); } catch (DateTimeException e) { throw invalid("Invalid time zone"); }
        if (new HashSet<>(p.reminderDays()).size() != p.reminderDays().size()) throw invalid("Repeated reminder day");
        db.update("""
            INSERT INTO learner_profiles(user_id,full_name,display_name,birth_date,gender) VALUES (?,?,?,?,?)
            ON CONFLICT(user_id) DO UPDATE SET full_name=excluded.full_name,display_name=excluded.display_name,
            birth_date=excluded.birth_date,gender=excluded.gender,updated_at=CURRENT_TIMESTAMP
            """, user,p.name(),p.displayName(),p.birthDate(),p.gender());
        db.update("UPDATE users SET avatar_url=? WHERE id=?",p.avatar(),user);
        String days = "{" + String.join(",",p.reminderDays().stream().map(String::valueOf).toList()) + "}";
        db.update("""
            INSERT INTO learner_preferences(user_id,current_level,target_level,daily_minutes,streak_goal,theme,
            reminder_enabled,reminder_time,reminder_days,time_zone) VALUES (?,?,?,?,?,?,?,?::time,?::smallint[],?)
            ON CONFLICT(user_id) DO UPDATE SET current_level=excluded.current_level,target_level=excluded.target_level,
            daily_minutes=excluded.daily_minutes,streak_goal=excluded.streak_goal,theme=excluded.theme,
            reminder_enabled=excluded.reminder_enabled,reminder_time=excluded.reminder_time,reminder_days=excluded.reminder_days,
            time_zone=excluded.time_zone,updated_at=CURRENT_TIMESTAMP
            """,user,p.currentLevel(),p.goal(),p.minutes(),p.streakGoal(),p.theme(),p.reminderEnabled(),p.reminderTime(),days,p.timeZone());
        return profile(user);
    }
    public List<Map<String,Object>> resources(Long user, String skill, int limit, int offset) {
        return rows("""
            SELECT id,source,resource_key,skill,title,level,course_lesson_id,owner_id,content FROM learning_resources
            WHERE (owner_id IS NULL OR owner_id=?) AND (?::text IS NULL OR skill=?) ORDER BY created_at DESC,id LIMIT ? OFFSET ?
            """, user,skill,skill,limit,offset);
    }
    public Map<String,Object> createResource(User user, Resource r) {
        boolean shared = Set.of("COURSE","PACKAGED").contains(r.source());
        if (shared && user.getRole()!=User.Role.ADMIN) throw new ApiException(ErrorCode.AUTH_ACCESS_DENIED);
        if ("COURSE".equals(r.source()) != (r.courseLessonId()!=null)) throw invalid("Course source requires a lesson ID");
        if (r.courseLessonId()!=null) one("SELECT id FROM course_lessons WHERE id=?", r.courseLessonId());
        UUID id = UUID.randomUUID();
        Long owner = shared ? null : user.getId();
        db.query("SELECT pg_advisory_xact_lock(hashtextextended(?,0))", rs -> {},
            r.source()+":"+owner+":"+r.key());
        var existing = rows("SELECT id FROM learning_resources WHERE source=? AND resource_key=? AND owner_id IS NOT DISTINCT FROM ?::bigint",
            r.source(),r.key(),owner);
        if (!existing.isEmpty()) {
            id = (UUID)existing.getFirst().get("id");
            one("SELECT id FROM learning_resources WHERE id=? FOR UPDATE",id);
            boolean changed = Boolean.TRUE.equals(db.queryForObject(
                "SELECT content<>?::jsonb FROM learning_resources WHERE id=?",Boolean.class,json(r.content()),id));
            if (changed && Boolean.TRUE.equals(db.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM practice_attempts WHERE resource_id=?)",Boolean.class,id))) {
                throw invalid("Existing attempts reference this content. Register a new version key instead.");
            }
        }
        db.update("""
            INSERT INTO learning_resources(id,owner_id,source,resource_key,skill,title,level,course_lesson_id,content)
            VALUES (?,?,?,?,?,?,?,?,?::jsonb) ON CONFLICT(id) DO UPDATE SET title=excluded.title,content=excluded.content,
            level=excluded.level,updated_at=CURRENT_TIMESTAMP
            """,id,owner,r.source(),r.key(),r.skill(),r.title(),r.level(),r.courseLessonId(),json(r.content()));
        return one("SELECT * FROM learning_resources WHERE id=?",id);
    }
    public List<Map<String,Object>> progress(Long user) {
        return rows("SELECT * FROM learner_resource_progress WHERE user_id=? ORDER BY updated_at DESC LIMIT 2000",user);
    }
    public Map<String,Object> progress(Long user, UUID id, Progress p) {
        resource(user,id);
        if (!Double.isFinite(p.positionSeconds()) || (p.durationSeconds()!=null &&
            (!Double.isFinite(p.durationSeconds()) || p.positionSeconds()>p.durationSeconds()))) throw invalid("Invalid media position");
        db.update("""
            INSERT INTO learner_resource_progress(user_id,resource_id,status,position_seconds,duration_seconds,next_review_at,completed_at)
            VALUES (?,?,?,?,?,?,?) ON CONFLICT(user_id,resource_id) DO UPDATE SET status=excluded.status,
            position_seconds=excluded.position_seconds,duration_seconds=excluded.duration_seconds,next_review_at=excluded.next_review_at,
            completed_at=CASE WHEN excluded.status='STARTED' THEN NULL ELSE coalesce(learner_resource_progress.completed_at,excluded.completed_at) END,updated_at=CURRENT_TIMESTAMP
            """,user,id,p.status(),p.positionSeconds(),p.durationSeconds(),p.nextReviewAt()==null?null:java.sql.Timestamp.from(p.nextReviewAt()),
            p.status().equals("STARTED")?null:java.sql.Timestamp.from(Instant.now()));
        return one("SELECT * FROM learner_resource_progress WHERE user_id=? AND resource_id=?",user,id);
    }
    public List<Map<String,Object>> wordMarks(Long user) {
        return rows("""
            SELECT m.set_id,m.word_id FROM vocabulary_word_marks m JOIN vocabulary_sets s ON s.id=m.set_id
            WHERE m.user_id=? AND m.known AND (s.community OR s.owner_id=?) ORDER BY m.set_id,m.word_id
            """,user,user);
    }
    public void wordMark(Long user,String set,String word,boolean known) {
        one("""
            SELECT w.word_id FROM vocabulary_set_words w JOIN vocabulary_sets s ON s.id=w.set_id
            WHERE w.set_id=? AND w.word_id=? AND (s.community OR s.owner_id=?)
            """,set,word,user);
        db.update("""
            INSERT INTO vocabulary_word_marks(user_id,set_id,word_id,known) VALUES (?,?,?,?)
            ON CONFLICT(user_id,set_id,word_id) DO UPDATE SET known=excluded.known,updated_at=CURRENT_TIMESTAMP
            """,user,set,word,known);
    }
    public List<Map<String,Object>> bookmarks(Long user) {
        return rows("SELECT r.* FROM learner_bookmarks b JOIN learning_resources r ON r.id=b.resource_id WHERE b.user_id=? ORDER BY b.created_at DESC LIMIT 2000",user);
    }
    public void bookmark(Long user, UUID id, boolean value) {
        resource(user,id);
        if (value) db.update("INSERT INTO learner_bookmarks(user_id,resource_id) VALUES (?,?) ON CONFLICT DO NOTHING",user,id);
        else db.update("DELETE FROM learner_bookmarks WHERE user_id=? AND resource_id=?",user,id);
    }
    public void session(Long user, UUID id, Session s) {
        if (s.resourceId()!=null) resource(user,s.resourceId());
        long elapsed = Duration.between(s.startedAt(),s.endedAt()).getSeconds();
        if (elapsed<0 || s.activeSeconds()>elapsed+1 || s.endedAt().isAfter(Instant.now().plusSeconds(60))) throw invalid("Invalid session time");
        int result = db.update("""
            INSERT INTO study_sessions(id,user_id,resource_id,skill,started_at,ended_at,active_seconds) VALUES (?,?,?,?,?,?,?)
            ON CONFLICT(id) DO UPDATE SET active_seconds=excluded.active_seconds,ended_at=excluded.ended_at
            WHERE study_sessions.user_id=excluded.user_id AND study_sessions.started_at=excluded.started_at
            AND study_sessions.skill=excluded.skill AND study_sessions.resource_id IS NOT DISTINCT FROM excluded.resource_id
            AND excluded.active_seconds>=study_sessions.active_seconds
            """,id,user,s.resourceId(),s.skill(),java.sql.Timestamp.from(s.startedAt()),java.sql.Timestamp.from(s.endedAt()),s.activeSeconds());
        if (result==0) throw invalid("Session conflicts with an existing record");
    }
    public List<Map<String,Object>> studyDays(Long user, String zone) {
        try { ZoneId.of(zone); } catch (DateTimeException e) { throw invalid("Invalid time zone"); }
        return rows("""
            SELECT (started_at AT TIME ZONE ?)::date AS day,skill,sum(active_seconds) AS seconds
            FROM study_sessions WHERE user_id=? AND started_at>current_timestamp-interval '365 days'
            GROUP BY day,skill ORDER BY day DESC
            """,zone,user);
    }
    public Map<String,Object> attempt(Long user, UUID id, Attempt a) {
        resource(user,a.resourceId());
        if (a.submittedAt().isBefore(a.startedAt()) || a.submittedAt().isAfter(Instant.now().plusSeconds(60))) throw invalid("Invalid attempt time");
        if (a.answers().stream().map(Answer::key).distinct().count()!=a.answers().size()) throw invalid("Repeated question key");
        var existing = rows("SELECT id,user_id FROM practice_attempts WHERE id=?",id);
        if (!existing.isEmpty()) {
            if (((Number)existing.getFirst().get("user_id")).longValue()!=user) throw missing();
            return one(ATTEMPTS+" WHERE a.id=? GROUP BY a.id",id);
        }
        db.update("""
            INSERT INTO practice_attempts(id,user_id,resource_id,mode,started_at,submitted_at,feedback)
            VALUES (?,?,?,?,?,?,?::jsonb)
            """,id,user,a.resourceId(),a.mode(),java.sql.Timestamp.from(a.startedAt()),java.sql.Timestamp.from(a.submittedAt()),
            json(a.feedback()));
        for (var answer:a.answers()) db.update("INSERT INTO practice_answers(attempt_id,question_key,answer_text,is_correct) VALUES (?,?,?,?)",
            id,answer.key(),answer.text(),answer.correct());
        return one(ATTEMPTS+" WHERE a.id=? GROUP BY a.id",id);
    }
    public List<Map<String,Object>> attempts(Long user,int limit,int offset) {
        return rows(ATTEMPTS+" WHERE a.user_id=? GROUP BY a.id ORDER BY a.submitted_at DESC,a.id LIMIT ? OFFSET ?",user,limit,offset);
    }
    public List<Map<String,Object>> answers(Long user,UUID id) {
        one("SELECT id FROM practice_attempts WHERE user_id=? AND id=?",user,id);
        return rows("SELECT question_key,answer_text,is_correct FROM practice_answers WHERE attempt_id=? ORDER BY question_key",id);
    }
    /** A per-feature progress document, or null value when the learner has none yet. */
    public Map<String,Object> state(Long user, String name) {
        var found = rows("SELECT name,value,updated_at AS \"updatedAt\" FROM learner_state WHERE user_id=? AND name=?", user, name);
        if (!found.isEmpty()) return found.getFirst();
        var empty = new LinkedHashMap<String,Object>();
        empty.put("name", name); empty.put("value", null); empty.put("updatedAt", null);
        return empty;
    }
    public Map<String,Object> state(Long user, String name, com.fasterxml.jackson.databind.JsonNode value) {
        if (value == null || value.isNull() || value.isMissingNode()) throw invalid("State value is required");
        db.update("""
            INSERT INTO learner_state(user_id,name,value) VALUES (?,?,?::jsonb)
            ON CONFLICT(user_id,name) DO UPDATE SET value=excluded.value,updated_at=CURRENT_TIMESTAMP
            """, user, name, json(value));
        return state(user, name);
    }
    public void deleteState(Long user, String name) {
        db.update("DELETE FROM learner_state WHERE user_id=? AND name=?", user, name);
    }
    public List<String> savedItems(Long user) {
        return db.queryForList("SELECT item_key FROM learner_saved_items WHERE user_id=? ORDER BY created_at DESC LIMIT 5000", String.class, user);
    }
    public void savedItem(Long user, String key, boolean saved) {
        if (saved) db.update("INSERT INTO learner_saved_items(user_id,item_key) VALUES (?,?) ON CONFLICT DO NOTHING", user, key);
        else db.update("DELETE FROM learner_saved_items WHERE user_id=? AND item_key=?", user, key);
    }
    public List<Map<String,Object>> playlists(Long user) {
        return rows("SELECT * FROM learning_playlists WHERE user_id=? ORDER BY created_at DESC LIMIT 500",user);
    }
    public Map<String,Object> playlist(Long user,UUID id,Playlist p) {
        db.update("""
            INSERT INTO learning_playlists(id,user_id,name) VALUES (?,?,?)
            ON CONFLICT(id) DO UPDATE SET name=excluded.name WHERE learning_playlists.user_id=excluded.user_id
            """,id,user,p.name().trim());
        playlist(user,id);
        return one("SELECT * FROM learning_playlists WHERE id=?",id);
    }
    public void deletePlaylist(Long user,UUID id) {
        playlist(user,id); db.update("DELETE FROM learning_playlists WHERE id=?",id);
    }
    public List<Map<String,Object>> playlistItems(Long user,UUID id) {
        playlist(user,id);
        return rows("SELECT r.*,i.position FROM learning_playlist_items i JOIN learning_resources r ON r.id=i.resource_id WHERE playlist_id=? ORDER BY position",id);
    }
    public void playlistItems(Long user,UUID id,PlaylistItems p) {
        playlist(user,id);
        if (p.resources().stream().anyMatch(Objects::isNull) || p.resources().stream().distinct().count()!=p.resources().size()) throw invalid("Repeated or null resource");
        for (var resource:p.resources()) resource(user,resource);
        db.update("DELETE FROM learning_playlist_items WHERE playlist_id=?",id);
        for (int i=0;i<p.resources().size();i++) db.update("INSERT INTO learning_playlist_items VALUES (?,?,?)",id,p.resources().get(i),i);
    }
    public Map<String,Object> aiSettings(Long user) {
        db.update("INSERT INTO ai_preferences(user_id) VALUES (?) ON CONFLICT DO NOTHING",user);
        return one("SELECT level,favorite_topics AS topics,furigana,translation,auto_correct AS \"autoCorrect\" FROM ai_preferences WHERE user_id=?",user);
    }
    public Map<String,Object> aiSettings(Long user,AiSettings s) {
        aiSettings(user);
        db.update("UPDATE ai_preferences SET level=?,favorite_topics=ARRAY(SELECT jsonb_array_elements_text(?::jsonb)),furigana=?,translation=?,auto_correct=? WHERE user_id=?",
            s.level(),json(s.topics()),s.furigana(),s.translation(),s.autoCorrect(),user);
        return aiSettings(user);
    }
    public List<Map<String,Object>> threads(Long user,int limit,int offset) {
        return rows("SELECT * FROM ai_threads WHERE user_id=? ORDER BY updated_at DESC,id LIMIT ? OFFSET ?",user,limit,offset);
    }
    public Map<String,Object> thread(Long user,UUID id,Thread t) {
        db.update("""
            INSERT INTO ai_threads(id,user_id,title,level) VALUES (?,?,?,?) ON CONFLICT(id)
            DO UPDATE SET title=excluded.title,level=excluded.level,updated_at=CURRENT_TIMESTAMP WHERE ai_threads.user_id=excluded.user_id
            """,id,user,t.title(),t.level());
        thread(user,id);
        return one("SELECT * FROM ai_threads WHERE id=?",id);
    }
    public void deleteThread(Long user,UUID id) {
        thread(user,id); db.update("DELETE FROM ai_threads WHERE id=?",id);
    }
    public List<Map<String,Object>> messages(Long user,UUID id,int limit,int offset) {
        thread(user,id);
        return rows("SELECT * FROM ai_messages WHERE thread_id=? ORDER BY created_at,id LIMIT ? OFFSET ?",id,limit,offset);
    }
    public void message(Long user,UUID thread,UUID id,Message m) {
        thread(user,thread);
        int result=db.update("""
            INSERT INTO ai_messages(id,thread_id,role,content) VALUES (?,?,?,?) ON CONFLICT(id)
            DO UPDATE SET content=ai_messages.content WHERE ai_messages.thread_id=excluded.thread_id
            AND ai_messages.role=excluded.role AND ai_messages.content=excluded.content
            """,id,thread,m.role(),m.content());
        if (result==0) throw invalid("Message ID already exists with different content");
        db.update("UPDATE ai_threads SET updated_at=CURRENT_TIMESTAMP WHERE id=?",thread);
    }
    public void call(Long user,UUID thread,UUID id,Call c) {
        thread(user,thread);
        int result=db.update("""
            INSERT INTO ai_calls(id,thread_id,duration_seconds,turn_count,average_score,best_expression,improvement_tip) VALUES (?,?,?,?,?,?,?)
            ON CONFLICT(id) DO UPDATE SET id=ai_calls.id WHERE ai_calls.thread_id=excluded.thread_id
            """,id,thread,c.durationSeconds(),c.turns(),c.average(),c.best(),c.tip());
        if (result==0) throw missing();
        db.update("UPDATE ai_threads SET updated_at=CURRENT_TIMESTAMP WHERE id=?",thread);
    }
    public List<Map<String,Object>> calls(Long user,UUID thread) {
        thread(user,thread);
        return rows("SELECT * FROM ai_calls WHERE thread_id=? ORDER BY created_at DESC LIMIT 100",thread);
    }
    public Map<String,Object> adminSummary() {
        var totals=one("""
            SELECT (SELECT count(*) FROM learning_resources WHERE owner_id IS NULL) AS resources,
            (SELECT count(*) FROM learner_profiles) AS profiles,
            (SELECT count(*) FROM practice_attempts) AS attempts,
            (SELECT count(*) FROM ai_threads) AS conversations
            """);
        totals.put("activity",rows("""
            SELECT skill,count(*) AS sessions,sum(active_seconds) AS seconds FROM study_sessions
            WHERE started_at>=current_timestamp-interval '30 days' GROUP BY skill ORDER BY skill
            """));
        return totals;
    }
    public List<Map<String,Object>> adminExams() {
        return rows("""
            SELECT e.id,e.code,e.title,e.level,e.content_status,coalesce(e.review_status,'PENDING') AS review_status,
            e.review_comment,e.reviewed_by,e.reviewed_at,e.is_published,
            (SELECT count(*) FROM jlpt_questions q JOIN jlpt_sections s ON s.id=q.section_id WHERE s.exam_id=e.id) AS question_count
            FROM jlpt_exams e ORDER BY e.updated_at DESC,e.id DESC LIMIT 500
            """);
    }

}
