# SHA Bank — Mobile Banking App (TDTU)

> Môn: Mobile Apps Development | Nhóm: 3 thành viên

## Giới thiệu

Ứng dụng ngân hàng di động Android với các tính năng:
- 🔐 Xác thực Firebase Auth + eKYC CCCD (ML Kit OCR) & Khuôn mặt (ML Kit Liveness + FaceNet TFLite)
- 💳 Tài khoản Checking / Saving / Mortgage
- 💸 Chuyển khoản nội bộ, liên ngân hàng, nạp tiền qua VNPay Sandbox, rút tiền
- 📱 Thanh toán hóa đơn điện/nước, nạp điện thoại, checkout vé máy bay/phim/khách sạn/mua sắm
- 🗺️ Tìm chi nhánh gần nhất (Google Maps SDK + Routes API `WALK`)
- 🤖 Chatbot AI điều hướng deep link (Gemini REST / Firebase AI Logic + Local Intent Fallback)
- 👮 Màn hình quản lý dành cho Officer (tạo khách, mở tài khoản, đăng ký khuôn mặt hộ, duyệt sửa hồ sơ, nạp quầy, chỉnh lãi suất)

---

## Cài đặt & Cấu hình (Developer)

### Yêu cầu
- Android Studio Hedgehog trở lên (JDK 17 / JBR đi kèm Studio, target bytecode Java 11)
- `minSdk 24`, `compileSdk 34`, `targetSdk 34`

### Bước 1: Clone và mở project
```bash
git clone <repo-url>
```
Mở Android Studio → **Open** → chọn thư mục `Mobile-final-tdtu`.

### Bước 2: Thêm `google-services.json`
Sao chép file `google-services.json` từ Firebase Console vào `app/google-services.json` (xem mẫu tại [app/google-services.json.example](app/google-services.json.example)).

### Bước 3: Điền khóa cấu hình vào `local.properties`
Tạo/mở `local.properties` ở thư mục gốc (file này đã nằm trong `.gitignore`, **không** commit lên Git) và điền:
```properties
sdk.dir=C:\\Users\\<USER>\\AppData\\Local\\Android\\Sdk

# Google Maps SDK + Routes API (Google Cloud project riêng có billing)
maps.apiKey=YOUR_GOOGLE_MAPS_API_KEY

# EmailJS gửi OTP qua HTTPS (khuyên dùng: không bị antivirus/mạng chặn như SMTP)
emailjs.serviceId=service_xxxxxxx
emailjs.templateId=template_xxxxxxx
emailjs.publicKey=your-public-key
emailjs.privateKey=your-private-key
# Gmail SMTP gửi OTP 2FA (dự phòng khi chưa cấu hình EmailJS)
smtp.user=your-otp-sender@gmail.com
smtp.password=your-16-char-gmail-app-password

# VNPay Sandbox (đăng ký tại https://sandbox.vnpayment.vn)
vnp.tmnCode=YOUR_VNPAY_TMNCODE
vnp.hashSecret=YOUR_VNPAY_HASHSECRET

# Gemini API key (Google AI Studio — dùng được trên Firebase gói Spark)
gemini.apiKey=YOUR_GEMINI_API_KEY
```

### Bước 4: Cấu hình Firebase & Google Cloud
1. **Firestore Security Rules:** copy toàn bộ [firestore.rules](firestore.rules) → dán vào Firebase Console → Firestore → **Rules** → **Publish**.
2. **Composite Indexes:** tạo đủ 5 index theo [firestore.indexes.json](firestore.indexes.json) (đảm bảo tất cả ở trạng thái `Enabled`).
3. **Config tài liệu `config/limits`:** `highValueThreshold = 10000000`, `maxDailyWithdraw = 50000000`.
4. **Google Cloud Maps API Key:** thêm cả **SHA-1 debug** và **SHA-1 release** (`C2:FA:66:65:C8:7F:58:0F:36:31:ED:3C:FB:8B:5B:08:F0:1D:73:94`) kèm package `com.tdtu.mobilebanking` vào phần Application restrictions (nếu thiếu SHA-1 release, bản đồ trên APK release sẽ bị trắng).

### Bước 5: Build APK
- **Debug:** Android Studio → **Run** → chọn máy ảo hoặc thiết bị thật (hoặc `./gradlew assembleDebug`).
- **Release APK:** `./gradlew assembleRelease` (hoặc Android Studio → **Build → Generate Signed Bundle / APK → APK**). File đầu ra nằm tại `app/build/outputs/apk/release/app-release.apk`.

---

## Tài khoản demo

| Role | Email | Password | Trạng thái eKYC |
|------|-------|----------|-----------------|
| Officer | `officer@bank.tdtu.vn` | `Officer2024!` | `VERIFIED` |
| Customer 1 | `customer1@test.com` | `Customer2024!` | `VERIFIED` (cần quét lại mặt nếu chưa có `facenet-tflite-v1`) |
| Customer 2 | `customer2@test.com` | `Customer2024!` | `VERIFIED` |
| Customer 3 | `customer3@test.com` | `Customer2024!` | `PENDING` |

> Chi tiết dữ liệu seed xem tại [docs/demo-accounts.md](docs/demo-accounts.md). Với bản Debug, Officer có nút **Nạp dữ liệu mẫu** trên Dashboard để seed tự động các collection danh mục.

---

## Triển khai & Hướng dẫn cài đặt APK Release (trên điện thoại thật)

> **Ghi chú bàn giao (mục Triển khai trong Báo cáo):** Theo yêu cầu của giảng viên, nhóm bàn giao file **APK release đã ký (`app-release.apk`)** thay cho bản phát hành trên Google Play Store.

1. Chép file `app-release.apk` vào điện thoại Android (API 24+ / Android 7.0 trở lên).
2. Mở file APK bằng trình quản lý tệp trên điện thoại.
3. Khi hệ thống hỏi quyền bảo mật, chọn **Cài đặt (Settings)** → bật **Cho phép từ nguồn này / Cài ứng dụng không rõ nguồn gốc** cho trình quản lý tệp (hoặc Chrome/Drive tùy nơi mở file).
4. Quay lại bấm **Cài đặt (Install)** và mở ứng dụng **SHA Bank**.
5. Khi sử dụng lần đầu, cấp quyền **Camera** (cho eKYC CCCD/khuôn mặt) và **Vị trí (Location)** (cho bản đồ tìm chi nhánh).
6. *(Lưu ý test OTP trên bản Release)*: OTP gửi qua Gmail SMTP đến email tài khoản đang đăng nhập — hãy dùng tài khoản có email thật (tạo qua Officer hoặc màn Đăng ký) để nhận mã OTP trong hộp thư.

---

## Cấu trúc project

```text
app/src/main/java/com/tdtu/mobilebanking/
├── auth/           — Đăng nhập, Đăng ký, Quên mật khẩu, ép đổi mật khẩu lần đầu (Dev A)
├── officer/        — Tạo khách, mở tài khoản, duyệt sửa hồ sơ, nạp quầy, lãi suất (Dev A)
├── kyc/            — eKYC CCCD (ML Kit OCR) + Khuôn mặt (ML Kit Liveness + FaceNet TFLite) (Dev A)
├── profile/        — Hồ sơ cá nhân, đổi mật khẩu, đổi PIN (Dev A)
├── account/        — Danh sách & chi tiết tài khoản Checking, chuyển nội bộ, rút, lịch sử (Dev B)
├── transaction/    — Pipeline ConfirmTransactionFragment & TransactionRepository (Dev B)
├── otp/            — OTP 2FA qua EmailJS (HTTPS), dự phòng Gmail SMTP (EmailOtpService) (Dev B)
├── payment/        — VNPay Sandbox WebView & HMAC-SHA512 (VnPayHelper) (Dev B)
├── saving/         — Tiết kiệm, tính lãi, tất toán (Dev C)
├── mortgage/       — Vay thế chấp, lịch trả nợ annuity (Dev C)
├── utility/        — Thanh toán hóa đơn, nạp ĐT, checkout chung, chuyển liên NH (Dev C)
├── map/            — Bản đồ chi nhánh Google Maps SDK + Routes API WALK (Dev C)
├── chatbot/        — Chatbot AI Gemini + DeepLinkRouter 5 route (Dev C)
├── seed/           — Nạp dữ liệu mẫu Debug (SeedData) (Dev C)
└── common/         — Models, Contracts, Formatters, ErrorStateView, BackNav
```

---

## Hạn chế và Hướng phát triển

1. **Sinh và kiểm tra OTP ở phía client (`EmailOtpService`):**
   - Do sử dụng gói Firebase **Spark** (không có Cloud Functions), phiên OTP được lưu băm SHA-256 trong bộ nhớ client (`SESSIONS`) và gửi qua JavaMail SMTP trực tiếp từ app.
   - *Hướng phát triển:* Nâng cấp lên **Blaze** và chuyển sinh/lưu/xác thực OTP (hoặc SMS OTP) sang Cloud Functions để tránh lộ thông tin SMTP và chống can thiệp phía client.
2. **Nạp tiền VNPay Sandbox (`VnPayHelper`, `DEPOSIT_GATEWAY`) xử lý ở client:**
   - URL thanh toán được ký HMAC-SHA512 bằng `VNP_HASH_SECRET` sandbox ngay trong app, và return URL được kiểm tra chữ ký phía client trước khi commit giao dịch.
   - *Hướng phát triển:* Đặt `HashSecret` trên backend/Cloud Functions để ký URL và xử lý webhook IPN từ VNPay ở phía server.
3. **Thông số cấu hình nhúng qua `BuildConfig` ở bản APK nộp bài:**
   - Các khóa `VNP_TMN_CODE`, `VNP_HASH_SECRET`, `SMTP_USER`, `SMTP_APP_PASSWORD`, `GEMINI_API_KEY` được tiêm lúc build vào `BuildConfig` (chỉ dùng tài khoản sandbox/test riêng cho đồ án và thu hồi App Password sau khi chấm). *(Ngoài ra file `keystore/KEYSTORE_INFO.md` chỉ phục vụ môi trường đồ án, không dùng cho sản phẩm thương mại.)*
4. **Lưu trữ ảnh eKYC dạng Base64 trong Firestore:**
   - Vì Spark plan không dùng Cloud Storage, ảnh chụp khuôn mặt và CCCD được nén JPEG (≤ 40 KB) lưu chuỗi Base64 trong document `kyc/{uid}` kèm vector FaceNet 128 chiều. Security Rules hiện cho phép chủ tài khoản ghi đè `kyc/{uid}` để hỗ trợ quét lại khi thử nghiệm.
   - *Hướng phát triển:* Lưu ảnh gốc trên Cloud Storage, kiểm tra ngưỡng/chống giả mạo nâng cao và khóa không cho khách tự ghi đè `kyc/{uid}` sau khi đã `VERIFIED` (chỉ Officer hoặc quy trình xác minh lại mới cập nhật được).
5. **Đổi email đăng nhập phụ thuộc khách bấm link xác minh:**
   - Gói Spark không có Admin SDK nên officer duyệt đổi email chỉ cập nhật `users.email`; email đăng nhập (Firebase Auth) chỉ đổi sau khi khách bấm link `verifyBeforeUpdateEmail` gửi tới email mới ở lần đăng nhập kế tiếp. Trước đó OTP vẫn gửi về email cũ đã xác thực.
   - *Hướng phát triển:* Cloud Functions đổi email Auth trực tiếp sau khi officer duyệt.
6. **Firebase AI Logic trên gói Spark:**
   - Thư viện `firebase-vertexai` yêu cầu gói Blaze; trên gói Spark, chatbot dùng nhánh Gemini REST API (`gemini.apiKey`) và tự chuyển về bộ phân tích từ khóa cục bộ nếu chưa có key hoặc mất mạng.

---

## Tài liệu thiết kế & Kiểm thử
- **Sơ đồ Use Case, Class, ERD, Component Architecture & Sequence:** [docs/diagrams.md](docs/diagrams.md)
- **Schema Firestore & Security Rules:** [docs/firebase-schema.md](docs/firebase-schema.md) và [firestore.rules](firestore.rules)
- **Tài liệu tham khảo eKYC:** Schroff et al., *"FaceNet: A Unified Embedding for Face Recognition and Clustering"*, CVPR 2015; pre-trained `facenet.tflite` (Apache-2.0, `shubham0204/FaceRecognition_With_FaceNet_Android`).
- **Kiểm thử Security Rules khuyến nghị (5 test case trên Firebase Emulator):** (1) chuyển nội bộ hợp lệ thành công; (2) khách tự sửa `balance` bị chặn; (3) khách tự sửa `role` bị chặn; (4) cộng tiền cho mình mà không trừ tài khoản nguồn bị chặn; (5) dùng lại `txId` (`lastTxId`) bị chặn.
