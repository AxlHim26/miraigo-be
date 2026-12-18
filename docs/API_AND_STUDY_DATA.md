# Kiểm tra API X-P và dữ liệu học tập

Đối chiếu source ngày 18/12/2026. Có API trong backend chưa đồng nghĩa mọi màn hình đã đọc API đó.

| Phần | Nội dung web/app | Tiến độ/lịch sử |
|---|---|---|
| Từ vựng | API bộ từ và từ trong bộ; mobile có thêm API khóa từ vựng và SRS | Dấu từ đã thuộc và SRS có API; một số luồng còn bộ lưu cục bộ |
| Ngữ pháp | Các màn chính còn import grammar/data/catalog. Backend có giáo trình, chương và GET /api/v1/grammar/catalog mới | use-grammar-study còn createStudyStorage |
| Video khóa học | Danh sách/cây khóa học gọi API. Backend rỗng thì không tự đổi sang khóa mẫu ở chế độ thật | use-course-learning còn lưu cục bộ, recent-lesson đã có API state |
| Luyện nghe | Nhiều bài đóng gói trên app và listening-video-mock trên web | use-listening-progress đã dùng API state, có bản sao dự phòng trên thiết bị |
| Luyện đọc | Thư viện đóng gói, các công cụ tạo/giải thích bài gọi API | Cần tiếp tục đối chiếu từng đường dẫn bài và bộ lưu trước khi coi là đồng bộ hoàn toàn |
| JLPT | Danh sách đề, bắt đầu bài, thời gian, lưu đáp án, nộp bài, kết quả và lịch sử có API | Có database; các đường dẫn preview vẫn phục vụ xem trước |
| Hán tự | Nội dung cơ bản đóng gói, map/nhận diện có API | Web có API state cho tiến độ |
| AI chat | Sinh câu trả lời qua dịch vụ AI/backend tùy cấu hình | Web chat có API state; use-ai-workspace trên app còn lưu cục bộ |

## Bộ dữ liệu bổ sung

study/catalog.json lấy từ 108 mẫu trong danh mục ngữ pháp X-P, bao gồm cấu trúc, ý nghĩa và ví dụ, cùng 1.500 từ ghép có cách đọc và trường nghĩa tiếng Việt trong kho miraigo-fe/data/kanji. Không dùng tài khoản/bộ từ riêng trong vocabulary-db.json.

Từ ghép tham khảo được tạo thành 15 bộ từ công khai. Chúng không được gán JLPT chỉ dựa trên chữ Hán cấu thành. Các khóa từ vựng tương ứng dùng cấp GENERAL. Các bộ từ công khai không có chủ sở hữu đang có trên database cũng được sao chép sang vocab_courses/vocab_entries để API SRS của app có dữ liệu.

Đây là nội dung tái sử dụng từ dự án, chưa được thẩm định ngôn ngữ toàn bộ. Các bản dịch có sẵn có thể cần giảng viên hiệu đính. Không ghi đè nội dung đã sửa và không xóa dữ liệu học viên. Bộ nhập giữ nguyên các bản ghi cùng mã/tên/cách đọc, chạy trong transaction với advisory lock. Test tích hợp kiểm tra chạy lại không tăng số bản ghi.

Tạo lại snapshot bằng node scripts/export_study_catalog.cjs từ thư mục backend, khi hai repo FE/X-P và dependency TypeScript của X-P có mặt. Runtime backend chỉ cần JSON đã lưu trong repo. StudyCatalogSeedInitializer tự nhập khi khởi động sau bước tạo schema.

Ngữ pháp được nhập vào grammar_books → grammar_chapters → grammar_points → grammar_examples. Bản nội dung có ID chuỗi của X-P, cách đọc ví dụ và tags cũng được giữ trong learning_resources.content để API catalog và admin dùng. Giữ ID chuỗi giúp tiến độ hiện tại tiếp tục tham chiếu đúng mẫu khi UI chuyển sang API.

Việc nhập database không tự thay các import danh mục trong UI. Chưa coi toàn bộ web/app đã nối API. Nếu chạy development, EXPO_PUBLIC_DEMO_MODE cần false để API client thực sự gọi máy chủ.

## Kết quả xác minh local trước đợt bổ sung bộ cốt lõi

Sau nhập, PostgreSQL có 5 giáo trình, 60 chương, 108 mẫu ngữ pháp và 242 ví dụ. Kho từ có 34 khóa/bộ từ và 1.584 từ ở mỗi mô hình API. Đây là cùng nội dung được phục vụ cho thư viện bộ từ trên web và thư viện khóa từ/SRS trên app, không phải 3.168 từ khác nhau.

14 kiểm thử tích hợp đã qua, gồm kiểm tra nhập lại không tăng số bản ghi. Đã gọi API local thật và xác nhận grammar-books trả 5 giáo trình, vocab/courses trả 34 khóa, vocab/sets?community=true trả 34 bộ, grammar/catalog trả 108 mẫu. Chưa thực hiện thao tác trực tiếp trên điện thoại hoặc trình duyệt trong lượt này.

## Bổ sung trực tiếp các bộ cốt lõi

study/core-vocabulary.json bổ sung vào các ID vocab-n5-core đến vocab-n1-core đang được thanh bên X-P liên kết. Danh sách đầu vào có 128 mục N5 và 60 mục cho mỗi cấp còn lại. Bộ nhập so sánh từ và cách đọc, giữ ID/mục người dùng đã có, tăng phiên bản/ngày cập nhật chỉ khi thêm từ. Nội dung mới được đồng bộ sang thư viện khóa từ/SRS như các bộ công khai khác.

Nghĩa tiếng Việt và 57 câu ví dụ được biên soạn riêng. Nhóm N3–N1 tham khảo cách học theo từ loại và nhóm nghĩa của dòng Mimikara, không phải bản chép hoặc danh sách đầy đủ theo đúng một ấn bản. Phân cấp là định hướng luyện tập, chưa được đối chiếu từng mục với sách. Thông tin tham khảo chỉ nằm trong tài liệu kỹ thuật, không đưa tên sách vào tiêu đề, mô tả hoặc dữ liệu trả về UI từ vựng.

Tham khảo về dòng sách từ vựng N3/N2/N1 và cách phân loại theo từ loại/nghĩa tại https://ci.nii.ac.jp/ncid/BB01573615 và thông tin của nhà xuất bản https://nj.alc.co.jp/entry/20241120-mimikara. Với yêu cầu bám sát từng bài/ấn bản, cần đối chiếu tiếp tài liệu cụ thể.

Xác minh sau khi cập nhật backend local: API trả N5 128 từ, N4 60, N3 60, N2 63 và N1 65; wordCount trùng số phần tử danh sách ở cả năm bộ. N2/N1 giữ thêm các mục có sẵn. Trình duyệt tại localhost:3001/vocabulary/sets/vocab-n5-core đã hiển thị 128 từ và nội dung mới sau tải lại. 14 kiểm thử tích hợp tiếp tục qua; chưa kiểm tra trực tiếp trên điện thoại.
