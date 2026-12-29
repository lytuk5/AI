# Thử giọng nói Jovi Beta 18

Chạy bằng Python 3.12 trong thư mục D:\AI\AI-main. Dùng máy ảo thử nghiệm JoviQA29Dec ở cổng 5592, Android 16 API 36 x86-64. Dừng các tác vụ biên dịch, đo hiệu năng hoặc thử giao diện khác trong lúc đo độ trễ.

## Chuẩn bị

Máy ảo đã thiết lập từ Beta 14 cần giữ dữ liệu ứng dụng. Chọn tiếng Việt, tên Luna, cho phép gọi bằng tên, nghe nền, thông báo và mic. Tắt lưu lịch sử, tra cứu mạng, nhận dạng của hệ thống và gọi liền câu. Trợ năng phải chưa bật. Dùng tài khoản thử nghiệm, chỉ với dữ liệu giả. Kiểm tra máy ảo đã mở khóa và đã hoàn tất màn hình chấp nhận chính sách của ứng dụng.

Hai lệnh sau chỉ kiểm tra công cụ, dữ liệu mẫu và chữ ký của bộ thử. Các lệnh này không dùng ADB hay Gradle.

    python -B qa\voice18\test_run.py
    python -B -u qa\voice18\run.py build

Cài bản Lite đa kiến trúc trên đúng máy ảo, giữ cấu hình và chạy toàn bộ.

    .\work\qa14\start.ps1
    $adb = 'D:\AndroidDev\Sdk\platform-tools\adb.exe'
    $avd = & $adb -s emulator-5592 emu avd name
    if ($avd[0].Trim() -ne 'JoviQA29Dec') { throw 'Sai máy ảo' }
    & $adb -s emulator-5592 install -r --no-incremental app\build-packages\LiteUniversal\Jovi-LiteUniversal-debug.apk
    if ($LASTEXITCODE -ne 0) { throw 'Không cài được Jovi' }
    python -B -u qa\voice18\run.py all --disposable

Trình chạy chỉ chấp nhận phiên bản debug 3.0.0-beta.18, mã 45. Tệp JSON trong work\voice18 lưu SHA-256 của ứng dụng đang cài, các mã mẫu, trạng thái và số đo. Không ghi lời nói, nội dung khung hay âm thanh. Từng nhóm có thể chạy riêng bằng cách thay all bằng tên nhóm. Thời lượng dự kiến cho cả bốn nhóm khoảng 5–7 phút, có thể tăng khi máy bận hoặc Jovi không trả lời.

## Đọc kết quả

- **six** gồm 6 lần gọi rồi mới nói lệnh. Có 4 mẫu Jovi và 2 mẫu Luna. Chờ hiện “Đang nghe…” mới phát lệnh. Đối chiếu loại kết quả hiển thị với từng câu hỏi về giờ, ngày, tên và pin.
- **negative** gồm 10 câu không gọi Jovi. Mỗi mẫu theo dõi khoảng 6,4 giây. Một mẫu im lặng hoặc tín hiệu quá ngắn làm hỏng phép đo. Không dùng mẫu đó làm bằng chứng tránh kích hoạt nhầm.
- **combo** dùng 7 tệp ghép từ âm thanh tổng hợp trong work\combo14. Mã 25, 26, 27, 28, 29 lần lượt là giờ, ngày, pin, giờ và giờ. Mã 30 yêu cầu bật đèn pin, mã 31 hỏi tên. Hai mẫu này báo riêng, không tính vào tỷ lệ 5 câu hỏi đã hỗ trợ ở Beta 14. Bộ thử không gửi xác nhận. Tùy chọn gọi liền câu chỉ bật trong nhóm này và được tắt lại sau đó.
- **commands** dùng 25 câu trong work\qa13\probeE, theo nhịp 40 ms, chạy qua VietnameseSpeech và CommandDecoders. Phép thử dừng ở nhận dạng, không ra lệnh cho thiết bị. Các câu trùng sau chuẩn hóa, dạng rút gọn đã biết, yêu cầu duyệt lại và trường hợp không nhận được chữ được đếm riêng. Thời gian ở đây đo khâu nhận dạng, không đo giao diện.

Trong ba nhóm đầu, ứng dụng tự khởi động nghe nền qua MainActivity. Sau đó trình thử nhấn Home, bật Trợ năng của Jovi và kiểm tra Android Launcher đang ở trước. Không mở khung hoặc khởi động dịch vụ nghe bằng lệnh tắt. Dữ liệu PCM từ work\qa13\e2e13 và work\combo14 đi qua AudioPolicy chỉ cho UID của Jovi, rồi qua AudioRecord của ứng dụng. Riêng APK kiểm thử dùng quyền định tuyến tạm thời và API nội bộ của máy ảo. Cấu hình Trợ năng được khôi phục và APK kiểm thử được gỡ khi kết thúc. Ứng dụng mục tiêu được giữ lại. Thư mục work chứa các mẫu âm thanh cục bộ đã xác minh bằng SHA-256 và không đưa vào Git.

Độ trễ reply_ms tính từ khối âm thanh cuối có RMS ít nhất 120 đến lúc thấy loại câu trả lời phù hợp trong khung. Độ phân giải thăm dò khoảng 110 ms. Chỉ số within_2s tách riêng các câu đúng hiện trong 2 giây. Kết quả không xác minh độ chính xác của con số trên giao diện, thời gian đọc thành tiếng, màn hình khóa, mic vật lý, giọng người thật hoặc pin.

Mã thoát 0 nghĩa là đạt mức tham chiếu Beta 14 với 6/6 câu hai bước, 0/10 lần gọi nhầm, ít nhất 4/5 câu ghép và ít nhất 22/25 câu trùng sau chuẩn hóa. Mục tiêu 2 giây được báo riêng. Mã 2 báo ít nhất một nhóm dưới mức tham chiếu hoặc phép đo tín hiệu lỗi. Mã 1 báo chưa hoàn tất hoặc sai cấu hình. Khi có lỗi, xem trường events và kiểm tra lại trạng thái khôi phục trước khi chạy tiếp.
