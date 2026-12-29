# Jovi 3.0.0 cho Android

Phiên bản **3.0.0** · mã **53** · Android 10 trở lên · gói **vn.jovi.assistant**

## Chọn một APK

| Tệp cài đặt | Dung lượng | Dùng khi |
| --- | ---: | --- |
| [Lite ARM64](https://github.com/lytuk5/AI/releases/download/v3.0.0/Jovi-Lite-ARM64-3.0.0.apk) | 222,3 MB | Điện thoại Android chạy hệ điều hành ARM64, ưu tiên gói nhỏ. |
| [Lite đa kiến trúc](https://github.com/lytuk5/AI/releases/download/v3.0.0/Jovi-Lite-3.0.0.apk) | 316,7 MB | Chưa rõ kiến trúc máy hoặc muốn thử trên máy ảo. |
| [Full](https://github.com/lytuk5/AI/releases/download/v3.0.0/Jovi-Full-3.0.0.apk) | 841,2 MB | Muốn cài sẵn Qwen3 để chat trên thiết bị ARM64 hoặc x86-64. |

Lệnh cơ bản trên Trang chủ dùng được ngay. Để trò chuyện tự do trên bản Lite với máy ARM64 hoặc x86-64, [tải Qwen3, 525 MB](https://github.com/lytuk5/AI/releases/download/v3.0.0-beta.11/Jovi-Qwen3-0.6B.onnx) rồi chọn **Trò chuyện AI trên máy → Nạp mô hình AI → Chọn tệp**. Chừa thêm khoảng 560 MB cho bản sao của mô hình.

Cả ba APK dùng chung mã gói, chỉ cài một bản. Nếu đã dùng Beta 25, cài đè để giữ dữ liệu. Nếu Android báo xung đột chữ ký, giữ bản cũ và sao lưu dữ liệu quan trọng trước khi cân nhắc gỡ. Tránh cài lại Beta sau khi đã nâng cấp.

Nghe nền, lưu sở thích, hỏi tiếp và tra cứu mạng là các tùy chọn. Mở khóa máy, gọi tên rồi chờ **Đang nghe** trước khi ra lệnh. Chỉ bật Trợ năng khi cần thao tác trên màn hình. Kiểm tra người nhận và nội dung trước khi xác nhận.

## Những thay đổi từ Beta 18

- **Nhận giọng nói** — Jovi lọc tiếng động ngắn, thích nghi với tiếng nền đều và thử lại khi mất quyền sử dụng mic tạm thời. Nếu hai kết quả nhận dạng trái ý nhau, ứng dụng yêu cầu kiểm tra lại. Có bốn mức chờ hết câu từ 1,4 đến 2,7 giây.
- **Gợi ý theo tình huống** — Thử “Mình muốn học 45 phút”, “Máy nóng quá” hoặc “Tôi muốn đi ngủ”. Khi hỏi lịch ngày mai, Jovi cho biết ngày và hướng dẫn mở Sổ tay. Ứng dụng chưa đọc lịch cá nhân từ dịch vụ khác.
- **Sở thích và hội thoại** — Có thể bật ghi nhớ thể loại nhạc và mức âm lượng. Tắt tính năng sẽ xóa các lựa chọn đã lưu. Trong khung nổi, có thể hỏi tiếp tối đa hai lần và sửa ý khi Jovi đang đọc về giờ, ngày, pin hoặc âm lượng.
- **Điều khiển và hiệu năng** — Hỗ trợ thêm cách gọi ứng dụng, chọn kết quả YouTube, kiểm tra quyền trước khi chạy chuỗi lệnh, xem mức mic và chuyển nhanh đến mục cài đặt. Chat AI giảm tải khi Android cảnh báo nhiệt hoặc bộ nhớ thấp.
- **Quyền riêng tư** — Cải thiện lọc OTP và nội dung nhạy cảm, kiểm tra ứng dụng xử lý cuộc gọi trước khi gọi. Khi xác nhận cuộc gọi bằng giọng nói, hãy nói rõ “Gọi đi”. Câu “goi di” thiếu dấu không còn xác nhận cuộc gọi.

## Đối chiếu giọng nói

Máy ảo Android 16, API 36, x86-64, cấu hình tiếng Việt với tên thử Luna. Đã đối chiếu SHA-256 của Lite 3.0.0 đã cài với tệp phát hành. Lượt Beta 25 trong bảng dùng bản tích hợp trước khi đóng gói lại, cùng mã 52 nhưng khác tệp Beta 25 cuối cùng. Đã thử riêng 3 câu từng bị chép thiếu trên tệp Beta 25 cuối cùng, cả 3 đều được chép đủ. Kết quả dưới đây dùng âm thanh tổng hợp đưa vào luồng xử lý của ứng dụng. Bộ mẫu này từng được dùng khi tinh chỉnh nên chưa đo được độ chính xác với người nói mới.

| Bản | Hiện khung | Đúng khi gọi rồi nói | Trong 2 giây | Bật nhầm | Đúng khi nói liền | Trong 2 giây | Chép đúng nguyên câu |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 3.0.0-beta.25 | 6/6 | 6/6 | 0/6 | 0/10 | 5/5 | 5/5 | 25/25 |
| 3.0.0 | 6/6 | 6/6 | 6/6 | 0/10 | 5/5 | 5/5 | 25/25 |

Beta 25 chạy khi máy còn biên dịch. Khi gọi rồi nói lệnh, độ trễ là 2,191–3,718 giây. Ở lượt đo cuối của 3.0.0, cùng nhóm có độ trễ 1,804–1,990 giây. Nhóm nói liền đạt 1,563–1,836 giây. Điều kiện tải máy khác nhau nên chưa tách được ảnh hưởng của từng thay đổi phần mềm.

- Nhóm gọi rồi nói kiểm tra thời điểm khung nổi xuất hiện ngoài ứng dụng và loại phản hồi. Nhóm nói liền có 5 câu có đáp án và 2 câu thăm dò riêng. Ở lượt 3.0.0, Jovi yêu cầu nói lại 2/2 mẫu thăm dò. Độ trễ tính từ khối âm thanh cuối đạt ngưỡng đến lúc khung hiện loại phản hồi tương ứng, lấy mẫu khoảng 110 mili giây một lần. Chưa đo thời điểm phát tiếng.
- Nhóm chép 25 câu kiểm tra văn bản đầu ra, không cho chạy lệnh. Beta 18 từng chép đúng 22/25. Không phát hiện hai phiên thu âm chồng nhau trong lượt thử cuối.
- Chỉ số của 6 câu và 5 câu có đáp án được báo riêng. Mẫu nhỏ chưa đủ kết luận đạt 95% nhận diện và 90% phản hồi trong 2 giây khi dùng hằng ngày.

## Kiểm tra trước phát hành

| Nội dung | Kết quả |
| --- | --- |
| Kiểm thử đơn vị Android | 927/927 trên từng cấu hình tương ứng Full, Lite và Lite ARM64 qua testDebugUnitTest. Cùng bộ thử được chạy lại cho ba cấu hình. |
| Mã máy chủ và công cụ thử | 38/38 kiểm thử Node.js, 34/34 kiểm thử Python. Máy chủ sử dụng dữ liệu thử. |
| Android Lint | Bản Full phát hành có 0 lỗi và 0 cảnh báo. Cả hai bản Lite qua lintVitalRelease. Bản Full chạy lintRelease. Gradle 9 vẫn báo có tính năng cũ cần rà soát trước khi nâng lên Gradle 10. |
| Quyền và chữ ký | Ba APK xác minh thành công bằng apksigner, zipalign và kiểm tra toàn vẹn ZIP. Đã tắt gỡ lỗi, sao lưu, lưu lượng HTTP không mã hóa và thu lại âm thanh phát của ứng dụng. Không cấu hình sẵn máy chủ AI. |
| Dùng thử Lite 3.0.0 | Trang chủ, nhập bằng nút và Enter, hỏi thời tiết khi tắt tra cứu, hỏi giờ, mã OTP giả, 4 tình huống Chat AI và 4 gợi ý theo ngữ cảnh. |
| Thử thêm trên Beta 25 | 5/5 tình huống qua kiểm tra. Xác nhận giảm âm lượng theo hai cách nói, tăng độ sáng, đề nghị mở Đồng hồ để chọn đúng ngày và trả lời cả pin lẫn giờ trong một lượt. Không gọi điện, gửi SMS hay thanh toán thật. |

Bản phát hành dùng chữ ký APK v3. Lần nâng cấp thử đầu tiên bị Android từ chối vì xung đột quyền nội bộ của AndroidX. Chuỗi chuyển khóa ký đã được chỉnh để Android nhận ra quyền từ Beta. Khóa cũ không được phép ký bản cập nhật thay thế 3.0.0. Đã nâng cấp từ Lite Beta 25 lên Lite 3.0.0 trên Android 16. Tên trợ lý Luna vẫn hiển thị sau khi nâng cấp. Tra cứu mạng và lưu lịch sử vẫn tắt. Android có thể từ chối nâng cấp từ bản được ký bằng khóa khác.

## Phạm vi cần thử tiếp

Chưa cài trực tiếp lên điện thoại ARM64 hoặc chạy suy luận Qwen3 từ bản Full 3.0.0 trên phần cứng thật. Cần đo mic vật lý theo vùng giọng, môi trường ồn, khả năng phục hồi sau cuộc gọi, mức pin, RAM và nhiệt độ khi nghe lâu. Việc điều khiển YouTube, Zalo, Messenger và TikTok còn phụ thuộc phiên bản ứng dụng và quyền được cấp. Khi máy khóa, các thao tác cần mở khóa vẫn bị chặn.

## Đối chiếu tệp

Dung lượng dùng MB thập phân. So sánh với APK gỡ lỗi Beta 18, bao gồm chênh lệch giữa cách đóng gói thử nghiệm và phát hành.

| APK | Beta 18 | 3.0.0 | Giảm |
| --- | ---: | ---: | ---: |
| Jovi-Lite-ARM64-3.0.0.apk | 231,6 MB | 222,3 MB | 9,4 MB |
| Jovi-Lite-3.0.0.apk | 335,4 MB | 316,7 MB | 18,7 MB |
| Jovi-Full-3.0.0.apk | 860,0 MB | 841,2 MB | 18,7 MB |

SHA-256 của chứng chỉ ký 3.0.0

    a2e2bce35eef5cc1c88a6f04d2b7d2f23ee4fde7e5106ca091b487381b7bc07a

SHA-256 của từng tệp cài đặt

    eb22e14a3768f2f970ec1348cff4824cbd9f98821b5d5107fd33f7aa74fada70  Jovi-Lite-ARM64-3.0.0.apk
    e3d6df8bb3316dec1162ca2dab3eb5b0b97a3135b84c4e6be0fef95a32f9b155  Jovi-Lite-3.0.0.apk
    035d394472989af4bbbdb5d44f87adc55c632699fbc700ed68654ad77761a4aa  Jovi-Full-3.0.0.apk

[Tải bản phát hành](https://github.com/lytuk5/AI/releases/tag/v3.0.0) · [Mã nguồn](https://github.com/lytuk5/AI/tree/v3.0.0) · [Quyền riêng tư](https://github.com/lytuk5/AI/blob/v3.0.0/QUYEN-RIENG-TU.md)
