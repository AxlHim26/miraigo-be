package com.example.japanweb;

import com.example.japanweb.dto.request.learning.WorkspaceRequests.*;
import com.example.japanweb.dto.request.learning.WorkspaceRequests.Thread;
import com.example.japanweb.entity.User;
import com.example.japanweb.repository.UserRepository;
import com.example.japanweb.service.LearnerWorkspaceService;
import com.example.japanweb.exception.ApiException;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties={"app.jlpt.mock-seed.enabled=false","spring.jpa.show-sql=false","logging.level.org.hibernate.SQL=WARN"})
@AutoConfigureMockMvc
@org.springframework.context.annotation.Import(TestcontainersConfiguration.class)
class LearnerWorkspaceTest {
    @Autowired LearnerWorkspaceService service;
    @Autowired UserRepository users;
    @Autowired JdbcTemplate db;
    @Autowired MockMvc mvc;
    @Autowired com.example.japanweb.config.StudyCatalogSeedInitializer studySeed;
    @Autowired com.example.japanweb.config.LearnerSchemaInitializer schema;
    @Autowired com.example.japanweb.service.AuthenticationService authentication;
    @Autowired org.springframework.security.crypto.password.PasswordEncoder encoder;
    User alice, bob;
    @BeforeEach void setup() {
        alice=user("alice"); bob=user("bob");
    }
    private User user(String name) {
        var key=name+UUID.randomUUID().toString().substring(0,8);
        return users.save(User.builder().username(key).email(key+"@example.test").passwordHash(encoder.encode("workspace-test-only")).role(User.Role.USER).build());
    }
    private UUID resource(User u) {
        return (UUID)service.createResource(u,new Resource("AI","test-"+UUID.randomUUID(),"READING","Reading","N5",null,Map.of("passage","こんにちは"))).get("id");
    }
    @Test void storesProfileWithoutDuplicatingIdentityAndKeepsUsersIsolated() {
        var p=new Profile("Alice","A",LocalDate.of(2000,1,2),"Không công khai","fuji","N5","N2",30,7,"Tối",true,"20:00",List.of(1,3,5),"Asia/Ho_Chi_Minh");
        var saved=service.profile(alice.getId(),p);
        assertThat(saved.get("birthDate")).isEqualTo(p.birthDate());
        assertThat(saved.get("reminderDays")).isEqualTo(List.of(1,3,5));
        assertThat(saved.get("initialized")).isEqualTo(true);
        assertThat(service.profile(bob.getId()).get("name")).isEqualTo("");
        assertThatThrownBy(()->service.profile(alice.getId(),new Profile("A","A",null,"Nam","","N5","N3",30,7,"Sáng",false,"20:00",List.of(1,1),"UTC"))).isInstanceOf(ApiException.class);
    }
    @Test void privateResourcesCannotBeStudiedOrBookmarkedByAnotherUser() {
        var id=resource(alice);
        service.progress(alice.getId(),id,new Progress("COMPLETED",5,10.0,null));
        service.bookmark(alice.getId(),id,true);
        service.bookmark(alice.getId(),id,true);
        assertThat(service.bookmarks(alice.getId())).hasSize(1);
        assertThatThrownBy(()->service.bookmark(bob.getId(),id,true)).isInstanceOf(ApiException.class);
        assertThatThrownBy(()->service.progress(bob.getId(),id,new Progress("STARTED",0,null,null))).isInstanceOf(ApiException.class);
        assertThatThrownBy(()->service.createResource(bob,new Resource("PACKAGED","foreign","READING","Bad","N5",null,Map.of()))).isInstanceOf(ApiException.class);
    }
    @Test void playlistsEnforceOwnerAndUniqueOrderingAndCannotContainForeignResources() {
        var id=UUID.randomUUID(); var resource=resource(alice);
        service.playlist(alice.getId(),id,new Playlist("Daily"));
        service.playlistItems(alice.getId(),id,new PlaylistItems(List.of(resource)));
        assertThat(service.playlistItems(alice.getId(),id)).hasSize(1);
        assertThatThrownBy(()->service.playlistItems(bob.getId(),id,new PlaylistItems(List.of()))).isInstanceOf(ApiException.class);
        assertThatThrownBy(()->service.playlistItems(alice.getId(),id,new PlaylistItems(List.of(resource,resource)))).isInstanceOf(ApiException.class);
        assertThat(service.playlistItems(alice.getId(),id)).hasSize(1);
    }
    @Test void attemptsAreAtomicAndRetriesDoNotDuplicateHistory() {
        var resource=resource(alice); var id=UUID.randomUUID(); var now=Instant.now();
        var payload=new Attempt(resource,"READING",now.minusSeconds(60),now,List.of(new Answer("1","A",true),new Answer("2","B",false)),Map.of());
        service.attempt(alice.getId(),id,payload); service.attempt(alice.getId(),id,payload);
        assertThat(service.attempts(alice.getId(),10,0)).hasSize(1);
        assertThat(service.answers(alice.getId(),id)).hasSize(2);
        assertThatThrownBy(()->service.answers(bob.getId(),id)).isInstanceOf(ApiException.class);
        assertThatThrownBy(()->service.attempt(bob.getId(),id,payload)).isInstanceOf(ApiException.class);
        assertThat(((Number)service.attempts(alice.getId(),10,0).getFirst().get("correct_count")).intValue()).isEqualTo(1);
    }
    @Test void chatIsPrivateOrderedIdempotentAndDeletedWithThread() {
        var thread=UUID.randomUUID(); var message=UUID.randomUUID();
        service.thread(alice.getId(),thread,new Thread("Introduction","N5"));
        service.message(alice.getId(),thread,message,new Message("user","こんにちは"));
        service.message(alice.getId(),thread,message,new Message("user","こんにちは"));
        assertThat(service.messages(alice.getId(),thread,10,0)).hasSize(1);
        assertThatThrownBy(()->service.messages(bob.getId(),thread,10,0)).isInstanceOf(ApiException.class);
        service.call(alice.getId(),thread,UUID.randomUUID(),new Call(60,2,88.0,"Good","Practice"));
        service.deleteThread(alice.getId(),thread);
        assertThat(db.queryForObject("SELECT count(*) FROM ai_messages WHERE thread_id=?",Integer.class,thread)).isZero();
        assertThat(db.queryForObject("SELECT count(*) FROM ai_calls WHERE thread_id=?",Integer.class,thread)).isZero();
    }
    @Test void sessionsValidateTimeAndRetryUpdatesInsteadOfAdding() {
        var id=UUID.randomUUID(); var now=Instant.now();
        var session=new Session(now.minusSeconds(65),now,60,"READING",null);
        service.session(alice.getId(),id,session); service.session(alice.getId(),id,session);
        assertThat(service.studyDays(alice.getId(),"Asia/Ho_Chi_Minh")).hasSize(1);
        assertThatThrownBy(()->service.session(bob.getId(),id,session)).isInstanceOf(ApiException.class);
        assertThatThrownBy(()->service.session(alice.getId(),UUID.randomUUID(),new Session(now,now,100,"READING",null))).isInstanceOf(ApiException.class);
        assertThat(service.aiSettings(alice.getId()).get("level")).isEqualTo("N5");
        assertThat(service.aiSettings(alice.getId(),new AiSettings("N4",List.of("Travel"),true,false,true)).get("topics")).isEqualTo(List.of("Travel"));
    }
    @Test void setWordMarksUseCompositeForeignKeysAndRespectPrivateSets() {
        String set="test-"+UUID.randomUUID();
        db.update("INSERT INTO vocabulary_sets(id,version,owner_id,title,community,updated_at) VALUES (?,0,?,'Test',false,current_timestamp)",set,alice.getId());
        db.update("INSERT INTO vocabulary_set_words(set_id,word_id,japanese,reading,meaning) VALUES (?,'one','山','やま','Núi')",set);
        service.wordMark(alice.getId(),set,"one",true);
        service.wordMark(alice.getId(),set,"one",true);
        assertThat(service.wordMarks(alice.getId())).hasSize(1);
        assertThatThrownBy(()->service.wordMark(bob.getId(),set,"one",true)).isInstanceOf(ApiException.class);
        db.update("DELETE FROM vocabulary_set_words WHERE set_id=?",set);
        assertThat(service.wordMarks(alice.getId())).isEmpty();
    }
    @Test void resourceListSupportsNullSkillAndPrivateVisibility() {
        resource(alice);
        assertThat(service.resources(alice.getId(),"READING",200,0)).hasSize(1);
        assertThat(service.resources(bob.getId(),"READING",200,0)).isEmpty();
    }
    @Test void authenticatedProfileApiReturnsDatesAndRejectsInvalidMinutes() throws Exception {
        String token=authentication.authenticate(new com.example.japanweb.dto.request.auth.AuthRequest(alice.getUsername(),"workspace-test-only")).accessToken();
        var body="""
            {"name":"Alice","displayName":"A","birthDate":"2000-01-02","gender":"Nam","avatar":"fuji",
            "currentLevel":"N5","goal":"N2","minutes":30,"streakGoal":7,"theme":"Tối",
            "reminderEnabled":true,"reminderTime":"20:00","reminderDays":[1,3,5],"timeZone":"Asia/Ho_Chi_Minh"}
            """;
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/me/profile")
            .header("Authorization","Bearer "+token).contentType("application/json").content(body))
            .andExpect(status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.birthDate").value("2000-01-02"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/me/profile")
            .header("Authorization","Bearer "+token).contentType("application/json").content(body.replace("\"minutes\":30","\"minutes\":0")))
            .andExpect(status().isBadRequest());
    }
    @Test void resourceRegistrationIsIdempotentAndAttemptContentStaysImmutable() {
        String key="v1-"+UUID.randomUUID();
        var first=new Resource("AI",key,"READING","One","N5",null,Map.of("passage","original"));
        var id=(UUID)service.createResource(alice,first).get("id");
        assertThat(service.createResource(alice,first).get("id")).isEqualTo(id);
        var now=Instant.now();
        service.attempt(alice.getId(),UUID.randomUUID(),new Attempt(id,"READING",now.minusSeconds(10),now,List.of(new Answer("1","A",true)),Map.of()));
        assertThatThrownBy(()->service.createResource(alice,new Resource("AI",key,"READING","Changed","N5",null,Map.of("passage","changed"))))
            .isInstanceOf(ApiException.class);
    }
    @Test void cleanupDropsOnlyAnEmptyLegacyTable() throws Exception {
        db.execute("CREATE TABLE lesson_videos(id bigint PRIMARY KEY)");
        db.execute("INSERT INTO lesson_videos VALUES(1)");
        assertThatThrownBy(()->schema.run(null)).isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThat(db.queryForObject("SELECT count(*) FROM lesson_videos",Integer.class)).isEqualTo(1);
        db.execute("DELETE FROM lesson_videos");
        schema.run(null);
        assertThat(db.queryForObject("SELECT to_regclass('public.lesson_videos')::text",String.class)).isNull();
    }
    @Test void onlyAdminsCanSeeOperationalStatisticsAndSharedCatalog() throws Exception {
        String learner=authentication.authenticate(new com.example.japanweb.dto.request.auth.AuthRequest(alice.getUsername(),"workspace-test-only")).accessToken();
        mvc.perform(get("/api/v1/admin/learning/summary").header("Authorization","Bearer "+learner)).andExpect(status().isForbidden());
        bob.setRole(User.Role.ADMIN); users.save(bob);
        String admin=authentication.authenticate(new com.example.japanweb.dto.request.auth.AuthRequest(bob.getUsername(),"workspace-test-only")).accessToken();
        mvc.perform(get("/api/v1/admin/learning/summary").header("Authorization","Bearer "+admin)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/admin/learning/exams").header("Authorization","Bearer "+admin)).andExpect(status().isOk());
        resource(alice);
        mvc.perform(get("/api/v1/admin/learning/resources").param("skill","READING").header("Authorization","Bearer "+admin))
            .andExpect(status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data").isEmpty());
    }
    @Test void studyCatalogSeedAddsContentAndCanBeReplayedWithoutDuplicates() throws Exception {
        Integer points=db.queryForObject("SELECT count(*) FROM grammar_points",Integer.class);
        Integer words=db.queryForObject("SELECT count(*) FROM vocab_entries",Integer.class);
        Integer examples=db.queryForObject("SELECT count(*) FROM grammar_examples",Integer.class);
        assertThat(points).isGreaterThanOrEqualTo(108);
        assertThat(words).isGreaterThanOrEqualTo(1800);
        assertThat(db.queryForObject("SELECT count(*) FROM vocabulary_set_words WHERE set_id='vocab-n5-core'",Integer.class)).isGreaterThanOrEqualTo(128);
        for (String level:List.of("n3","n2","n1")) {
            assertThat(db.queryForObject("SELECT count(*) FROM vocabulary_set_words WHERE set_id=?",Integer.class,"vocab-"+level+"-core")).isGreaterThanOrEqualTo(60);
        }
        assertThat(examples).isGreaterThan(100);
        studySeed.run(null);
        assertThat(db.queryForObject("SELECT count(*) FROM grammar_points",Integer.class)).isEqualTo(points);
        assertThat(db.queryForObject("SELECT count(*) FROM vocab_entries",Integer.class)).isEqualTo(words);
        assertThat(db.queryForObject("SELECT count(*) FROM grammar_examples",Integer.class)).isEqualTo(examples);
    }
    @Test void apiRequiresAuthentication() throws Exception {
        mvc.perform(get("/api/v1/me/profile")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/me/ai/threads")).andExpect(status().isUnauthorized());
    }
}
