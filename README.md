# SHA Bank - Ứng dụng ngân hàng di động (TDTU)

Đồ án môn Mobile Apps Development. Ứng dụng Android viết bằng Java, dùng Firebase Authentication và Cloud Firestore (gói Spark), có hai vai trò: **nhân viên ngân hàng** và **khách hàng**.

## Video demo

**Xem video demo tại:** https://drive.google.com/drive/folders/1AL6NnrTH3_QFjiqT2iGwgcJHXacUB-WP?usp=drive_link

Kịch bản quay video: [docs/kich-ban-demo-may-ao.md](docs/kich-ban-demo-may-ao.md)

---

## Chức năng

**Khách hàng**
- Đăng ký, đăng nhập, quên mật khẩu, bắt đổi mật khẩu ở lần đăng nhập đầu.
- eKYC: quét CCCD (ML Kit Text Recognition) và đăng ký khuôn mặt (ML Kit Face Detection kiểm tra chớp mắt + FaceNet TFLite).
- Trang chủ hiện số dư theo thời gian thực, ẩn/hiện số dư, giao dịch gần đây.
- Tài khoản thanh toán, tiết kiệm, vay thế chấp.
- Chuyển tiền nội bộ (tra tên người nhận theo số tài khoản), rút tiền, xem lịch sử giao dịch theo tháng và tiền vào/ra.
- Chuyển liên ngân hàng: 24 ngân hàng có logo, tìm kiếm ngân hàng, tự tra tên chủ tài khoản.
- Nạp tiền qua cổng **VNPay Sandbox**.
- Thanh toán hóa đơn điện/nước theo mã khách hàng (hóa đơn đã trả không trả lại được).
- Nạp điện thoại, tự nhận nhà mạng theo đầu số (Viettel, VinaPhone, MobiFone, Vietnamobile, Gmobile).
- Đặt vé máy bay, vé xem phim, khách sạn, mua sắm, có chọn số lượng.
- Tiết kiệm: xem lãi suất, mở sổ, xem lãi dự kiến và bảng lãi theo tháng, tất toán.
- Vay thế chấp: lịch trả nợ theo phương pháp niên kim (hàng tháng hoặc 2 tuần/lần), trả từng kỳ.
- Tìm chi nhánh gần nhất trên Google Maps và vẽ đường đi bộ.
- Trợ lý AI (Gemini) hiểu câu hỏi tiếng Việt và mở thẳng chức năng tương ứng; mất mạng thì dùng bộ phân tích từ khóa.
- Hồ sơ cá nhân, gửi yêu cầu sửa thông tin, đổi mật khẩu, đổi mã PIN.

**Nhân viên**
- Tìm khách theo tên, CCCD, số điện thoại; tạo khách hàng mới (chặn trùng CCCD, SĐT).
- Mở tài khoản thanh toán / tiết kiệm / vay cho khách, khóa tài khoản, đổi hạn mức ngày.
- Đăng ký khuôn mặt hộ khách, nạp tiền tại quầy.
- Duyệt hoặc từ chối yêu cầu sửa hồ sơ.
- Cập nhật lãi suất tiết kiệm.
- Nạp dữ liệu mẫu (ngân hàng, hóa đơn, vé, chi nhánh) ở bản Debug.

**Bảo mật giao dịch**
- Mọi giao dịch đi qua một màn xác nhận chung: kiểm tra trước, xác thực rồi mới ghi.
- OTP 6 số gửi qua email, hiệu lực 60 giây, sai 3 lần thì hủy.
- Giao dịch từ 10.000.000 đ trở lên phải xác thực khuôn mặt trước khi nhập OTP.
- Trừ tiền, cộng tiền và ghi lịch sử trong cùng một Firestore transaction; Security Rules kiểm tra số dư, trạng thái tài khoản và chống ghi trùng giao dịch (idempotency key).

---

## Cài đặt

### Yêu cầu
- Android Studio Hedgehog trở lên (JDK 17 đi kèm Studio)
- `minSdk 24`, `compileSdk 34`, `targetSdk 34`

### 1. Clone project
```bash
git clone https://github.com/Cari06-hub/Mobile-final-tdtu.git
```
Mở Android Studio, chọn **Open** và trỏ tới thư mục `Mobile-final-tdtu`.

### 2. Thêm `google-services.json`
Tải file từ Firebase Console và đặt vào `app/google-services.json` (mẫu: [app/google-services.json.example](app/google-services.json.example)).

### 3. Điền khóa cấu hình vào `local.properties`
File này nằm trong `.gitignore`, **không commit lên Git**.
```properties
sdk.dir=C:\\Users\\<USER>\\AppData\\Local\\Android\\Sdk

# Google Maps SDK + Routes API
maps.apiKey=YOUR_GOOGLE_MAPS_API_KEY

# Gmail SMTP gửi OTP (dùng App Password 16 ký tự)
smtp.user=your-otp-sender@gmail.com
smtp.password=your-16-char-app-password

# VNPay Sandbox (đăng ký tại https://sandbox.vnpaytest.vn)
vnp.tmnCode=YOUR_VNPAY_TMNCODE
vnp.hashSecret=YOUR_VNPAY_HASHSECRET

# Gemini API key (Google AI Studio)
gemini.apiKey=YOUR_GEMINI_API_KEY
```

### 4. Cấu hình Firebase và Google Cloud
1. **Security Rules:** dán nội dung [firestore.rules](firestore.rules) vào Firebase Console > Firestore > Rules > **Publish**.
2. **Index:** tạo đủ các composite index trong [firestore.indexes.json](firestore.indexes.json), chờ tất cả chuyển sang `Enabled`.
3. **Document `config/limits`:** `highValueThreshold = 10000000`, `maxDailyWithdraw = 50000000`.
4. **Maps API key:** thêm SHA-1 debug và SHA-1 release (`C2:FA:66:65:C8:7F:58:0F:36:31:ED:3C:FB:8B:5B:08:F0:1D:73:94`) cùng package `com.tdtu.mobilebanking`. Thiếu SHA-1 release thì bản đồ trên APK release sẽ trắng.

### 5. Build và chạy
- Debug: bấm **Run** trong Android Studio, hoặc:
  ```bash
  ./gradlew installDebug
  ```
- Release:
  ```bash
  ./gradlew assembleRelease
  ```
  File ra ở `app/build/outputs/apk/release/app-release.apk`.

---

## Tài khoản demo

| Vai trò | Email | Mật khẩu | eKYC |
|---|---|---|---|
| Nhân viên | `officer@bank.tdtu.vn` | `Officer2024!` | `VERIFIED` |
| Khách 1 | `customer1@test.com` | `Customer2024!` | `VERIFIED` |
| Khách 2 | `customer2@test.com` | `Customer2024!` | `VERIFIED` |
| Khách 3 | `customer3@test.com` | `Customer2024!` | `PENDING` |

Lưu ý:
- Khách tự đăng ký chưa có tài khoản thanh toán. Nhân viên mở hồ sơ khách và bấm **Mở tài khoản** trước khi khách giao dịch.
- Dữ liệu test (số tài khoản liên ngân hàng, mã hóa đơn, số điện thoại, thẻ VNPay test): [docs/du-lieu-test.md](docs/du-lieu-test.md). Chi tiết tài khoản seed: [docs/demo-accounts.md](docs/demo-accounts.md).
- Khi chạy trên máy ảo, nên đăng ký khuôn mặt bằng chính webcam của máy ảo (Front camera: Webcam0) để quét mặt khớp.

---

## Cài APK release trên điện thoại

Theo yêu cầu của giảng viên, nhóm nộp file **APK release đã ký** thay cho bản phát hành trên Google Play.

1. Chép `app-release.apk` vào điện thoại Android 7.0 (API 24) trở lên.
2. Mở file bằng trình quản lý tệp.
3. Khi máy hỏi, vào **Cài đặt** và bật **Cho phép cài từ nguồn này**.
4. Quay lại bấm **Cài đặt** rồi mở ứng dụng **SHA Bank**.
5. Cấp quyền **Camera** (eKYC) và **Vị trí** (bản đồ chi nhánh) khi được hỏi.
6. OTP được gửi tới email của tài khoản đang đăng nhập, nên hãy dùng tài khoản có email thật để nhận mã.

---

## Cấu trúc project

```text
app/src/main/java/com/tdtu/mobilebanking/
├── auth/         Đăng nhập, đăng ký, quên mật khẩu, đổi mật khẩu lần đầu
├── officer/      Màn hình nhân viên: khách hàng, mở tài khoản, duyệt hồ sơ, nạp quầy
├── kyc/          eKYC CCCD và khuôn mặt (ML Kit + FaceNet TFLite)
├── profile/      Hồ sơ, đổi mật khẩu, đổi PIN
├── payment/      Tài khoản thanh toán, chuyển nội bộ, rút tiền, lịch sử, VNPay
├── transaction/  Màn xác nhận giao dịch chung và TransactionRepository
├── otp/          Gửi và kiểm tra OTP qua Gmail SMTP
├── saving/       Tiết kiệm, lãi suất, tất toán
├── mortgage/     Vay thế chấp, lịch trả nợ
├── utility/      Hóa đơn, nạp điện thoại, đặt vé, chuyển liên ngân hàng
├── map/          Bản đồ chi nhánh (Google Maps SDK + Routes API)
├── chatbot/      Trợ lý AI Gemini, điều hướng bằng deep link
├── seed/         Nạp dữ liệu mẫu (bản Debug)
└── common/       Model, tiện ích định dạng, danh mục ngân hàng, view dùng chung
```

---

## Hạn chế và hướng phát triển

Phần lớn hạn chế đến từ việc dùng Firebase gói Spark (không có Cloud Functions, Cloud Storage, Admin SDK).

1. **OTP sinh và kiểm tra ở client.** Mã OTP được băm SHA-256, giữ trong bộ nhớ app và gửi bằng JavaMail SMTP. Một số mạng/antivirus chặn cổng SMTP nên máy ảo có thể không gửi được mail.
   *Hướng phát triển:* chuyển OTP (hoặc SMS OTP) sang Cloud Functions.
2. **VNPay ký và kiểm tra ở client.** URL thanh toán ký HMAC-SHA512 trong app; khi VNPay trả về, app kiểm tra chữ ký, mã đơn và số tiền rồi mới cộng tiền.
   *Hướng phát triển:* đặt HashSecret ở backend và xử lý IPN phía server.
3. **Khóa cấu hình nằm trong `BuildConfig`.** Các khóa VNPay, SMTP, Gemini được nhúng lúc build. Nhóm chỉ dùng tài khoản sandbox/test riêng cho đồ án và sẽ thu hồi sau khi chấm.
4. **Ảnh eKYC lưu Base64 trong Firestore.** Không dùng Cloud Storage nên ảnh được nén (≤ 40 KB) và lưu cùng vector FaceNet 128 chiều trong `kyc/{uid}`. Sau khi `VERIFIED`, khách không tự ghi đè được nữa, chỉ nhân viên cập nhật.
   *Hướng phát triển:* lưu ảnh trên Cloud Storage, chống giả mạo khuôn mặt nâng cao hơn.
5. **Đổi email đăng nhập cần khách bấm link xác minh.** Nhân viên duyệt chỉ đổi `users.email`; email Firebase Auth đổi sau khi khách bấm link gửi tới email mới.
6. **Tất toán tiết kiệm chưa tính lãi khi đến hạn.** Hiện tất toán trả về tiền gốc; phần lãi chỉ hiển thị dự kiến.
7. **Mã PIN chưa dùng để xác nhận giao dịch.** Giao dịch đang xác thực bằng OTP và khuôn mặt; PIN chỉ được lưu và đổi trong hồ sơ.
8. **Giá vé và số tiền hóa đơn lấy từ dữ liệu client đọc.** Rules kiểm tra số dư và trạng thái hóa đơn nhưng không đối chiếu giá với danh mục.
   *Hướng phát triển:* tính tiền ở server.
9. **Chatbot:** `firebase-vertexai` cần gói Blaze nên app gọi Gemini REST bằng API key; không có key hoặc mất mạng thì dùng bộ phân tích từ khóa cục bộ.

---

## Tài liệu

- Sơ đồ Use Case, Class, ERD, kiến trúc, Sequence: [docs/diagrams.md](docs/diagrams.md)
- Schema Firestore: [docs/firebase-schema.md](docs/firebase-schema.md), Security Rules: [firestore.rules](firestore.rules)
- Dữ liệu test: [docs/du-lieu-test.md](docs/du-lieu-test.md)
- Kịch bản demo: [docs/kich-ban-demo-may-ao.md](docs/kich-ban-demo-may-ao.md), bản đầy đủ: [docs/kich-ban-demo.md](docs/kich-ban-demo.md)
- Tham khảo eKYC: Schroff et al., *FaceNet: A Unified Embedding for Face Recognition and Clustering*, CVPR 2015; model `facenet.tflite` (Apache-2.0, `shubham0204/FaceRecognition_With_FaceNet_Android`).
- Kiểm thử Security Rules (5 trường hợp trên Firebase Emulator): (1) chuyển nội bộ hợp lệ thành công; (2) khách tự sửa `balance` bị chặn; (3) khách tự sửa `role` bị chặn; (4) cộng tiền cho mình mà không trừ tài khoản nguồn bị chặn; (5) dùng lại `txId` bị chặn.
