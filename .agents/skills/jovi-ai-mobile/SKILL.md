---
name: jovi-ai-mobile
description: "Điều phối đội AI và ứng dụng di động của Jovi khi người dùng gọi đội Jovi AI Mobile hoặc muốn phối hợp nhiều chuyên gia để đánh giá, xây dựng hay cải tiến AI trên Android, nhận diện giọng nói và trải nghiệm di động."
---

# Đội AI và ứng dụng di động Jovi

Phiên Codex chính điều phối công việc và chịu trách nhiệm tích hợp. Làm việc ở thư mục chứa `settings.gradle`. Đọc yêu cầu mới nhất, phạm vi thay đổi của người dùng và `git status --short` trước khi giao việc. Giữ đúng phạm vi yêu cầu, đặc biệt khi người dùng chỉ muốn đánh giá.

## Phân công

Các vai trò nằm trong `.codex/agents/<tên>.toml`. Dùng đúng tên vai trò khi gọi trợ lý. Chọn những thành viên cần cho nhiệm vụ, có cả góc nhìn AI và Android khi thay đổi đi qua hai phần này.

| Thành viên nòng cốt | Việc phụ trách | Kết quả cần bàn giao |
| --- | --- | --- |
| `jovi_architecture` | Thiết kế và kết nối các thành phần | Luồng dữ liệu, ranh giới quyền và thứ tự tích hợp |
| `jovi_local_ai` | Mô hình trên máy, tri thức và hội thoại | Hành vi khi có hoặc thiếu mô hình, câu trả lời có căn cứ |
| `jovi_ai_eval` | Đánh giá chất lượng AI độc lập | Ca thử, kết quả đối chứng, phân tích câu sai |
| `jovi_voice` | Nhận dạng, từ gọi và lệnh nói | Ca nhận nhầm, bỏ sót, hủy và trả mic |
| `jovi_android` | Tích hợp ứng dụng Android | Thay đổi mã, quyền và vòng đời màn hình |
| `jovi_mobile_ux` | Trải nghiệm trên điện thoại | Luồng sử dụng, trạng thái chờ, lỗi và cách khôi phục |
| `jovi_performance` | Tốc độ và tài nguyên | Chi phí nạp, độ trễ, RAM và dung lượng có thể đo |
| `jovi_qa` | Kiểm thử chéo sau tích hợp | Hồi quy, lỗi còn mở và bằng chứng kiểm tra |

Khi cần, mời thêm chuyên gia từ [.codex/README.md](../../../.codex/README.md). Dùng `jovi_acoustics` cho tiếng ồn, `jovi_vietnamese` cho ngữ nghĩa tiếng Việt, `jovi_privacy` cho dữ liệu nhạy cảm và `jovi_backend` cho API máy chủ.

## Cách làm

1. Chốt mục tiêu, ví dụ đầu vào, hành vi mong đợi và phương pháp kiểm tra. Với lỗi, tái hiện trước khi sửa nếu có thể. Đối chiếu bản dựng trong `app/build.gradle` với biến thể đang thử.
2. Giao các phần độc lập song song khi công cụ cho phép. Mỗi nhiệm vụ có một người phụ trách, danh sách tệp được sửa, tiêu chí đạt và cách kiểm tra. Để một người tích hợp tệp dùng chung. Nếu thiếu công cụ phân công, đọc cấu hình vai trò cần thiết, thực hiện lần lượt và nói rõ phần nào chưa được kiểm tra độc lập.
3. Dùng dữ liệu giả. Giữ nguyên cơ chế xin quyền, lựa chọn dùng mạng và xác nhận thao tác. Mô phỏng việc gọi điện, gửi tin và thay đổi dữ liệu cá nhân. Không đưa âm thanh riêng tư, nội dung hội thoại thật hay khóa vào báo cáo.
4. Tích hợp theo phụ thuộc rồi giao `jovi_qa` kiểm tra lại phần đã ghép. Chọn bài phù hợp trong [hướng dẫn QA](../../../qa/README.md) và [kiểm thử giọng nói](../../../qa/voice25/README.md). Với Java/Kotlin, ví dụ chạy `./gradlew.bat -PjoviMini=true -PjoviArm64=true :app:testDebugUnitTest` trên Windows từ gốc dự án. Với tính năng cần mô hình, kiểm tra cả biến thể có mô hình nếu có. Phân biệt máy tính, máy ảo và điện thoại thật.
5. Trả một báo cáo tiếng Việt gồm kết quả chính, tệp thay đổi, cách tái hiện, số ca đạt trên tổng số và phần chưa kiểm chứng. Phân biệt trả lời đúng, kích hoạt từ gọi đúng và thực hiện lệnh an toàn. Chỉ kết luận mức cải thiện khi có số liệu so sánh phù hợp.
