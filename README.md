# Jovi 1.6.1 beta

Jovi là trợ lý tiếng Việt và tiếng Anh cho Android 10 trở lên. Bạn có thể ra lệnh bằng giọng nói hoặc chọn **Nhập lệnh**. Bản APK thử nghiệm có sẵn hai mô hình nhận giọng nói và tra cứu được kiến thức, thời tiết mà không cần khóa API.

[**Tải APK Jovi 1.6.1 beta**](https://github.com/lytuk5/AI/releases/download/v1.6.1-beta/Jovi-1.6.1-beta.apk) · [Chi tiết bản phát hành và mã SHA-256](https://github.com/lytuk5/AI/releases/tag/v1.6.1-beta)

Bản thử nghiệm dùng chữ ký Android Debug. Nếu cập nhật từ 1.6.0, vào **Mở cài đặt → Quyền đọc và điều khiển** để chọn lại từng ứng dụng.

## Bắt đầu trên điện thoại

1. Cài APK trên máy Android của bạn rồi mở **Jovi → Mở cài đặt**. Nếu Android báo xung đột chữ ký với bản cũ, hãy giữ dữ liệu và kiểm tra nguồn bản cũ trước khi quyết định gỡ.
2. Trong **Quyền truy cập ứng dụng**, kiểm tra danh sách. Bỏ chọn các ứng dụng riêng tư và mọi ứng dụng tài chính còn hiển thị. Nhấn **Lưu**. Tiếp theo, vào **Quyền đọc và điều khiển**. Chọn từng nhóm quyền, đánh dấu ứng dụng cần dùng và lưu. Khi nâng cấp từ 1.6.0, hãy cấp lại các quyền chi tiết này.
3. Bật **Nghe “Jovi Jovi” khi mở khóa**. Cho phép micrô, thông báo và bật **Điều khiển giọng nói Jovi** trong Trợ năng Android. Quyền Trợ năng cho phép đọc nội dung và thao tác trên cửa sổ ứng dụng nên chỉ cấp cho bản bạn tin cậy.
4. Muốn gọi lúc màn hình tắt, bật thêm **Nghe “Jovi Jovi” khi tắt màn hình**. Quay lại Jovi và kiểm tra thông báo nghe nền. Lần đầu cần chờ giải nén mô hình.
5. Về màn hình chính. Nói **“Jovi Jovi”**, đợi khung ở góc trên hiện **Đang nghe…** rồi nói **“Mở Đồng hồ”**. Thử **“Pin còn bao nhiêu?”** để nghe kết quả ngay. Nói **“Hẹn giờ”**, đợi Jovi hỏi thời lượng, nói **“2 phút 30 giây”** rồi chọn **“Hủy”** để thử mà không đặt hẹn giờ.

Khi máy khóa, Jovi chỉ nghe từ khóa trên thiết bị. Android yêu cầu mở khóa trước khi nhận lệnh. Nghe nền dùng pin và có thể bị gián đoạn khi ứng dụng khác dùng mic, quyền bị thu hồi hoặc hệ thống tiết kiệm pin. Chọn **Tắt nghe nền** trên thông báo để dừng. Sau khi khởi động lại hoặc cập nhật, chạm thông báo nhắc hoặc mở Jovi để tiếp tục. Điện thoại đã tắt nguồn không thể chạy Jovi.

Khung nổi thử dùng dịch vụ nhận dạng của Android rồi có thể chuyển sang Vosk cho tiếng Việt. Dịch vụ nhận dạng hệ thống có thể dùng mạng tùy thiết bị. Muốn đọc kết quả thành tiếng, cài giọng đọc ngoại tuyến phù hợp với ngôn ngữ đã chọn.

## Cấp đúng quyền cho từng ứng dụng

Mở **Jovi → Mở cài đặt → Quyền đọc và điều khiển**. Chỉ các ứng dụng đủ điều kiện và đã được cho phép mở mới có trong danh sách.

| Bạn cần Jovi làm gì? | Quyền trong Jovi | Cài đặt Android |
| --- | --- | --- |
| Mở ứng dụng theo tên | Quyền truy cập ứng dụng | Không cần bật Trợ năng khi nhập lệnh mở trên màn hình chính của Jovi. |
| Đọc chữ trong ứng dụng đang hiện | Đọc nội dung màn hình | Bật dịch vụ Trợ năng Jovi. |
| Chạm, nhập chữ, cuộn hoặc chọn video | Điều khiển màn hình | Bật Trợ năng. Jovi phải phân tích được các thành phần giao diện để chọn đích. |
| Đọc và trả lời tin nhắn từ thông báo | Đọc và trả lời thông báo tin nhắn | Bật quyền truy cập thông báo cho Jovi. Ứng dụng nhắn tin phải có bản xem trước phù hợp. |

Quyền điều khiển cho phép phân tích giao diện. Bạn có thể tắt riêng việc đọc chữ ra ngoài. Khi một ứng dụng mới được phát hiện, hãy kiểm tra tên và mã gói. Nếu chỉ cho phép mở, để trống các ô quyền bổ sung. Khi từ chối rồi cấp lại quyền mở hoặc cài lại ứng dụng, kiểm tra lại từng nhóm quyền. Không cấp cho ứng dụng tài chính.

## Các lệnh có thể thử

| Bạn nói | Jovi xử lý thế nào |
| --- | --- |
| Mở YouTube | Mở ngay khi ứng dụng được phép. |
| Đọc chữ trên màn hình | Xác nhận rồi đọc các nhãn mà Trợ năng truy cập được trong cửa sổ hiện tại. |
| Bấm Tìm kiếm, Cuộn xuống, Quay lại | Nói từng lệnh trong khung nổi. Jovi hỏi trước khi thao tác. Tên nút cần khớp duy nhất. |
| Nhập cà phê | Điền vào ô trống đang chọn nếu được phép. Jovi dừng khi phát hiện bản nháp cũ. Tránh nhập dữ liệu riêng tư bằng giọng nói. |
| Bật đèn pin, Chỉnh âm lượng 40%, Hẹn giờ 5 phút | Nói từng lệnh và xác nhận. Hẹn giờ cần ứng dụng Đồng hồ tương thích. |
| Mở cài đặt Wi-Fi | Sau khi xác nhận, Jovi mở trang Android để bạn đổi kết nối. Bluetooth cũng tương tự. |
| Tìm video cách pha cà phê trên YouTube | Xác nhận để mở kết quả. Có thể thử “Mở kết quả thứ hai” nếu giao diện hỗ trợ. |
| Đọc tệp văn bản | Chọn tệp .txt UTF-8 tối đa 100.000 ký tự trong trình chọn của Android. |
| Hôm nay tôi đi bao nhiêu bước? | Chọn **Kết nối dữ liệu sức khỏe** và cấp quyền Health Connect trước. Cần dữ liệu đã đồng bộ. |

Mở ứng dụng đã duyệt, xem giờ, ngày, pin và mức âm lượng hiện tại được xử lý ngay khi đủ điều kiện. Câu hỏi kiến thức được tra cứu tự động khi bật tra cứu. Các thao tác thay đổi trạng thái và đọc dữ liệu riêng cần xác nhận theo lời nhắc. Nói **Hủy** để bỏ lệnh. Xác nhận thông thường chỉ dùng được một lần trong 45 giây. Khi đang đọc, có thể yêu cầu **Dừng đọc**.

### Hội thoại nhiều bước

- **“Đặt báo thức” → “7 giờ sáng mai”**. Kiểm tra ngày và giờ trong lời xác nhận. Nếu Android chỉ đặt được lần 7 giờ tiếp theo và lần đó rơi vào hôm nay, Jovi đề nghị mở Đồng hồ để bạn tự chọn ngày mai. Kiểm tra lại báo thức trong Đồng hồ.
- **“Mở YouTube tìm video học Python rồi phát video thứ hai”**. Cho phép mở và điều khiển YouTube trước. Sau khi bạn xác nhận, Jovi kiểm tra từ khóa và danh sách kết quả, bỏ các mục có dấu hiệu quảng cáo và chỉ chọn khi nhận diện được video yêu cầu. Nếu giao diện không cung cấp đủ thông tin, hãy chọn thủ công. Chỉ khi khớp tiêu đề và trạng thái trình phát thì Jovi mới báo video đang phát. Tính năng này còn thử nghiệm.
- **“Tăng âm lượng lên 50%”**. Kiểm tra mức mới và xác nhận. Nếu yêu cầu không rõ mức cần đặt, hãy nói con số phần trăm cụ thể.
- **“Bấm Bài viết”**. Gọi khung nổi từ đúng trang cần dùng. Nếu giao diện đổi trong lúc Jovi hỏi hoặc có hai nút trùng tên, hãy kiểm tra lại trang. Khi Jovi chỉ báo đã chuyển yêu cầu, bạn cần kiểm tra kết quả trong ứng dụng đích.

## Ứng dụng và quyền riêng tư

Jovi cho phép các ứng dụng có biểu tượng khởi chạy mà Android cho phép nhận diện ở lần quét đầu, trừ những ứng dụng bị loại trừ. Với ứng dụng mới hoặc cài lại, Jovi chờ bạn chọn **Cho phép**. Khi dịch vụ nghe nền đang chạy và thông báo được bật, Jovi báo có ứng dụng cần duyệt. Nếu bỏ lỡ, mở lại Jovi. Chọn **Để sau** vẫn giữ ứng dụng ở trạng thái chưa được phép.

Bộ lọc dùng tên hiển thị và mã gói để chặn ngân hàng, ví điện tử và một số ứng dụng tài chính. Tên lạ có thể bị bỏ sót. Jovi hạn chế điều khiển trang hệ thống, màn hình nhạy cảm và ô mật khẩu. Ảnh, video và ứng dụng không cung cấp văn bản cho Trợ năng có thể không đọc được.

## Tin nhắn và cuộc gọi

- Chọn **Mở cài đặt quyền đọc thông báo**, bật **Đọc tin nhắn Jovi** rồi nói **“Đọc tin nhắn mới nhất”**. Cấp cả quyền thông báo Android và quyền chi tiết cho ứng dụng nhắn tin trong Jovi. Sau khi xác nhận, Jovi đọc bản xem trước phù hợp còn trong thông báo. Nếu không có giọng đọc, chọn **Xem tin nhắn**, kiểm tra nội dung và chọn đúng cuộc trò chuyện để trả lời. Bộ lọc bỏ qua một số nội dung nhạy cảm như mã OTP. Jovi không truy xuất toàn bộ lịch sử trò chuyện.
- Sau khi đọc, thử **“Trả lời là mình sẽ tới lúc ba giờ”**. Kiểm tra tên cuộc trò chuyện, nội dung rồi nói **“Gửi đi”**. Thông báo phải còn hiệu lực và có nút trả lời tương thích. Không chỉ định tên khác trong lệnh trả lời. Nếu muốn đổi người, hãy chọn lại đúng cuộc trò chuyện. Đích trả lời hết hạn sau 2 phút và có thể bị hủy sớm khi khóa màn hình hoặc thông báo đổi.
- Thử **“Nhắn tin cho Mai nội dung là mình đã về”**. Dùng **“Mở bản nháp”** để kiểm tra trong ứng dụng SMS. Để gửi trực tiếp, cần cấp riêng quyền gửi SMS, có SIM mặc định phù hợp và nói **“Gửi đi”**. Có thể mất phí nhà mạng. Khi đang soạn thử **“Sửa thành mình sẽ về lúc 6 giờ”** hoặc **“Đổi người nhận thành Bình”**, rồi kiểm tra lại cả nội dung và người nhận. Với **“Mở Zalo rồi nhắn cho An là mình tới muộn”**, Jovi giữ kênh Zalo. Bạn cần chọn đúng An và gửi trong ứng dụng đích. Không tự chuyển sang SMS.
- Chọn **Cấp quyền danh bạ và gọi điện**, nói **“Gọi cho Mai”**. Chọn số nếu trùng tên, kiểm tra người nhận rồi nói **“Gọi đi”**.
- Bật **Cho phép nhận và từ chối cuộc gọi**. Khi có một cuộc gọi SIM đang đổ chuông, nói **“Nghe máy”** hoặc **“Từ chối cuộc gọi”** và xác nhận ngay. Android có thể từ chối nếu trạng thái cuộc gọi thay đổi hoặc máy không hỗ trợ.
- Chọn **Chọn Jovi làm ứng dụng lọc cuộc gọi**. Nói **“Chặn số”** và số đầy đủ, sau đó xác nhận. Jovi sẽ tự từ chối các cuộc gọi sau từ số này khi Android chuyển cuộc gọi đến bộ lọc. Dùng **“Bỏ chặn số”** kèm số hoặc **Xem và bỏ chặn số điện thoại**. Lọc số trong danh bạ cần quyền đọc danh bạ.

## Tra cứu câu hỏi

Thử **“Tại sao bầu trời có màu xanh?”** hoặc **“Thời tiết hôm nay ở Hà Nội?”**. Giờ, ngày và hướng dẫn sử dụng được xử lý trên máy. **Tự tra cứu câu hỏi trên mạng** bật mặc định và có thể tắt trong cài đặt. Tránh nói thông tin cá nhân trong câu hỏi vì bộ lọc chỉ nhận ra một số mẫu.

Bản mặc định gửi từ khóa tới Wikipedia, chọn câu liên quan, bỏ ý trùng và hiện nguồn. Dự báo dùng tên địa điểm với Open-Meteo. Có thể thiếu câu trả lời cho câu hỏi mới, chuyên sâu hoặc không rõ nghĩa. Xem lại nguồn khi cần độ chính xác cao. [Wikipedia](https://www.wikipedia.org/) cung cấp văn bản theo [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/). Dữ liệu thời tiết do [Open-Meteo](https://open-meteo.com/) cung cấp.

## Phạm vi thử nghiệm

Bản này xử lý các chuỗi lệnh được hỗ trợ bằng quy tắc và trạng thái tạm trong phiên. Tìm kiếm trên mạng phục vụ trả lời câu hỏi. Jovi không thể điều khiển mọi giao diện hoặc tự bỏ qua màn hình khóa và giới hạn quyền Android. Không nhập OTP, mật khẩu hay số tài khoản vào Jovi. Bộ lọc có thể bỏ sót cách viết lạ hoặc chặn nhầm nội dung bình thường. Chỉ dùng dữ liệu thử khi kiểm tra luồng gửi tin và cuộc gọi.

## Dành cho phát triển

Mở thư mục chứa `settings.gradle` trong Android Studio, dùng JDK 21 và Android SDK 36.1. Gradle tải hai mô hình Vosk khi build lần đầu và kiểm tra SHA-256. Chạy các lệnh sau tại thư mục gốc trên Windows.

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
node --test server/jovi-ai.test.mjs
```

APK ở `app/build/outputs/apk/debug/app-debug.apk`. Bản tiêu chuẩn không cần máy chủ riêng. [Máy chủ tùy chọn](server/README.md) hỗ trợ thử nghiệm Gemini với Google Search. Không nhúng khóa vào Android. Trước khi phát hành cần bảo vệ máy chủ và hoàn thiện cách hiển thị gợi ý tìm kiếm theo yêu cầu của Google. Bản APK bàn giao sử dụng Wikipedia và Open-Meteo.

Xem [đội phát triển Jovi](.codex/README.md) và [nhật ký thay đổi](CHANGELOG.md).
