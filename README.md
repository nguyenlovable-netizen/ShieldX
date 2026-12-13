# ShieldX

App bảo mật Android: chấm điểm an toàn thiết bị, cảnh báo micro/camera bị dùng, phân tích Wi-Fi khi kết nối,
quét ứng dụng nguy hiểm, tự cập nhật từ GitHub Releases (có kiểm SHA-256).

## Lần đầu (1 lệnh)
    ./setup.sh            # tạo repo public, khóa ký, secrets, build & phát hành v1.0.0

## Mỗi lần ra bản mới (1 lệnh)
    ./release.sh patch "sửa lỗi"     # 1.0.0 -> 1.0.1
    ./release.sh minor "tính năng"   # 1.0.1 -> 1.1.0

GitHub Actions tự build APK ký sẵn → đính vào Release → app trên máy bạn tab **Cập nhật** thấy bản mới.

## Lưu ý
- Repo phải **public** để app đọc được Releases không cần token.
- **Sao lưu `keystore/`** (đã .gitignore). Đổi khóa = máy cũ không cập nhật đè được.
- Cần: `gh`, `git`, JDK 17 (`keytool`).
