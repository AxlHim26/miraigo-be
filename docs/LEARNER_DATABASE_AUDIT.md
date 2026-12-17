# Dữ liệu học viên trên web và ứng dụng

Đối chiếu ngày 17/12/2026 với source đang có của miraigo-be, miraigo-x-p và PostgreSQL đang chạy.

## Kết quả kiểm kê

Trước thay đổi có 27 bảng trong public, gồm 25 bảng ứng dụng có entity, bảng lesson_videos cũ và flyway_schema_history. Bổ sung 15 bảng phục vụ học viên. Sau V34 có 42 bảng. V35 dọn bảng lesson_videos legacy rỗng, còn 41 bảng gồm 40 bảng ứng dụng và 1 bảng lịch sử migration cũ.

lesson_videos hiện có 0 dòng và không còn được tham chiếu trong source backend/X-P. Đã xóa qua V35 theo yêu cầu dọn backend. Trên môi trường khác V35 dừng nếu bảng còn dữ liệu, đồng thời không dùng DROP CASCADE để tránh xóa phụ thuộc chưa kiểm tra. course_lessons.video_url là nguồn video của khóa học hiện tại.

## Đối chiếu tính năng

| Tính năng X-P | Nguồn dữ liệu trước thay đổi | Bảng phục vụ sau thay đổi |
|---|---|---|
| Đăng ký, đăng nhập, xác minh email | PostgreSQL, phiên/token trên Redis | users, email_verification_tokens, Redis hiện tại |
| Khóa học, chương, chủ đề, video/PDF | PostgreSQL, có fallback khóa mẫu trên web | courses, course_chapters, course_sections, course_lessons |
| Giáo trình ngữ pháp backend | PostgreSQL | grammar_books, grammar_chapters, grammar_points, grammar_examples |
| Danh mục ngữ pháp và Hán tự tích hợp sẵn | File trong X-P | Giữ file nội dung, đăng ký mã ổn định trong learning_resources khi cần lưu tiến độ |
| Bộ từ cá nhân/cộng đồng | PostgreSQL | vocabulary_sets, vocabulary_set_words |
| Thuộc/chưa thuộc từ trong bộ | File cục bộ | vocabulary_word_marks, hook X-P đã gọi API |
| SRS từ vựng khóa cũ | PostgreSQL | vocab_courses, vocab_entries, user_learning_progress hiện tại |
| JLPT, thời gian từng phần, đáp án, kết quả | PostgreSQL | 9 bảng jlpt_* hiện tại |
| Giảng viên duyệt đề | Cột trên jlpt_exams | Giữ review_status, review_comment, reviewed_by, reviewed_at |
| XP, nhiệm vụ ngày, xếp hạng | PostgreSQL | xp_events, bổ sung FK user_id |
| Hồ sơ, mục tiêu học, theme, lịch nhắc | File/localStorage | learner_profiles, learner_preferences, hook hồ sơ/cài đặt dùng chung X-P đã gọi API; nút theme riêng của web vẫn lưu trên trình duyệt |
| Tiến độ khóa học, ngữ pháp, Hán tự, nghe/đọc/nói | File/localStorage | learning_resources, learner_resource_progress |
| Đã lưu, yêu thích học liệu | File/localStorage | learner_bookmarks |
| Bài đọc AI, nội dung câu hỏi, bài luyện tích hợp | File hoặc bộ nhớ UI | learning_resources.content lưu bản nội dung của học liệu |
| Lịch sử bài luyện, xem đáp án, nhận xét phát âm | File/localStorage | practice_attempts, practice_answers |
| Thời gian học theo ngày, thống kê kỹ năng | File/localStorage | study_sessions, tổng hợp theo múi giờ khi đọc |
| Danh sách phát video/bài học | File/localStorage | learning_playlists, learning_playlist_items |
| AI Chat, hội thoại bằng giọng nói | File/localStorage | ai_preferences, ai_threads, ai_messages, ai_calls |
| Thành tích/chuỗi ngày | Suy ra từ tiến độ trên máy | Có thể suy ra từ lần học/lần hoàn thành, không lưu thêm bản sao tổng số |
| Premium, 2FA, đổi mật khẩu/xóa tài khoản demo | Chỉ màn xem trước, chưa có nghiệp vụ thật | Chưa thêm bảng thanh toán hay bí mật 2FA cho màn demo |

Việc có bảng và API không tự chuyển các hook cục bộ sang máy chủ. Trong lần này hồ sơ/cài đặt và dấu từ đã thuộc đã được nối. Các hook tiến độ môn học, AI workspace, danh sách phát, lịch sử bài luyện và bộ lưu Zustand của web còn cần chuyển sang API mới. Không coi các phần này đã đồng bộ đa thiết bị.

## Quan hệ và lựa chọn trường

```mermaid
erDiagram
    users ||--o| learner_profiles : profile
    users ||--o| learner_preferences : settings
    users ||--o| ai_preferences : ai_settings
    users ||--o{ learning_resources : owns_private_content
    course_lessons ||--o| learning_resources : registered_lesson
    learning_resources ||--o{ learner_resource_progress : studied
    users ||--o{ learner_resource_progress : progress
    users ||--o{ learner_bookmarks : saves
    learning_resources ||--o{ learner_bookmarks : saved_resource
    users ||--o{ study_sessions : studies
    users ||--o{ practice_attempts : attempts
    learning_resources ||--o{ practice_attempts : exercise
    practice_attempts ||--o{ practice_answers : answers
    users ||--o{ learning_playlists : playlists
    learning_playlists ||--o{ learning_playlist_items : ordered_items
    learning_resources ||--o{ learning_playlist_items : resource
    users ||--o{ ai_threads : conversations
    ai_threads ||--o{ ai_messages : messages
    ai_threads ||--o{ ai_calls : calls
    users ||--o{ vocabulary_word_marks : knows
    vocabulary_set_words ||--o{ vocabulary_word_marks : composite_key
    users ||--o{ xp_events : earns
```

- users tiếp tục giữ username, email, password_hash, role và avatar_url. Hồ sơ mới không sao chép các trường định danh này.
- learner_profiles dùng user_id làm cả PK và FK. Các trường gồm tên đầy đủ, tên hiển thị, ngày sinh, giới tính và thời điểm cập nhật.
- learner_preferences giữ cấp hiện tại/mục tiêu, phút mỗi ngày, mục tiêu chuỗi ngày, theme, giờ/ngày nhắc và múi giờ. Giờ nhắc là giờ địa phương. Lưu lựa chọn chưa đồng nghĩa đã đăng ký lịch thông báo của hệ điều hành.
- learning_resources phân biệt COURSE, PACKAGED, AI và YOUTUBE. COURSE có FK thật đến course_lessons. Mã PACKAGED nối với ID ổn định trong file X-P. Mỗi học liệu AI/YouTube riêng thuộc về một người. Phần content JSONB chứa nội dung khác nhau giữa bài đọc, bài nghe, câu hỏi hoặc phụ đề. Cột dùng lọc, nối và thống kê được tách riêng.
- learner_resource_progress chỉ giữ trạng thái, vị trí phát, độ dài, ngày hoàn thành, ngày ôn tiếp theo và thời điểm cập nhật. PK kép ngăn nhiều tiến độ cho cùng người/cùng học liệu.
- vocabulary_word_marks dùng FK kép set_id + word_id, khớp khóa hiện có của vocabulary_set_words. Không dùng ID của vocab_entries thay cho ID từ trong bộ.
- study_sessions lưu thời gian hoạt động của một phiên, không lưu lặp tổng ngày/tuần. Mỗi phiên có UUID để gửi lại không cộng trùng thời gian. Báo cáo ngày dùng múi giờ truy vấn, phiên qua nửa đêm hiện được tính vào ngày bắt đầu.
- practice_attempts giữ thời gian, chế độ, học liệu và nhận xét. practice_answers giữ câu trả lời theo question_key của nội dung bài. Số câu đúng/tổng số câu được tính từ practice_answers khi đọc. Học liệu đã có lần làm bài không được đổi content tại cùng mã, cần tạo mã phiên bản mới để lịch sử giữ đúng câu hỏi. Kết quả tự luyện từ client không cấp XP hoặc thay đổi điểm JLPT, điểm được dùng để xem lại việc tự luyện.
- Playlist có bảng nối riêng. Khóa duy nhất giữ một học liệu/một vị trí trong từng playlist. API kiểm tra chủ sở hữu trước khi sửa thứ tự.
- Tin nhắn có UUID chống ghi lặp. Nội dung thuộc thread, quyền truy cập kiểm tra theo chủ thread. ai_calls giữ kết quả tổng kết của cuộc gọi, không lưu tệp ghi âm hoặc thông tin micro.
- Dùng TIMESTAMPTZ cho sự kiện, DATE cho ngày sinh. Ràng buộc CHECK giới hạn cấp độ, số phút, điểm, vị trí phát và trạng thái. API không nhận user_id từ client.
- FK dữ liệu cá nhân có ON DELETE CASCADE. Xóa học liệu dọn các liên kết phụ thuộc. study_sessions giữ thời lượng với resource_id=NULL nếu học liệu bị xóa.
- Token tiếp tục dùng cơ chế Redis đang có. Không thêm bảng token thứ hai. Không lưu mật khẩu, khóa thanh toán hay dữ liệu 2FA vào JSONB.

## API mới

Mọi endpoint ở /api/v1/me yêu cầu phiên đăng nhập. Quyền chủ sở hữu lấy từ principal đã xác thực.

| Endpoint | Chức năng |
|---|---|
| GET/PUT /profile | Hồ sơ và cài đặt học |
| GET/POST /resources | Danh sách học liệu, đăng ký học liệu riêng hoặc học liệu chung bởi admin |
| GET /progress, PUT /progress/{uuid} | Tiến độ học liệu |
| GET /word-marks, PUT /word-marks/{set}/{word} | Từ trong bộ đã thuộc |
| GET /bookmarks, PUT/DELETE /bookmarks/{uuid} | Đã lưu |
| PUT /study-sessions/{uuid}, GET /study-days | Phiên học và tổng hợp thời gian |
| PUT /practice-attempts/{uuid}, GET /practice-attempts | Lưu và xem lịch sử tự luyện |
| GET /practice-attempts/{uuid}/answers | Xem lại đáp án đã chọn |
| GET /playlists, PUT/DELETE /playlists/{uuid} | Danh sách phát |
| GET/PUT /playlists/{uuid}/items | Học liệu và thứ tự trong danh sách |
| GET/PUT /ai/settings | Tùy chọn AI |
| GET /ai/threads, PUT/DELETE /ai/threads/{uuid} | Hội thoại |
| GET /ai/threads/{uuid}/messages, PUT /ai/threads/{uuid}/messages/{uuid} | Lịch sử tin nhắn |
| GET /ai/threads/{uuid}/calls, PUT /ai/threads/{uuid}/calls/{uuid} | Tổng kết gọi thoại |

Các danh sách resource, attempt, thread, message hỗ trợ limit/offset, tối đa 200 mỗi lần. Profile được PUT cả bản đã kiểm tra, thay đổi đồng thời từ hai thiết bị hiện theo lần ghi cuối. UI chưa tự chuyển lịch sử thuộc từ cũ từ tệp vào server. Hồ sơ cục bộ cũ chỉ được nhập lần đầu khi server chưa có hồ sơ.

## Nâng cấp và giới hạn hiện có

pom.xml hiện không có Flyway runtime. flyway_schema_history trên database đang chạy dừng ở V15, các bảng gần đây được Hibernate tạo. Không sửa lịch sử hoặc đánh dấu các migration V22–V33 là đã chạy. LearnerSchemaInitializer chạy script V34 idempotent trong transaction sau Hibernate để bảng JDBC/API mới tồn tại trên cả database cũ và mới. Nếu chuyển sang Flyway đầy đủ sau này cần baseline toàn bộ schema cũ trước.

Các bảng mới có trong SQL và service JDBC, không có thêm JPA entity trùng. Không bật ddl-auto=create hoặc xóa bảng khi cập nhật. Avatar tiếp tục dùng users.avatar_url. URI file ảnh cục bộ không thể tự thành ảnh truy cập đa thiết bị nếu chưa có dịch vụ upload.

## Phần đã dọn

- Xóa LessonType vì chỉ còn khai báo enum, không có nơi dùng.
- Xóa MockJlptDataSeeder và thư mục seeder rỗng. Bộ seed này tạo 4 câu N4 hardcode, không tuân theo công tắc mock-seed, và đã được thay bằng JlptMockExamSeedInitializer cùng dữ liệu N1–N5.
- Xóa docker-compose.yml trùng nội dung cấu hình với compose.yaml. compose.yaml là cấu hình đang chạy và workflow triển khai tự chọn được file này.
- Xóa scripts/__pycache__ và thêm quy tắc ignore file pyc. Giữ script xuất Kanji, nhập bộ từ và sinh dữ liệu JLPT vì chúng dùng để tái tạo các tài nguyên hiện tại.
- Xóa các thư mục triển khai rỗng. Giữ .github/workflows, wrapper Maven và kiểm thử tích hợp.
- Giữ flyway_schema_history như lịch sử của database. Giữ các bảng grammar_*, vocab_*, jlpt_*, course_* vì có controller/service sử dụng. Các bảng workspace mới phục vụ phần UI vừa được đối chiếu.

## Quản trị dữ liệu học tập

AdminLearningController yêu cầu ADMIN cho mọi route /api/v1/admin/learning. Trang /learning của miraigo-admin quản lý học liệu dùng chung, xem số hồ sơ/lần luyện/hội thoại và tổng thời gian học theo kỹ năng trong 30 ngày. Tab tình trạng JLPT liệt kê cả đề chờ duyệt hoặc bị từ chối. Quyền duyệt nội dung vẫn thuộc LECTURER. Admin không được đọc hội thoại hoặc học liệu riêng qua danh sách này.

Thêm/sửa học liệu dùng lại learning_resources, không tạo bảng quản trị trùng. Danh mục được đóng gói trong X-P vẫn cần chuyển sang đọc API nếu muốn thay đổi trên admin xuất hiện trực tiếp ở các màn đó.

## Đợt nối X-P ngày 18/12/2026

V36 thêm 2 bảng và dữ liệu bài nghe video. LearnerSchemaInitializer chạy V36 sau V34/V35, chạy lại nhiều lần không lỗi.

| Endpoint | Chức năng |
|---|---|
| GET/PUT/DELETE /me/state/{name} | Một tài liệu JSON tiến độ cho mỗi tính năng (tên `a-z0-9-`, tối đa 200000 ký tự) |
| GET /me/saved-items, PUT/DELETE /me/saved-items/{key} | Mục đã lưu theo khóa của app: `lesson.{course}.{lesson}`, `word.{id}`, `jlpt.{id}`, `speaking.{id}`, `short.{id}`, `channel.{id}` |

Hook X-P đã chuyển sang máy chủ:

| Hook | Nơi lưu |
|---|---|
| Lộ trình Hán tự (web) | state `kanji-progress` |
| Tiến độ luyện nghe | state `listening-progress` |
| Bài học gần nhất | state `recent-lesson` |
| Nhiệm vụ trong ngày | state `daily-checklist` |
| Lịch sử quiz từ vựng | state `vocabulary-quiz-history` |
| Hội thoại AI Chat (web) | state `ai-chat-conversations`, 40 hội thoại mới nhất vừa giới hạn |
| Đã lưu, kênh đang theo dõi | saved-items |
| Thời gian học | study-sessions, study-days có sẵn |
| Bài nghe video | learning_resources skill LISTENING, khóa `listening-video-N` |

App vẫn ghi bản sao trên máy. Khi máy chủ không trả lời, app đọc bản này. Lần đọc đầu tiên đẩy tiến độ cũ trên máy lên máy chủ nếu máy chủ chưa có. Mục đã lưu cũ trên máy không được chuyển vì không liệt kê được từng khóa. Demo mode vẫn chỉ dùng dữ liệu trên máy.
