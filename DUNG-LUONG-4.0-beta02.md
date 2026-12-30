# Jovi 4.0.0-beta02 · Dung lượng và cách cài

Android 10 trở lên · mã 55 · bản thử cục bộ ngày 30/12/2026

## Nên cài bản nào?

**Nếu dùng điện thoại ARM64 và chủ yếu nói tiếng Việt, chọn Mini ARM64 và ZIP tiếng Việt.** Hai tệp tải về tổng cộng 141,6 MB. Chỉ cần bàn phím, phép tính và kho câu hỏi có sẵn thì tải riêng APK 49,9 MB. Nếu chưa rõ kiến trúc CPU, chọn Mini Universal.

1. Cài một APK. Các bản cùng mã gói vn.jovi.assistant. Bản thử dùng khóa thử nghiệm giống beta01. Android có thể chặn cập nhật từ bản chính thức có chữ ký khác. Hãy giữ dữ liệu cần thiết trước khi đổi bản.
2. Với Mini, chạm mic → **Nạp gói Tiếng Việt** → chọn **Jovi-Voice-vi-v1.zip**. Để dùng tiếng Anh, chọn **Nạp gói English** và tệp **Jovi-Voice-en-v1.zip**. Giữ nguyên ZIP khi chọn. Gói tiếng Việt tải 91,7 MB, chiếm khoảng 130,4 MB sau giải nén. Tiếng Anh tải 41,1 MB và chiếm 70,9 MB sau giải nén. Chừa thêm ít nhất 17 MB khi nạp. Chọn ngôn ngữ nhận lệnh và tên gọi tương ứng với gói đã có.
3. Để chat tự do trên thiết bị 64 bit, mở **Trò chuyện AI trên máy → Quản lý mô hình AI**. Nếu ứng dụng báo đã có bản sao, chọn dùng lại. Nếu cần, chọn **0.6B → Chọn tệp → Jovi-Qwen3-0.6B.onnx**. Tệp tải 524,6 MB, cần khoảng 560 MB trống ngoài tệp tải. Có thể chọn 1.7B hoặc 4B nếu đủ RAM và bộ nhớ. Bản Full tích hợp 0.6B, vẫn cần dung lượng để chuẩn bị bản sao riêng.
4. Để lấy lại dung lượng Mini, vào **Cài đặt → Gói giọng nói ngoại tuyến → Tiết kiệm pin · Dừng nghe nền**, dừng thu âm rồi gỡ ngôn ngữ không dùng. Trong trình quản lý AI, chọn đúng mô hình → **Giải phóng dung lượng → Gỡ dữ liệu AI**. Các tệp tải gốc vẫn còn. Có thể chuyển chúng sang máy tính sau khi thử thành công nếu cần chỗ trống.

Lite kèm sẵn hai ngôn ngữ, nạp AI khi cần. Full phù hợp khi muốn chỉ cài một tệp có cả hai ngôn ngữ và Qwen3 0.6B. Gói lớn 1.7B dùng Jovi-Qwen3-1.7B.onnx và cần khoảng 1.460 MB trống. Gói 4B dùng Jovi-Qwen3-4B.onnx.data và cần khoảng 2.940 MB trống.

## Dung lượng tải APK

| Bản beta02 | MB | Mốc beta01 | MB cũ | Giảm MB | Giảm |
|---|---:|---|---:|---:|---:|
| Mini ARM64 | 49,9 | Lite ARM64 | 234,5 | 184,7 | 78,7% |
| Mini Universal | 128,8 | Lite Universal | 338,3 | 209,5 | 61,9% |
| Lite ARM64 | 201,3 | Lite ARM64 | 234,5 | 33,2 | 14,2% |
| Lite Universal | 280,2 | Lite Universal | 338,3 | 58,1 | 17,2% |
| Full ARM64 | 725,9 | — | — | — | — |
| Full Universal | 804,8 | Full Universal | 862,9 | 58,1 | 6,7% |

MB tính bằng 1.000.000 byte, làm tròn sau khi trừ. Beta01 là bản debug. Beta02 đã thu gọn bằng R8 và loại ký hiệu gỡ lỗi của thư viện native. Mini so với Lite cũ bao gồm phần tiết kiệm do tách giọng nói. So sánh cùng các tính năng đi kèm, Lite ARM64 giảm 14,2%. Full ARM64 là lựa chọn mới, chưa có số đối chiếu cùng kiến trúc ở beta01.

## Dung lượng sau khi cài

Số đọc từ Cài đặt Android trên máy ảo x86_64, dùng các APK Universal. Dữ liệu được giữ lại qua cập nhật. Tổng gồm bộ nhớ đệm và có thể chênh lệch do Android làm tròn.

| Trạng thái | Ứng dụng | Dữ liệu | Tổng |
|---|---:|---:|---:|
| Mini sau khi gỡ các gói | 248 MB | 156 kB | 249 MB |
| Mini chỉ có gói tiếng Việt | 248 MB | 131 MB | 379 MB |
| Mini với Qwen3 0.6B | 248 MB | 536 MB | 785 MB |
| Mini với hai ngôn ngữ và Qwen3 0.6B | 248 MB | 738 MB | 0,99 GB |
| Lite khi cập nhật từ Mini | 400 MB | 131 MB | 531 MB |
| Full khi cập nhật từ Lite | 0,92 GB | 131 MB | 1,06 GB |

Tệp cài, ZIP hoặc ONNX trong thư mục Tải xuống được Android tính riêng. Con số trên máy ảo không đại diện cho điện thoại ARM64. Nén thư viện giúp giảm dung lượng tải. Android có thể giải nén thêm khi cài.

## Kiểm tra

- Đạt 2.491 kiểm thử đơn vị Mini ARM64 trên JVM, 0 lỗi Android Lint và 2 gợi ý dùng KTX. Đã kiểm tra điều kiện riêng tư trong manifest, chữ ký và kiến trúc trên các APK.
- Trên Mini Universal, ứng dụng từ chối nhầm ZIP, nạp đúng hai ngôn ngữ, mở mic và trở về màn hình chờ khi không có tiếng nói. Dừng nghe nền rồi gỡ được cả hai gói. Sau khi gỡ gói, bấm mic mở lại màn hình nạp.
- Đã thử tra cứu thủ đô Việt Nam, tính 125 × 8, tạo một lời chúc bằng Qwen3 0.6B có sẵn và gỡ bản sao mô hình trên máy ảo. Tệp ZIP được đối chiếu từng mục với danh sách SHA-256 đã đóng gói. Chọn nhầm tệp vẫn giữ bản cũ trong kiểm thử trình nạp.
- Chưa đo trực tiếp dung lượng cài, pin, nhiệt hoặc độ chính xác mic trên điện thoại thật. Chưa chạy lại toàn bộ bộ thử âm thanh và mô hình lớn của beta01. Đây là bản thử tối ưu dung lượng.

## Dựng lại trên Windows

Dùng Android SDK 36.1, NDK 28.2.13676358, JDK tương thích với Gradle và Python 3. Lần đầu cần Internet để tải các thư viện và tài nguyên. Có thể truyền đường dẫn NDK bằng -PjoviNdkPath. Chạy từng lệnh Gradle riêng tại thư mục dự án. Bản release mặc định chưa ký.

~~~powershell
.\gradlew.bat -PjoviMini=true -PjoviArm64=true :app:assembleRelease :app:verifyJoviReleasePrivacy
.\gradlew.bat -PjoviMini=true -PjoviArm64=true :app:testDebugUnitTest :app:lintRelease
.\gradlew.bat :app:prepareJoviVoices
python qa\package_voices.py work\voices
python qa\check_apk_size.py --variant MiniArm64 app\build-mini-arm64\outputs\apk\release\app-release-unsigned.apk
~~~

Bỏ -PjoviArm64=true để dựng Universal. Thay -PjoviMini=true bằng -PjoviLite=true cho Lite, bỏ cả hai tùy chọn Mini và Lite cho Full. Để kiểm tra bộ APK đã đổi tên theo mẫu giao, truyền các đường dẫn APK vào qa/check_apk_size.py. Gói mã nguồn không chứa khóa ký, thư mục dựng hay tệp tải lớn của Qwen3.
