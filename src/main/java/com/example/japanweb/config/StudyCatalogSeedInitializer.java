package com.example.japanweb.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import java.nio.charset.StandardCharsets;

/** Imports curated project content once; existing edits and learner data are preserved. */
@Component
@Order(-100)
@RequiredArgsConstructor
public class StudyCatalogSeedInitializer implements ApplicationRunner {
    private final JdbcTemplate db;
    private final ObjectMapper mapper;
    private boolean column(String table,String column) {
        return Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='public' AND table_name=? AND column_name=?)",Boolean.class,table,column));
    }
    private Long id(String sql,Object... args) { return db.queryForObject(sql,Long.class,args); }
    private String string(JsonNode n,String key) { return n.path(key).asText(""); }
    private UUID stable(String key) { return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8)); }
    @Override @Transactional
    public void run(ApplicationArguments args) throws Exception {
        db.query("SELECT pg_advisory_xact_lock(72816209)", rs -> {});
        JsonNode catalog=mapper.readTree(new ClassPathResource("study/catalog.json").getInputStream());
        boolean oldOrder=column("grammar_chapters","chapter_order"),oldExample=column("grammar_examples","japanese");
        for (JsonNode level:catalog.path("levels")) {
            String title=string(level,"title");
            db.update("INSERT INTO grammar_books(title,level,is_active) SELECT ?,?,true WHERE NOT EXISTS(SELECT 1 FROM grammar_books WHERE title=? AND level=?)",title,string(level,"level"),title,string(level,"level"));
            Long book=id("SELECT id FROM grammar_books WHERE title=? AND level=? ORDER BY id LIMIT 1",title,string(level,"level"));
            for (JsonNode point:catalog.path("points")) {
                if (!string(point,"levelId").equals(string(level,"id"))) continue;
                int lesson=point.path("lesson").asInt();
                String chapter="Bài "+lesson;
                if (oldOrder) db.update("INSERT INTO grammar_chapters(book_id,title,display_order,chapter_order) SELECT ?,?,?,? WHERE NOT EXISTS(SELECT 1 FROM grammar_chapters WHERE book_id=? AND display_order=?)",book,chapter,lesson,lesson,book,lesson);
                else db.update("INSERT INTO grammar_chapters(book_id,title,display_order) SELECT ?,?,? WHERE NOT EXISTS(SELECT 1 FROM grammar_chapters WHERE book_id=? AND display_order=?)",book,chapter,lesson,book,lesson);
                Long chapterId=id("SELECT id FROM grammar_chapters WHERE book_id=? AND display_order=? ORDER BY id LIMIT 1",book,lesson);
                db.update("INSERT INTO grammar_points(chapter_id,title,meaning,structure,note) SELECT ?,?,?,?,? WHERE NOT EXISTS(SELECT 1 FROM grammar_points WHERE chapter_id=? AND title=?)",chapterId,string(point,"title"),string(point,"meaning"),string(point,"structure"),string(point,"notes"),chapterId,string(point,"title"));
                Long pointId=id("SELECT id FROM grammar_points WHERE chapter_id=? AND title=? ORDER BY id LIMIT 1",chapterId,string(point,"title"));
                for (JsonNode example:point.path("examples")) {
                    String jp=string(example,"japanese"),vi=string(example,"vietnamese");
                    if (oldExample) db.update("INSERT INTO grammar_examples(grammar_point_id,sentence_jp,sentence_vn,japanese,reading,meaning) SELECT ?,?,?,?,?,? WHERE NOT EXISTS(SELECT 1 FROM grammar_examples WHERE grammar_point_id=? AND sentence_jp=? AND sentence_vn=?)",pointId,jp,vi,jp,string(example,"reading"),vi,pointId,jp,vi);
                    else db.update("INSERT INTO grammar_examples(grammar_point_id,sentence_jp,sentence_vn) SELECT ?,?,? WHERE NOT EXISTS(SELECT 1 FROM grammar_examples WHERE grammar_point_id=? AND sentence_jp=? AND sentence_vn=?)",pointId,jp,vi,pointId,jp,vi);
                }
                db.update("""
                    INSERT INTO learning_resources(id,source,resource_key,skill,title,level,content)
                    VALUES (?,'PACKAGED',?,'GRAMMAR',?,?,?::jsonb) ON CONFLICT DO NOTHING
                    """,stable("grammar:"+string(point,"id")),string(point,"id"),string(point,"title"),string(level,"level"),point.toString());
            }
        }
        JsonNode core=mapper.readTree(new ClassPathResource("study/core-vocabulary.json").getInputStream());
        for (JsonNode group:core) {
            String set=string(group,"id"),level=string(group,"level");
            db.update("INSERT INTO vocabulary_sets(id,version,title,description,level,community,updated_at) VALUES (?,0,?,'Từ vựng theo nhóm nghĩa để học và ôn tập.',?,true,current_timestamp) ON CONFLICT(id) DO NOTHING",set,"Từ vựng "+level+" cốt lõi",level);
            if (!Boolean.TRUE.equals(db.queryForObject("SELECT owner_id IS NULL AND community FROM vocabulary_sets WHERE id=?",Boolean.class,set))) continue;
            int inserted=0;
            for (JsonNode word:group.path("words")) {
                String term=string(word,"japanese"),reading=string(word,"reading");
                inserted+=db.update("""
                    INSERT INTO vocabulary_set_words(set_id,word_id,japanese,reading,meaning,example,example_meaning)
                    SELECT ?,?,?,?,?,?,? WHERE NOT EXISTS(SELECT 1 FROM vocabulary_set_words WHERE set_id=? AND japanese=? AND reading=?)
                    ON CONFLICT DO NOTHING
                    """,set,stable(set+":"+term+":"+reading).toString(),term,reading,string(word,"meaning"),
                    word.has("example")?string(word,"example"):null,word.has("exampleMeaning")?string(word,"exampleMeaning"):null,set,term,reading);
            }
            if (inserted>0) db.update("UPDATE vocabulary_sets SET updated_at=current_timestamp,version=version+1 WHERE id=?",set);
        }
        for (int batch=0;batch<15;batch++) {
            String set=String.format("reference-compounds-%02d",batch+1);
            db.update("""
                INSERT INTO vocabulary_sets(id,version,title,description,community,updated_at)
                VALUES (?,0,?,'Từ ghép tham khảo từ kho Hán tự sẵn có. Không phân cấp JLPT.',true,current_timestamp)
                ON CONFLICT(id) DO NOTHING
                """,set,"Từ ghép tham khảo "+(batch+1));
            // Never add imported words into a set that a learner now owns.
            if (!Boolean.TRUE.equals(db.queryForObject("SELECT owner_id IS NULL AND community FROM vocabulary_sets WHERE id=?",Boolean.class,set))) continue;
            for (int i=batch*100;i<Math.min((batch+1)*100,catalog.path("referenceWords").size());i++) {
                JsonNode word=catalog.path("referenceWords").get(i);
                String term=string(word,"term"),reading=string(word,"reading"),meaning=string(word,"meaning");
                db.update("INSERT INTO vocabulary_set_words(set_id,word_id,japanese,reading,meaning) SELECT ?,?,?,?,? WHERE NOT EXISTS(SELECT 1 FROM vocabulary_set_words WHERE set_id=? AND japanese=? AND reading=?) ON CONFLICT DO NOTHING",set,stable(term+":"+reading).toString(),term,reading,meaning,set,term,reading);
            }
        }
        // Both the web set library and the app's course-word/SRS library receive real content.
        db.update("""
            INSERT INTO vocab_courses(title,level,type,total_words)
            SELECT s.title,coalesce(s.level,'GENERAL'),'SYSTEM',0 FROM vocabulary_sets s
            WHERE s.community AND s.owner_id IS NULL
            AND NOT EXISTS(SELECT 1 FROM vocab_courses c WHERE c.title=s.title AND c.level=coalesce(s.level,'GENERAL'))
            """);
        db.update("""
            INSERT INTO vocab_entries(course_id,term,reading,meaning,example,level,random_key)
            SELECT c.id,w.japanese,w.reading,w.meaning,w.example,s.level,random()
            FROM vocabulary_sets s JOIN vocabulary_set_words w ON w.set_id=s.id
            JOIN vocab_courses c ON c.title=s.title AND c.level=coalesce(s.level,'GENERAL')
            WHERE s.community AND s.owner_id IS NULL AND length(w.japanese)<=100
            AND NOT EXISTS(SELECT 1 FROM vocab_entries e WHERE e.course_id=c.id AND e.term=w.japanese AND e.reading=w.reading)
            """);
        db.update("UPDATE vocab_courses c SET total_words=(SELECT count(*) FROM vocab_entries e WHERE e.course_id=c.id) WHERE c.type='SYSTEM'");
    }
}
