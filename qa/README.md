# Kiểm thử Jovi trên Android Emulator

Dùng Python 3.9 trở lên và Android SDK Platform Tools. Chuẩn bị AVD dùng riêng cho kiểm thử, không có tài khoản, danh bạ hay dữ liệu thật. Cài APK Jovi, chọn tiếng Việt, hoàn tất màn hình điều khoản và thiết lập ban đầu. Giữ máy mở khóa, màn hình dọc đủ cao để hiển thị hai lượt hội thoại, tra cứu mạng và lưu lịch sử đều tắt.

Chạy từ thư mục gốc dự án. Thay số máy và tên AVD bằng đúng máy thử đang chạy.

```powershell
python -X utf8 -B qa/jovi_smoke.py --adb "E:\Android\Sdk\platform-tools\adb.exe" --serial emulator-5592 --avd JoviQA36 --disposable
```

- `--suite home` kiểm tra nút Tiếp tục, Enter, câu thời tiết có cụm “o tp”, giờ địa phương, ẩn mã OTP giả và số lượt sau khi chuyển tab.
- `--suite chat` kiểm tra Chat AI phản hồi đúng giới hạn khi yêu cầu mở Google Maps, gọi, mở camera và dự báo ngày mai.
- Mặc định chạy cả hai. Mỗi lần chạy đều kiểm tra nhãn tra cứu mạng, lịch sử và điều hướng trước khi nhập câu thử. Lỗi đầu tiên trả mã thoát khác 0.

Script khởi động lại riêng Jovi, làm mất phiên tạm. Script không tự chấp nhận chính sách, cấp quyền, thay đổi cài đặt, xóa dữ liệu ứng dụng hoặc lưu nội dung màn hình. Đây là kiểm tra giao diện, chưa chứng minh lưu lượng mạng, dữ liệu trên đĩa hoặc hành vi của bàn phím thật.
