# Đội phát triển Jovi gồm 19 trợ lý trong Codex

Mở thư mục gốc chứa `settings.gradle` và `.codex` trong Codex. Khi dự án được tin cậy, bắt đầu một phiên mới. Gọi tên từng thành viên trong yêu cầu để Codex phân công việc. Các thành viên này hỗ trợ phát triển và kiểm thử mã nguồn. Chúng không chạy trên điện thoại sau khi cài APK.

## Gọi đội AI và ứng dụng di động

Trong phiên Codex mới ở thư mục gốc của Jovi, gõ `$jovi-ai-mobile` rồi mô tả mục tiêu. [Quy trình của đội](../.agents/skills/jovi-ai-mobile/SKILL.md) phân công tám thành viên theo nhiệm vụ. Phiên chính tổng hợp kết quả và tích hợp thay đổi. Các vai trò còn lại hỗ trợ khi cần.

> $jovi-ai-mobile Đánh giá câu “Jovi ơi, hôm nay là thứ mấy?” khi ngoại tuyến. Kiểm tra riêng từ gọi, nội dung câu trả lời và thời gian phản hồi. Chỉ báo cáo, giữ nguyên mã nguồn.

> $jovi-ai-mobile Cải thiện tốc độ mở Chat AI trên Android cấu hình thấp. Đo trước và sau trên cùng thiết bị, kiểm tra hủy khi đang nạp mô hình và chạy lại kiểm thử liên quan.

Nếu Codex chưa hiện tên đội, kiểm tra đã mở đúng thư mục có `.agents/skills` và `.codex/agents`. Cũng có thể gọi bằng lời “Dùng đội Jovi AI Mobile” kèm đường dẫn tới quy trình trên.

[Xem kết quả kiểm tra cấu hình và thử giọng nói trên máy tính](kiem-tra-jovi-ai-mobile.md).

## Tám nhóm phụ trách Jovi 4.0

Các nhóm dùng chung những trợ lý chuyên môn sẵn có. Điều phối và phản biện độc lập tách riêng. Các cấu hình này chỉ phục vụ phát triển trong Codex.

| Nhóm | Trợ lý chính | Việc cần bàn giao |
| --- | --- | --- |
| 01 · Kiến trúc | [jovi_architecture](agents/jovi_architecture.toml) | Luồng dữ liệu, chủ sở hữu mic, quyền thực thi và trình tự tích hợp |
| 02 · Âm thanh | [jovi_acoustics](agents/jovi_acoustics.toml) | Độ ồn, đoạn ngừng, chốt câu và trường hợp bỏ sót |
| 03 · Nhận diện | [jovi_voice](agents/jovi_voice.toml) và jovi_vietnamese | Lời chép, đổi ý, đối chiếu và xác nhận |
| 04 · Trí tuệ | [jovi_local_ai](agents/jovi_local_ai.toml) và jovi_research | So sánh mô hình, kho trích dẫn và tính toán |
| 05 · Hội thoại | [jovi_dialogue](agents/jovi_dialogue.toml) và jovi_privacy | Hỏi tiếp, tắt ngữ cảnh và xóa phiên |
| 06 · Android | [jovi_android](agents/jovi_android.toml) và jovi_performance | APK, RAM, mic và kiểm tra điện thoại |
| 07 · Kiểm thử | [jovi_qa](agents/jovi_qa.toml) và jovi_device | Hồi quy và mô phỏng thao tác có rủi ro |
| 08 · Phản biện | [jovi_reviewer](agents/jovi_reviewer.toml) và jovi_mobile_ux | Thử độc lập, đối chiếu tiêu chí và nêu giới hạn |

Sau mỗi nhóm thay đổi, nhóm 07 chạy lại các bài bị ảnh hưởng. Nhóm 08 kiểm tra độc lập các tuyên bố trước khi nhóm 01 tổng hợp kết quả. Báo rõ các phép đo chưa có trên thiết bị thật.

## Các trợ lý chuyên môn

| Thành viên | Phạm vi |
| --- | --- |
| [`jovi_ai_eval`](agents/jovi_ai_eval.toml) | Thiết kế phép thử độc lập, đo chất lượng AI tiếng Việt và phân loại lỗi từ câu hỏi đến hành động. |
| [`jovi_mobile_ux`](agents/jovi_mobile_ux.toml) | Giao diện Compose, thao tác một tay, bàn phím, chữ lớn và khả năng tiếp cận. |
| [`jovi_performance`](agents/jovi_performance.toml) | Dung lượng APK, bộ nhớ, thời gian phản hồi và giải phóng tài nguyên. |
| [`jovi_vietnamese`](agents/jovi_vietnamese.toml) | Hiểu tiếng Việt có dấu và không dấu, câu tiếp nối và các trường hợp dễ nhầm. |
| [`jovi_android`](agents/jovi_android.toml) | Phụ trách giao diện, quyền Android, vòng đời ứng dụng và tích hợp tính năng Jovi. |
| [`jovi_voice`](agents/jovi_voice.toml) | Phụ trách nhận dạng giọng nói, từ khóa Jovi Jovi, xử lý tiếng Việt và hội thoại xác nhận. |
| [`jovi_device`](agents/jovi_device.toml) | Phụ trách quyền truy cập từng ứng dụng, Trợ năng, cuộc gọi, tin nhắn và thao tác trên màn hình. |
| [`jovi_research`](agents/jovi_research.toml) | Phụ trách phân loại câu hỏi, tìm nguồn trên mạng, lọc kết quả và tổng hợp câu trả lời có dẫn nguồn. |
| [`jovi_backend`](agents/jovi_backend.toml) | Phụ trách dịch vụ Node.js, tích hợp mô hình AI, API tìm kiếm và kiểm thử máy chủ. |
| [`jovi_qa`](agents/jovi_qa.toml) | Rà soát độc lập về quyền riêng tư, bảo mật, lỗi hồi quy và độ tin cậy trên Android lẫn máy chủ. |
| [`jovi_local_ai`](agents/jovi_local_ai.toml) | Kiểm tra Chat AI Qwen, chất lượng tiếng Việt và tài nguyên trên thiết bị. |
| [`jovi_acoustics`](agents/jovi_acoustics.toml) | Kiểm tra chất lượng âm thanh, thời điểm kết thúc câu và độ chính xác khi có tiếng ồn. |
| [`jovi_accessibility`](agents/jovi_accessibility.toml) | Kiểm tra đánh thức ngoài ứng dụng, thao tác trợ năng và khả năng dùng bằng giọng nói. |

## Đội pháp lý và chính sách ứng dụng

| Thành viên | Phạm vi |
| --- | --- |
| [`jovi_legal_vn`](agents/jovi_legal_vn.toml) | Rà soát pháp luật Việt Nam về ứng dụng, trí tuệ nhân tạo và thủ tục phát hành. |
| [`jovi_privacy`](agents/jovi_privacy.toml) | Rà soát luồng dữ liệu, quyền Android, điều khoản sử dụng và cách xin hoặc rút đồng ý. |
| [`jovi_store_policy`](agents/jovi_store_policy.toml) | Rà soát điều kiện của Google Play, dịch vụ AI và quyền phân phối tài sản. |

Các tác nhân hỗ trợ rà soát và lập danh sách việc cần xác minh. Người phát hành chịu trách nhiệm xác nhận thông tin thực tế, hồ sơ và quyết định phân phối.

## Ví dụ giao việc

> Giao jovi_local_ai thử hội thoại tiếng Việt khi không có mạng, jovi_backend thử phản hồi Gemini bằng dữ liệu mẫu. Giao jovi_privacy đối chiếu các luồng dữ liệu, jovi_legal_vn rà thủ tục Việt Nam và jovi_store_policy kiểm tra điều khoản nhà cung cấp. Tổng hợp kết quả theo mức độ ưu tiên, nêu rõ phần chưa xác minh.

> Hãy dùng đội Jovi để kiểm tra lệnh “Đọc tin nhắn mới nhất”. Giao jovi_voice kiểm tra nhận dạng và xác nhận, jovi_device kiểm tra quyền đọc và ứng dụng bị chặn, jovi_android kiểm tra việc hủy trên giao diện. Sau khi tích hợp, giao jovi_qa rà soát độc lập. Dùng tin nhắn giả và báo rõ kết quả trên máy ảo và phần cần thử trên máy thật.

> Giao jovi_research đánh giá nguồn trả lời câu “Vì sao trời mưa?” và jovi_backend kiểm tra phản hồi khi máy chủ hết thời gian chờ. Chia tệp trước khi sửa. Nhờ jovi_qa kiểm tra rằng câu hỏi chứa mã OTP không được đưa lên mạng.

## Phối hợp

Codex ở phiên chính thống nhất tiêu chí nghiệm thu, phân công mỗi tệp cho một người sửa tại một thời điểm và tích hợp kết quả. Khi cần kiểm tra toàn bộ, chạy ở thư mục gốc trên Windows với JDK 21, Android SDK 36.1 và Node.js đã cài.

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
node --test server/*.test.mjs
```

Khi báo cáo, tách kết quả từ kiểm thử tự động, thao tác trên máy ảo và phép thử trên điện thoại thật. Ghi rõ dịch vụ mạng nào dùng dữ liệu giả và dịch vụ nào đã truy vấn trực tiếp.

Xem [hướng dẫn cấu hình tác nhân của Codex](https://developers.openai.com/codex/subagents/).

## Quy trình kiểm tra AI và ứng dụng di động từ Beta 11

1. Giao jovi_vietnamese và jovi_local_ai lập bảng câu mẫu. Ghi câu nào cần trả lời ngay trên máy, câu nào cần mô hình và câu nào chỉ được tra mạng sau khi đồng ý.
2. Giao jovi_android, jovi_mobile_ux và jovi_voice kiểm tra từ giao diện đến khi nhận phản hồi. Giao jovi_privacy và jovi_device rà các thao tác có quyền nhạy cảm.
3. Giao jovi_research và jovi_backend kiểm tra nguồn, hủy truy vấn và mất kết nối. Giao jovi_performance so sánh APK đầy đủ và Lite, đo trên cùng thiết bị.
4. Giao jovi_qa chạy bộ kiểm thử độc lập theo [quy trình máy ảo](../qa/README.md). Khi dự định phát hành, bổ sung hai vai trò rà soát pháp lý và chính sách cửa hàng.

Ví dụ yêu cầu trong Codex

> Dùng đội Jovi kiểm tra câu “Mai ở TP.HCM có mưa không” từ Trang chủ và Chat AI. Kiểm tra khi tắt mạng, khi bật tra cứu và khi đổi ý. Chạy lại trên bản Lite chưa nạp mô hình. Chỉ kết luận theo những gì đã kiểm tra.
