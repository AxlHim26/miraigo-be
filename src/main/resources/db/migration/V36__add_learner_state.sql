-- Learner data the app kept on the device until now. Additive and idempotent.

-- Small per-feature progress documents (kanji roadmap, listening, recent lesson, daily checklist, quiz history, AI chat).
-- One row per user and name; the app replaces the whole document on each save.
CREATE TABLE IF NOT EXISTS learner_state (
 user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
 name VARCHAR(60) NOT NULL CHECK (name ~ '^[a-z0-9][a-z0-9-]{0,59}$'),
 value JSONB NOT NULL,
 updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY (user_id, name)
);

-- Saved items addressed by the app's own key (lesson.12.34, word.9701, jlpt.5, channel.UC...),
-- which also covers content that is not a learning_resources row (dictionary words, JLPT exams, YouTube).
CREATE TABLE IF NOT EXISTS learner_saved_items (
 user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
 item_key VARCHAR(200) NOT NULL CHECK (item_key ~ '^[A-Za-z0-9][A-Za-z0-9._:-]{0,199}$'),
 created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
 PRIMARY KEY (user_id, item_key)
);
CREATE INDEX IF NOT EXISTS learner_saved_items_recent ON learner_saved_items(user_id, created_at DESC);

-- Sample video listening lessons, shared with every learner (GET /api/v1/me/resources?skill=LISTENING).
-- Admins edit or add more through /api/v1/admin/learning/resources. Existing rows are never overwritten.
INSERT INTO learning_resources(id,source,resource_key,skill,title,level,content) VALUES
('00000000-0000-4000-8000-000000000011','PACKAGED','listening-video-1','LISTENING','Bài nghe 1','N5','{"number":1,"topic":"Ở nhà ga","videoUrl":"https://test-videos.co.uk/vids/bigbuckbunny/mp4/h264/360/Big_Buck_Bunny_360_10s_1MB.mp4","lines":[{"at":0,"speaker":"男","text":"すみません、この電車《でんしゃ》は京都《きょうと》へ行《い》きますか。","meaning":"Xin lỗi, tàu này có đi Kyoto không?"},{"at":5,"speaker":"女","text":"はい、行《い》きますよ。","meaning":"Vâng, có đi đấy."},{"at":8,"speaker":"男","text":"何時《なんじ》に出《で》ますか。","meaning":"Mấy giờ tàu chạy?"},{"at":11,"speaker":"女","text":"十時《じゅうじ》半《はん》です。あと五分《ごふん》ですね。","meaning":"10 rưỡi. Còn 5 phút nữa nhỉ."},{"at":16,"speaker":"男","text":"切符《きっぷ》はどこで買《か》いますか。","meaning":"Mua vé ở đâu ạ?"},{"at":20,"speaker":"女","text":"あそこの機械《きかい》で買《か》えますよ。","meaning":"Mua ở cái máy đằng kia được đấy."},{"at":24,"speaker":"男","text":"ありがとうございます。","meaning":"Cảm ơn chị."}],"words":[{"term":"電車","reading":"でんしゃ","meaning":"Tàu điện"},{"term":"京都","reading":"きょうと","meaning":"Kyoto"},{"term":"切符","reading":"きっぷ","meaning":"Vé"},{"term":"機械","reading":"きかい","meaning":"Máy"},{"term":"～半","reading":"はん","meaning":"Rưỡi (giờ)"}],"questions":[{"prompt":"男《おとこ》の人《ひと》は 何《なに》を たずねていますか。","options":["電車《でんしゃ》の時間《じかん》","電車《でんしゃ》の行《い》き先《さき》","切符《きっぷ》の値段《ねだん》","駅《えき》の場所《ばしょ》"],"answer":1,"explanation":"Câu đầu tiên người nam hỏi tàu này có đi Kyoto không: đó là hỏi nơi tàu đến (行き先)."},{"prompt":"電車《でんしゃ》は 何時《なんじ》に 出《で》ますか。","options":["十時《じゅうじ》","十時《じゅうじ》五分《ごふん》","十時《じゅうじ》半《はん》","十一時《じゅういちじ》"],"answer":2,"explanation":"Người nữ nói 「十時半です」."},{"prompt":"電車《でんしゃ》が 出《で》るまで あと 何分《なんぷん》ですか。","options":["三分《さんぷん》","五分《ごふん》","十分《じゅっぷん》","十五分《じゅうごふん》"],"answer":1,"explanation":"「あと五分ですね」: còn 5 phút."},{"prompt":"男《おとこ》の人《ひと》は どこで 切符《きっぷ》を 買《か》いますか。","options":["まどぐちで","機械《きかい》で","電車《でんしゃ》の中《なか》で","コンビニで"],"answer":1,"explanation":"「あそこの機械で買えますよ」: mua ở máy."}]}'::jsonb),
('00000000-0000-4000-8000-000000000012','PACKAGED','listening-video-2','LISTENING','Bài nghe 2','N5','{"number":2,"topic":"Ở cửa hàng","videoUrl":"https://test-videos.co.uk/vids/bigbuckbunny/mp4/h264/360/Big_Buck_Bunny_360_10s_1MB.mp4","lines":[{"at":0,"speaker":"女","text":"いらっしゃいませ。","meaning":"Xin mời quý khách."},{"at":3,"speaker":"男","text":"このりんごは いくらですか。","meaning":"Táo này bao nhiêu tiền?"},{"at":7,"speaker":"女","text":"一《ひと》つ 百円《ひゃくえん》です。","meaning":"Một quả 100 yên."},{"at":11,"speaker":"男","text":"じゃ、三《みっ》つ ください。","meaning":"Vậy cho tôi ba quả."},{"at":15,"speaker":"女","text":"三百円《さんびゃくえん》です。ありがとうございます。","meaning":"300 yên ạ. Cảm ơn quý khách."}],"words":[{"term":"いくら","reading":"いくら","meaning":"Bao nhiêu tiền"},{"term":"一つ","reading":"ひとつ","meaning":"Một cái"},{"term":"三つ","reading":"みっつ","meaning":"Ba cái"}],"questions":[{"prompt":"りんごは 一《ひと》つ いくらですか。","options":["五十円《ごじゅうえん》","百円《ひゃくえん》","百五十円《ひゃくごじゅうえん》","三百円《さんびゃくえん》"],"answer":1,"explanation":"「一つ百円です」."},{"prompt":"男《おとこ》の人《ひと》は りんごを いくつ 買《か》いますか。","options":["一《ひと》つ","二《ふた》つ","三《みっ》つ","四《よっ》つ"],"answer":2,"explanation":"「三つください」."}]}'::jsonb),
('00000000-0000-4000-8000-000000000013','PACKAGED','listening-video-3','LISTENING','Bài nghe 3','N5','{"number":3,"topic":"Hẹn gặp","videoUrl":"https://test-videos.co.uk/vids/bigbuckbunny/mp4/h264/360/Big_Buck_Bunny_360_10s_1MB.mp4","lines":[{"at":0,"speaker":"男","text":"あした、いっしょに 映画《えいが》を 見《み》ませんか。","meaning":"Mai đi xem phim cùng không?"},{"at":5,"speaker":"女","text":"いいですね。何時《なんじ》に 会《あ》いますか。","meaning":"Hay đấy. Mấy giờ gặp nhau?"},{"at":9,"speaker":"男","text":"二時《にじ》に 駅《えき》の 前《まえ》で どうですか。","meaning":"2 giờ trước nhà ga được không?"},{"at":13,"speaker":"女","text":"はい、わかりました。","meaning":"Vâng, được."}],"words":[{"term":"映画","reading":"えいが","meaning":"Phim"},{"term":"会う","reading":"あう","meaning":"Gặp"},{"term":"駅","reading":"えき","meaning":"Nhà ga"}],"questions":[{"prompt":"ふたりは あした 何《なに》を しますか。","options":["買《か》い物《もの》","映画《えいが》を 見《み》る","ごはんを 食《た》べる","勉強《べんきょう》する"],"answer":1,"explanation":"「映画を見ませんか」."},{"prompt":"ふたりは どこで 会《あ》いますか。","options":["駅《えき》の 前《まえ》","映画館《えいがかん》の 中《なか》","学校《がっこう》","うち"],"answer":0,"explanation":"「駅の前でどうですか」."}]}'::jsonb)
ON CONFLICT (source,resource_key) WHERE owner_id IS NULL DO NOTHING;
