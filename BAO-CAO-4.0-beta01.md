# Jovi 4.0.0-beta01

Bản thử Android · mã 54 · 30/12/2026

**Có thể thử trên máy riêng. Chưa đủ bằng chứng để phát hành chính thức hoặc xác nhận mức 8,5/10.** Tiếng xì liên tục vẫn làm sai lời chép. Chưa có điện thoại thật để kiểm tra mic, thời gian phản hồi, pin và nhiệt.

## Cài và thử

Chỉ chọn một APK. Yêu cầu Android 10 trở lên. APK debug dùng mã gói vn.jovi.assistant và chữ ký khác bản 3.0.0 phát hành. Android có thể từ chối cập nhật. Dùng thiết bị thử, giữ nguyên dữ liệu bản đang dùng. Không gửi khóa ký trong gói mã nguồn.

| Bản | Dung lượng | Cách dùng |
| --- | --- | --- |
| Full Universal | 862,9 MB | Sẵn 0.6B, lần đầu cần thêm khoảng 560 MB. |
| Lite ARM64 | 234,5 MB | Dành cho Android ARM64. Nhập mô hình khi cần chat tự do. |
| Lite Universal | 338,3 MB | Dùng nếu chưa rõ kiến trúc. Chat tự do cần ARM64 hoặc x86-64. |

Để dùng bộ tính và những câu có trong kho, mở **Trò chuyện AI trên máy**. Trên bản Lite có thể thử ngay khi chưa nạp mô hình. Bộ điều khiển thiết bị nằm trên Trang chủ. Chat chỉ trả lời bằng văn bản.

Trong **Trò chuyện AI trên máy → Quản lý mô hình AI**, chọn kích cỡ rồi chọn **Chọn tệp** nếu cần. Gói 0.6B dùng Jovi-Qwen3-0.6B.onnx. Gói 1.7B dùng Jovi-Qwen3-1.7B.onnx. Gói 4B dùng Jovi-Qwen3-4B.onnx.data. Chừa lần lượt khoảng 560, 1.460 hoặc 2.940 MB ngoài tệp đã tải. Máy phải còn đủ RAM trống khi sinh câu trả lời. Nếu máy báo thiếu RAM, chọn lại 0.6B. Gỡ dữ liệu AI trong ứng dụng chỉ xóa bản sao riêng. Nếu đã có 0.6B, nên thử 1.7B trước khi cân nhắc 4B.

## 1. Thu âm

Mic cập nhật mức nền trong khi thu, lọc tiếng ù và điều chỉnh tín hiệu nhỏ trước khi giải mã. Silero VAD cho phép chờ thêm khi người dùng nói tiếp. Hết thời gian mà câu chưa kết thúc thì hủy. Giữ riêng bản âm thanh cho Vosk để đối chiếu. Trong thử nghiệm riêng trên máy tính, bộ nhận dạng chép đúng nguyên văn 17/25 câu có tiếng xì trước khi qua RNNoise và 8/25 câu sau lọc. Vì vậy bản thử không dùng RNNoise. Silero phát hiện tiếng nói trong 175/175 lượt thử riêng và không kích hoạt với 56 mẫu chỉ có nhiễu. Phép thử này dùng bộ nhận dạng độc lập, không so sánh trực tiếp với bảng đo APK dưới đây.

| Âm thanh | Chốt câu | Khớp lời | Mục tiêu |
| --- | --- | --- | --- |
| Rõ | 25/25 | 25/25 (100%) | 100% |
| Rất nhỏ | 25/25 | 22/25 (88%) | ≥ 92% |
| Rất nhỏ · thử lại | 25/25 | 23/25 (92%) | ≥ 92% |
| Ù từ đầu | 25/25 | 24/25 (96%) | ≥ 96% |
| Xì liên tục | 25/25 | 21/25 (84%) | ≥ 90% |
| Ù muộn | 25/25 | 23/25 (92%) | Chốt ≥ 96% |

Mỗi lượt phát lại cùng 25 câu tổng hợp qua bộ xử lý của APK Full trên máy ảo Android 16 x86-64. Bộ thử gọi trực tiếp luồng nhận dạng, không thực thi các lệnh phát lại. Cột khớp lời so sánh văn bản sau bước xử lý lệnh của ứng dụng với câu gốc. Câu viết tắt và câu cần xem lại đều không tính đúng. Với ù muộn, chỉ tiêu đặt ra là chốt câu. Đã chốt đủ 25 câu nhưng còn hai câu chép khác bản gốc. Kết quả này chưa đo được đường thu từ mic thật.

Giọng rất nhỏ có hai kết quả trống ở lần đầu khi máy còn chạy việc khác. Lần cuối khớp 23/25. Với tiếng xì, khớp 21/25 so với 19/25 trước đó. Cần ít nhất 23/25 để đạt mục tiêu 90%. Các lỗi còn lại tập trung ở lệnh đèn pin và câu hỏi pin. Không tự đoán lệnh từ từ khóa gần giống.

## 2. Nhận dạng và xác nhận

Zipformer chép câu tiếng Việt trên thiết bị hỗ trợ. Vosk đối chiếu khi cần. Đã bổ sung tên ứng dụng, địa danh và cách nói vùng miền. Thử câu “Mở YouTube, à không, mở Facebook”. Jovi phải giữ Facebook, chờ xác nhận riêng và không được chạy lại khi xác nhận lần hai. Các bài thử còn kiểm tra phủ định, tin nhắn có chứa câu lệnh, câu xác nhận dạng câu hỏi, đổi người nhận và hết hạn.

| Miền | Số tiếng | Lỗi gốc | Có ù | Có xì |
| --- | --- | --- | --- | --- |
| Bắc | 662 | 6,19% | 6,65% | 11,03% |
| Trung | 466 | 10,52% | 10,52% | 12,45% |
| Nam | 507 | 8,09% | 8,28% | 11,64% |

Đo riêng Zipformer trên máy tính bằng 24 đoạn tiếng nói từ tập test ViMD của nguyendv02/ViMD_Dataset, mỗi miền 8 mẫu, mỗi mẫu thử 3 điều kiện. Nguồn dữ liệu từ huggingface.co/datasets/nguyendv02/ViMD_Dataset. Chỉ số là tổng số lần thêm, bớt hoặc thay tiếng chia cho tổng số tiếng tham chiếu đã chuẩn hóa. Thấp hơn là tốt hơn. Đây là mẫu thăm dò. Không suy rộng cho cả vùng hoặc dùng để dự đoán tỷ lệ chạy đúng lệnh. Chỉ lưu số đo trong gói bàn giao.

## 3. Mô hình, kiến thức và tính toán

| Qwen3 | Đúng | RAM đỉnh MiB | Token đầu (s) | Token/s |
| --- | --- | --- | --- | --- |
| 0.6B | 12/32 | 976 | 2,22 | 18,44 |
| 1.7B | 23/32 | 2112 | 7,31 | 5,14 |
| 4B | 22/32 | 3375 | 8,32 | 4,34 |

Đo trên CPU máy tính Windows, mỗi mô hình trả lời một lần cho mỗi câu. Các số thời gian và tốc độ là trung vị. RAM bao gồm tiến trình đo. Tải nền khác nhau. 1.7B hơn 4B một câu trên tập nhỏ. Chưa có cơ sở đổi mặc định 0.6B trên mọi máy. Các điểm trên chỉ đo mô hình tự trả lời.

**0.6B** đã sinh lời chúc sinh nhật trên máy ảo. **1.7B** đã nhập qua trình chọn tệp Android, kích hoạt và sinh câu trả lời trên máy ảo. Đã thử gỡ bản sao riêng. Công cụ kiểm thử giao diện bị ngắt giữa lượt. Kiểm tra lại trên cùng phiên cho thấy câu trả lời đã hoàn thành. **4B** đã nhập và kích hoạt. Máy ảo cấu hình 5 GB báo thiếu RAM khi gửi câu hỏi và giữ nguyên câu hỏi để thử lại. Chưa xác nhận 4B sinh được văn bản trên Android. Sau khi ghi nhận thông báo thiếu RAM, người kiểm thử mở lại trình quản lý để gỡ gói này. Kịch bản đang chờ câu trả lời ghi nhận lỗi khi màn hình chat đã đóng. Đã thử gỡ bản sao riêng.

Bộ tính xử lý “15% của 80.000 đồng” thành 12.000 đồng, số đọc bằng lời và các bài toán phân số có cấu trúc được hỗ trợ. Nếu biết 4/7 trong 42 người lái ô tô, có thể tính 18 người không lái ô tô. Không đủ dữ kiện để kết luận 18 người đi xe máy.

Kho ngoại tuyến nhỏ dùng mẫu câu để truy xuất dữ kiện kèm tên nguồn. Yêu cầu diễn giải có thể dùng dữ kiện đó làm ngữ cảnh cho Qwen và tách rõ phần mô hình viết. Câu tự do ngoài kho vẫn có thể sai. Chat ngoại tuyến không có dữ liệu trực tiếp. Dùng tính năng tra cứu riêng trên Trang chủ khi đã cho phép mạng.

## 4–5. Hội thoại và tài nguyên

Đã thử hỏi thủ đô Việt Nam, tính 125 × 8, hỏi cách tính rồi hỏi “Thành phố đó thuộc miền nào?”. Ứng dụng trả về Hà Nội thuộc miền Bắc. Đã thử Chat mới và tắt Ngữ cảnh. Giới hạn bốn cặp hỏi đáp kèm tối đa ba chủ đề cũ. Lượt bị nhận diện là nhạy cảm không được dùng lại. Tránh nhập mật khẩu và mã xác thực vì bộ lọc có thể bỏ sót.

Chỉ nạp mô hình khi cần sinh văn bản. Có kiểm tra dung lượng, mã SHA-256 của tệp, mức RAM trống và trạng thái nhiệt. Phiên cũ được giải phóng khi đóng hoặc xóa hội thoại. Cần thử chuyển đổi giữa mic, đánh thức và Chat trên điện thoại thật để đánh giá xung đột tài nguyên.

## 6–8. Phân công và nghiệm thu

Đã cấu hình tám nhóm công việc phát triển trong .codex/README.md. Các mốc 3.1 đến 3.6 được gộp vào bản 4.0 thử nghiệm. Chưa phát hành các mốc riêng.

**2.487/2.487 kiểm thử đơn vị Android đạt**, gồm 1.100 biến thể đổi ý giữa 11 ứng dụng. So với mốc 933, có thêm 1.554 trường hợp. Có đủ 927 tên trong XML gốc và 6 bài trong các tệp kiểm thử đã sửa trước lần ghi nhận mốc 933. Sáu tên này được đối chiếu gián tiếp qua mã nguồn và thời điểm sửa, vì mốc 933 chỉ lưu tổng số. Xem test-groups.txt trong gói kết quả. Công cụ chạy thử giọng nói đạt 19/19 bài kiểm tra. Máy chủ đạt 38/38 bài. Kiểm tra riêng tư manifest phát hành đạt. Android Lint debug có 0 lỗi và 1 khuyến nghị dùng SharedPreferences.edit của KTX.

Các bài mô phỏng xác nhận nhạy cảm đều đạt. Không gọi điện hay gửi tin nhắn thật. Cần kiểm tra tiếp bằng dữ liệu thử trên điện thoại cấu hình thấp, vừa và cao. Với mỗi máy, cần ghi RAM trống, độ trễ, nhiệt và pin khi chat, thử giọng ba miền, chuyển qua lại giữa các chế độ mic, từ chối lệnh khi sửa ý và kiểm tra khi tắt mạng.

## Chạy lại

Tại thư mục dự án trên Windows, chạy .\gradlew.bat :app:testDebugUnitTest :app:verifyJoviReleasePrivacy :app:assembleDebug cho bản Full. Thêm -PjoviLite=true cho bản Lite và -PjoviArm64=true để giới hạn ARM64. Cần Android SDK và Internet ở lần chuẩn bị thư viện, mô hình. Dữ liệu PCM thử giọng nằm ngoài mã nguồn. Xem quy trình trong qa/voice25/README.md.
