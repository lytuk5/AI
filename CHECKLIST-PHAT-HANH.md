# Jovi · Checklist phát hành Google Play

Áp dụng cho gói Android `vn.jovi.assistant`. Chỉ đánh dấu khi đã kiểm tra đúng bản sẽ nộp. Ghi ngày, người kiểm tra và đường dẫn bằng chứng cạnh từng mục. Nếu không áp dụng, ghi rõ lý do.

**Bản nộp** ______  **versionCode** ______  **Commit** ______  **Kênh thử nghiệm** ______

## Sau mỗi cập nhật lớn và trước khi phát hành

- [ ] Đối chiếu [20 mục rà soát](RA-SOAT-20-MUC.md) khi đổi SDK, mô hình, quyền, máy chủ, cơ chế thu phí, đối tượng hoặc thị trường. Kiểm tra manifest hợp nhất và dữ liệu mạng trước/sau đồng ý, từ chối và thu hồi. Cập nhật nội dung và phiên bản chính sách khi thay đổi cách xử lý dữ liệu.
- [ ] Xác minh giấy phép hình ảnh, mô hình, thông tin nhà phát hành, kênh yêu cầu xóa dữ liệu, URL chính sách, thông tin cửa hàng và khai báo Play. Thử TalkBack, bàn phím, cỡ chữ lớn và tương phản ở hai giao diện.

## Lần mở đầu tiên

- [ ] Cài mới, rồi thử nâng cấp từ bản chưa có xác nhận. Trước khi vào Jovi, người dùng đọc được điều khoản, chính sách riêng tư và mục đích từng nhóm quyền. Ô đồng ý ban đầu trống. Nút **Xác nhận** bị vô hiệu hóa.
- [ ] Tích ô để bật nút, bỏ tích để khóa lại. Chỉ tích rồi thoát, nhấn Quay lại hoặc mở lại qua biểu tượng, widget, trợ lý hay chia sẻ tệp đều không cho dùng tính năng khi chưa xác nhận.
- [ ] Tích và nhấn **Xác nhận** để vào ứng dụng. Mở lại và kiểm tra trạng thái theo phiên bản chính sách. Thử cả tiếng Việt và tiếng Anh, chữ lớn và màn hình nhỏ.
- [ ] Xác nhận chính sách không cấp thay quyền Android. Thử từ chối và thu hồi từng quyền. Chỉ tính năng phụ thuộc quyền đó bị giới hạn, người dùng vẫn nhập lệnh bằng chữ được.

## Quyền và dữ liệu

- [ ] Đăng [chính sách riêng tư](QUYEN-RIENG-TU.md) tại URL công khai, bổ sung đơn vị phát hành, liên hệ, cách yêu cầu xóa và thời hạn lưu dữ liệu. Kiểm tra đường dẫn từ ứng dụng và Play Console.
- [ ] Đối chiếu biểu mẫu **An toàn dữ liệu** với bản phát hành, kể cả SDK, tra cứu mạng và máy chủ tùy chọn. Ghi dữ liệu rời máy, bên nhận, mục đích, cách bảo vệ và xóa. Kiểm tra riêng Chat AI ngoại tuyến.
- [ ] Rà soát manifest đã hợp nhất. Với [SMS](https://support.google.com/googleplay/android-developer/answer/10208820), bỏ `SEND_SMS` và mở trình soạn tin hoặc chứng minh đủ điều kiện. Nếu dựa vào vai trò mặc định, kiểm tra trước khi xin quyền và dừng gửi ngay khi mất vai trò.
- [ ] Khai báo [Trợ năng](https://support.google.com/googleplay/android-developer/answer/10964491), quay video luồng đồng ý và từ chối riêng. Kiểm tra AI không tự lập kế hoạch và thao tác qua Trợ năng.
- [ ] Kiểm tra cách dừng micro nền, thông báo đang nghe, giới hạn đọc thông báo theo ứng dụng, truy cập danh bạ và xác nhận cuộc gọi. Khai báo dịch vụ chạy ở tiền cảnh có dùng micro theo yêu cầu của Play Console.
- [ ] Hoàn thành [khai báo sức khỏe](https://support.google.com/googleplay/android-developer/answer/14738291). Giải trình riêng quyền đọc bước chân, giấc ngủ, nhịp tim và loại bỏ quyền không đủ điều kiện.
- [ ] Kiểm tra bộ lọc nội dung AI, cơ chế báo cáo câu trả lời ngay trong ứng dụng và giấy phép phân phối mô hình, giọng nói, thư viện, hình ảnh.

## Bản phát hành và hồ sơ cửa hàng

- [ ] Xác minh tài khoản nhà phát triển, quyền nộp bản và điều kiện thử nghiệm mà Play Console yêu cầu cho tài khoản này.
- [ ] Kiểm tra AAB đúng mã gói, versionCode chưa dùng, chữ ký khóa tải lên, Play App Signing và dung lượng tải theo thiết bị. Thử cài mới, cập nhật và chuẩn bị Qwen3 khi ít dung lượng.
- [ ] Chạy lại kiểm thử Android, lint và Node.js. Ghi riêng kết quả máy ảo, ARM64 thật, thiết bị trang nhớ 16 KB và dịch vụ giả lập trong [báo cáo kiểm thử](KIEM-THU.md). Thử mất mạng và hủy thao tác gọi hoặc gửi bằng dữ liệu thử.
- [ ] Kiểm tra tên, biểu tượng, mô tả, ảnh chụp đúng bản nộp, email hỗ trợ, website và thông tin liên hệ cần thiết. Cung cấp hướng dẫn xét duyệt và tài khoản thử nếu có phần yêu cầu đăng nhập.
- [ ] Hoàn tất các mục áp dụng trong **Nội dung ứng dụng**, gồm độ tuổi, đối tượng, xếp hạng nội dung, quảng cáo và quyền truy cập. Đối chiếu khai báo lần cuối với bản cài từ kênh thử nghiệm trước khi gửi xét duyệt.
