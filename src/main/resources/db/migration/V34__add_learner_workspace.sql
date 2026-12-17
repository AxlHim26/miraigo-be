-- Additive schema. Existing course, JLPT, vocabulary and XP tables remain authoritative.
CREATE TABLE IF NOT EXISTS learner_profiles (
 user_id BIGINT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
 full_name VARCHAR(100) NOT NULL DEFAULT '', display_name VARCHAR(60) NOT NULL DEFAULT '',
 birth_date DATE, gender VARCHAR(24) NOT NULL DEFAULT 'Không công khai'
 CHECK (gender IN ('Không công khai','Nam','Nữ','Khác')),
 updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE IF NOT EXISTS learner_preferences (
 user_id BIGINT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
 current_level VARCHAR(2) NOT NULL DEFAULT 'N5' CHECK (current_level ~ '^N[1-5]$'),
 target_level VARCHAR(2) NOT NULL DEFAULT 'N3' CHECK (target_level ~ '^N[1-5]$'),
 daily_minutes SMALLINT NOT NULL DEFAULT 30 CHECK (daily_minutes BETWEEN 5 AND 180),
 streak_goal SMALLINT NOT NULL DEFAULT 7 CHECK (streak_goal BETWEEN 1 AND 365),
 theme VARCHAR(20) NOT NULL DEFAULT 'Theo hệ thống' CHECK (theme IN ('Theo hệ thống','Sáng','Tối')),
 reminder_enabled BOOLEAN NOT NULL DEFAULT FALSE, reminder_time TIME NOT NULL DEFAULT '20:00',
 reminder_days SMALLINT[] NOT NULL DEFAULT ARRAY[1,2,3,4,5,6,7]::SMALLINT[],
 time_zone VARCHAR(64) NOT NULL DEFAULT 'Asia/Ho_Chi_Minh',
 CHECK (cardinality(reminder_days) BETWEEN 1 AND 7 AND reminder_days <@ ARRAY[1,2,3,4,5,6,7]::SMALLINT[]),
 updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
-- Stable source + key connects packaged lessons to database progress without inventing numeric IDs.
-- Course lessons retain a real foreign key. AI/private resources have an owner.
CREATE TABLE IF NOT EXISTS learning_resources (
 id UUID PRIMARY KEY, owner_id BIGINT REFERENCES users(id) ON DELETE CASCADE,
 source VARCHAR(16) NOT NULL CHECK (source IN ('COURSE','PACKAGED','AI','YOUTUBE')),
 resource_key VARCHAR(200) NOT NULL CHECK (length(trim(resource_key)) > 0),
 skill VARCHAR(16) NOT NULL CHECK (skill IN ('COURSE','VOCABULARY','GRAMMAR','KANJI','READING','LISTENING','SPEAKING')),
 title VARCHAR(255) NOT NULL, level VARCHAR(2) CHECK (level ~ '^N[1-5]$'),
 course_lesson_id BIGINT UNIQUE REFERENCES course_lessons(id) ON DELETE CASCADE,
 content JSONB NOT NULL DEFAULT '{}' CHECK (jsonb_typeof(content) = 'object'),
 created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP, updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
 CHECK ((source = 'COURSE') = (course_lesson_id IS NOT NULL)),
 CHECK (source <> 'AI' OR owner_id IS NOT NULL)
);
CREATE UNIQUE INDEX IF NOT EXISTS learning_resources_shared_key ON learning_resources(source,resource_key) WHERE owner_id IS NULL;
CREATE UNIQUE INDEX IF NOT EXISTS learning_resources_owned_key ON learning_resources(owner_id,source,resource_key) WHERE owner_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS learning_resources_skill_level ON learning_resources(skill,level);
CREATE TABLE IF NOT EXISTS learner_resource_progress (
 user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
 resource_id UUID NOT NULL REFERENCES learning_resources(id) ON DELETE CASCADE,
 status VARCHAR(12) NOT NULL DEFAULT 'STARTED' CHECK (status IN ('STARTED','COMPLETED','MASTERED')),
 position_seconds NUMERIC(12,3) NOT NULL DEFAULT 0 CHECK (position_seconds >= 0),
 duration_seconds NUMERIC(12,3) CHECK (duration_seconds > 0),
 next_review_at TIMESTAMPTZ, completed_at TIMESTAMPTZ,
 updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(user_id,resource_id),
 CHECK (duration_seconds IS NULL OR position_seconds <= duration_seconds),
 CHECK ((status = 'STARTED' AND completed_at IS NULL) OR (status <> 'STARTED' AND completed_at IS NOT NULL))
);
CREATE INDEX IF NOT EXISTS learner_progress_due ON learner_resource_progress(user_id,next_review_at) WHERE next_review_at IS NOT NULL;
CREATE TABLE IF NOT EXISTS learner_bookmarks (
 user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
 resource_id UUID NOT NULL REFERENCES learning_resources(id) ON DELETE CASCADE,
 created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY(user_id,resource_id)
);
CREATE TABLE IF NOT EXISTS study_sessions (
 id UUID PRIMARY KEY, user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
 resource_id UUID REFERENCES learning_resources(id) ON DELETE SET NULL,
 skill VARCHAR(16) NOT NULL CHECK (skill IN ('COURSE','VOCABULARY','GRAMMAR','KANJI','READING','LISTENING','SPEAKING','AI')),
 started_at TIMESTAMPTZ NOT NULL, ended_at TIMESTAMPTZ NOT NULL,
 active_seconds INTEGER NOT NULL CHECK (active_seconds BETWEEN 0 AND 86400),
 CHECK (ended_at >= started_at AND active_seconds <= extract(epoch FROM ended_at-started_at)+1)
);
CREATE INDEX IF NOT EXISTS study_sessions_user_time ON study_sessions(user_id,started_at DESC);
CREATE TABLE IF NOT EXISTS practice_attempts (
 id UUID PRIMARY KEY, user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
 resource_id UUID NOT NULL REFERENCES learning_resources(id) ON DELETE CASCADE,
 mode VARCHAR(16) NOT NULL CHECK (mode IN ('QUIZ','DICTATION','FLASHCARD','SHADOWING','PRONUNCIATION','READING')),
 started_at TIMESTAMPTZ NOT NULL, submitted_at TIMESTAMPTZ NOT NULL,
 feedback JSONB NOT NULL DEFAULT '{}' CHECK (jsonb_typeof(feedback) = 'object'),
 CHECK (submitted_at >= started_at)
);
CREATE INDEX IF NOT EXISTS practice_attempts_user_time ON practice_attempts(user_id,submitted_at DESC);
CREATE TABLE IF NOT EXISTS practice_answers (
 attempt_id UUID NOT NULL REFERENCES practice_attempts(id) ON DELETE CASCADE,
 question_key VARCHAR(100) NOT NULL, answer_text TEXT NOT NULL,
 is_correct BOOLEAN NOT NULL, PRIMARY KEY(attempt_id,question_key)
);
CREATE TABLE IF NOT EXISTS learning_playlists (
 id UUID PRIMARY KEY, user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
 name VARCHAR(100) NOT NULL CHECK (length(trim(name)) > 0), created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS learning_playlists_owner ON learning_playlists(user_id);
CREATE TABLE IF NOT EXISTS learning_playlist_items (
 playlist_id UUID NOT NULL REFERENCES learning_playlists(id) ON DELETE CASCADE,
 resource_id UUID NOT NULL REFERENCES learning_resources(id) ON DELETE CASCADE,
 position INTEGER NOT NULL CHECK (position >= 0), PRIMARY KEY(playlist_id,resource_id), UNIQUE(playlist_id,position)
);
CREATE TABLE IF NOT EXISTS ai_preferences (
 user_id BIGINT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
 level VARCHAR(2) NOT NULL DEFAULT 'N5' CHECK (level ~ '^N[1-5]$'),
 favorite_topics TEXT[] NOT NULL DEFAULT '{}', furigana BOOLEAN NOT NULL DEFAULT TRUE,
 translation BOOLEAN NOT NULL DEFAULT TRUE, auto_correct BOOLEAN NOT NULL DEFAULT TRUE,
 CHECK (cardinality(favorite_topics) <= 20)
);
CREATE TABLE IF NOT EXISTS ai_threads (
 id UUID PRIMARY KEY, user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
 title VARCHAR(200) NOT NULL CHECK (length(trim(title)) > 0), level VARCHAR(2) NOT NULL CHECK (level ~ '^N[1-5]$'),
 created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP, updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS ai_threads_owner_updated ON ai_threads(user_id,updated_at DESC);
CREATE TABLE IF NOT EXISTS ai_messages (
 id UUID PRIMARY KEY, thread_id UUID NOT NULL REFERENCES ai_threads(id) ON DELETE CASCADE,
 role VARCHAR(12) NOT NULL CHECK (role IN ('assistant','user')), content TEXT NOT NULL CHECK (length(content) BETWEEN 1 AND 10000),
 created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS ai_messages_thread_time ON ai_messages(thread_id,created_at,id);
CREATE TABLE IF NOT EXISTS ai_calls (
 id UUID PRIMARY KEY, thread_id UUID NOT NULL REFERENCES ai_threads(id) ON DELETE CASCADE,
 duration_seconds INTEGER NOT NULL CHECK (duration_seconds BETWEEN 0 AND 86400),
 turn_count INTEGER NOT NULL CHECK (turn_count >= 0), average_score NUMERIC(5,2) CHECK (average_score BETWEEN 0 AND 100),
 best_expression TEXT, improvement_tip TEXT, created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS ai_calls_thread_time ON ai_calls(thread_id,created_at DESC);
-- Community/personal set words have a composite key, distinct from legacy vocab_entries.
CREATE TABLE IF NOT EXISTS vocabulary_word_marks (
 user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
 set_id VARCHAR(128) NOT NULL, word_id VARCHAR(128) NOT NULL,
 known BOOLEAN NOT NULL DEFAULT FALSE, updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY(user_id,set_id,word_id),
 FOREIGN KEY(set_id,word_id) REFERENCES vocabulary_set_words(set_id,word_id) ON DELETE CASCADE
);
DO $$ BEGIN
 IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname='xp_events_user_fk' AND conrelid='xp_events'::regclass) THEN
  ALTER TABLE xp_events ADD CONSTRAINT xp_events_user_fk FOREIGN KEY(user_id) REFERENCES users(id) ON DELETE CASCADE;
 END IF;
END $$;
