# Hướng dẫn thiết lập LDP Store (Hybrid: GitHub `apps.json` + Supabase)

## 1. Chạy miễn phí $0 với `apps.json` trên GitHub
1. Tạo một repository public trên GitHub (ví dụ `ldp-store-catalog`).
2. Dùng **Tab 4 (Cài đặt) -> Admin Studio** trong ứng dụng:
   - Nhấn **Quét APK từ máy** để tự đọc `packageName`, `versionName`, `versionCode`, `minSdk`, `supportedAbis`, `sizeBytes` và mã **SHA-256** thật.
   - Upload file `.apk` hoặc `.exe` lên GitHub Releases (chỉ dùng link `https://`).
   - Xuất hoặc sao chép nội dung `apps.json` (xem mẫu tại `docs/apps_schema_example.json`).
3. Lưu file `apps.json` vào repository GitHub và lấy đường dẫn raw `https://raw.githubusercontent.com/<user>/<repo>/main/apps.json`.
4. Dán URL đó vào **Tab 4 -> Nguồn URL `apps.json`** rồi nhấn **Làm mới catalog**.

## 2. Kết nối Supabase (Tùy chọn — bật Admin online, lượt tải, đánh giá sao, báo lỗi)
1. Tạo project mới miễn phí tại Supabase.
2. Mở **SQL Editor**, dán toàn bộ nội dung file `docs/supabase_schema.sql` và nhấn **Run**.
3. Mở **Authentication -> Users -> Add user**, tạo tài khoản Admin bằng email và mật khẩu mạnh.
4. Lấy `UID` của user vừa tạo, chạy lệnh sau trong SQL Editor:
   ```sql
   insert into public.admin_users (user_id, email)
   values ('<UUID-CUA-ADMIN>', 'email-admin@example.com');
   ```
5. Lấy **Project URL** (`https://xxxx.supabase.co`) và **anon public key** trong **Project Settings -> API**.
   *(Tuyệt đối KHÔNG dùng `service_role` key trong ứng dụng Android!)*
6. Mở **LDP Store -> Tab 4 -> Cloud Backend (Supabase)**, nhập URL + Anon Key, lưu cấu hình và đăng nhập Admin.

## 3. Lưu ý quyền cài đặt APK trực tiếp
- Bản hiện tại được cấu hình phát hành **ngoài Google Play** (không đưa lên Google Play Creator Program) và đã khai báo `REQUEST_INSTALL_PACKAGES` cùng `QUERY_ALL_PACKAGES` để quét động mọi `android_apk` trong `apps.json` và mở trình cài đặt APK trực tiếp.
- Mọi tệp vẫn bắt buộc tải qua `https://`, kiểm tra dung lượng `StatFs`, xác minh **SHA-256 dạng stream** và kiểm tra `canRequestPackageInstalls()` trên Android 8.0+ (API 26+) trước khi mở hộp thoại cài đặt hệ thống qua `FileProvider`.
