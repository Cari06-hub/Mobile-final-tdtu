# Tổng hợp thay đổi & Handoff phiên làm việc (29/11/2026)

> File này lưu toàn bộ ngữ cảnh, danh sách file đã sửa/tạo, trạng thái Git/Build và các bước làm tiếp để phiên sau hoặc AI/thành viên khác tiếp nhận làm việc ngay mà không cần dò lại từ đầu.

---

## 1. Trạng thái Git & Build hiện tại

- **Nhánh đang đứng:** `Anh-wip` (HEAD: `6c86fcf`, đã push lên `origin/Anh-wip`).
- **Nhánh `Anh`:** đang ở `810126d [origin/Anh]` (chưa merge `Anh-wip` vào `Anh`).
- **Nhánh đồng đội:**
  - `origin/Hương`: `da218d4` (đã merge C1–C3, C7 vào `Anh` trước đó).
  - `origin/Sang`: `06ae336` (chưa có code mới; phần Dev B đã được viết bù trên `Anh-wip`).
- **Working tree hiện tại (chưa commit trên `Anh-wip`):** chứa bản nâng cấp **eKYC khuôn mặt v2 (`mlkit-contour-geometry-v2`)** và cập nhật tài liệu `docs/firebase-schema.md`, `docs/todolist.md`.
- **Trạng thái biên dịch:**
  - Lệnh `.\gradlew.bat compileDebugJavaWithJavac --no-daemon --offline` (với `JAVA_HOME="C:\Program Files\Android\Android Studio\jbr"`) → **BUILD SUCCESSFUL in 24s** (đã xác nhận compile sạch cho cả phần trong `6c86fcf` lẫn eKYC v2 trên working tree).
  - ⚠️ **Lưu ý APK:** File `app/build/outputs/apk/release/app-release.apk` build từ đợt trước (`810126d`) là **bản cũ**, CHƯA có code của `6c86fcf` và eKYC v2. Cần build lại sau khi test xong.

---

## 2. Chi tiết các thay đổi đã làm

### Đợt A — Đã commit trong `6c86fcf` trên `Anh-wip` (58 files: +5085 / -67)

#### 2.1. Hạ tầng chung, Back Navigation & Officer Debug
- **`app/src/main/java/com/tdtu/mobilebanking/common/BackNav.java`** *(mới)*: gom nút quay lại (`btnBack`) vào `OnBackPressedDispatcher` của Activity, hỗ trợ `hide(...)` cho các màn gốc.
- **`app/src/main/java/com/tdtu/mobilebanking/common/ui/ScreenHeader.java`**: gọi `BackNav.bind(fragment, header.btnBack)` thay cho `navigateUp()`.
- **Đồng bộ nút Quay lại ở các màn con:**
  - Thêm `<include android:id="@+id/header" layout="@layout/view_screen_header" />` + bind trong Java cho: `CustomerProfileFragment`, `ChangePasswordFragment`, `ChangePinFragment`, `ProfileRequestsFragment`, `ProfileRequestDetailFragment` (và thay `?attr/colorOnSurfaceVariant` bằng `@color/text_secondary`).
  - Đổi `btnBack` sang `BackNav.bind(...)` trong: `RegisterFragment`, `ForgotPasswordFragment`, `CreateCustomerFragment`, `CustomerDetailFragment`, `OpenAccountFragment`.
- **`OfficerHomeFragment.java` + `fragment_officer_home.xml`**: thêm nút `btnSeedData` (chỉ hiện khi `BuildConfig.DEBUG`) để Officer chạy `SeedData.uploadAll(...)` hợp lệ theo Rules.
- **`app/build.gradle`**: bật `buildFeatures.buildConfig = true`, đọc từ `local.properties` (mặc định `""` nếu chưa khai báo) cho 6 trường `BuildConfig`: `SMTP_USER`, `SMTP_APP_PASSWORD`, `VNP_TMN_CODE`, `VNP_HASH_SECRET`, `MAPS_API_KEY`, `GEMINI_API_KEY`.
- **`app/src/main/res/values/strings_banking.xml`** *(mới)*: toàn bộ chuỗi tiếng Việt cho `tx_*`, `pay_*`, `util_*`, `map_*`, `bot_*`.

#### 2.2. Security Rules (`firestore.rules`)
- Cho phép Officer tạo sổ `SAVING` với `balance == principal` (bên cạnh `balance == 0`).
- Cho phép Customer tạo tài khoản `SAVING` mới gắn atomic với giao dịch `SAVING_DEPOSIT` cùng `lastTxId` và `amount == balance == principal`.
- Thêm `validMortgagePayment(accId)` cho phép Customer giảm `outstanding` của tài khoản `MORTGAGE` (`0 <= new < old`) khi đi kèm giao dịch `MORTGAGE_PAYMENT` trừ tiền tài khoản nguồn hợp lệ.
- Cho phép Customer cập nhật `bills/{billId}` thành `status == 'PAID'` + `paidTxId` khớp với `transactions/{paidTxId}` có `meta.billId == billId` và `createdBy == request.auth.uid`.

#### 2.3. Phần Dev B — Lõi Giao dịch, OTP & Tài khoản (`otp/`, `transaction/`, `payment/`)
- **`otp/EmailOtpService.java`**: implement `OtpService` (6 số ngẫu nhiên, SHA-256 `(code|key|amount)`, TTL 60s, sai 3 lần `OTP_LOCKED`, cooldown gửi lại 30s `OTP_COOLDOWN`, gửi email TLS qua `javax.mail`; bản debug tự in mã ra Logcat tag `OTP` và cho phép test ngay nếu chưa điền SMTP trong `local.properties`).
- **`transaction/TransactionRepository.java`**:
  - `precheck(...)`: kiểm tra auth, `kycStatus == VERIFIED`, `config/limits.highValueThreshold` (mặc định 10.000.000 đ), quyền sở hữu & trạng thái `ACTIVE` nguồn, số dư, hạn mức ngày `dailyLimit` (trên `CHECKING`).
  - `commit(...)`: `runTransaction` nguyên tử cho trừ nguồn, cộng đích (`FieldValue.increment`), tạo mới sổ `SAVING` nếu `SAVING_DEPOSIT`, giảm `outstanding` nếu `MORTGAGE_PAYMENT`, tạo `transactions/{idempotencyKey}` đủ key theo Rules, và cập nhật `bills/{billId}` sau commit.
  - `historyQuery(...)` & `lookupDirectory(...)`.
- **`transaction/ConfirmTransactionFragment.java`** + **`fragment_confirm_transaction.xml`** + **`res/navigation/nav_transaction.xml`**: màn xác nhận duy nhất (`precheck` → `RealKycVerifier` nếu `>= threshold` → `EmailOtpService` → `commit` → biên lai → `goHome()`); chặn Back / `btnBack` hỏi hủy giao dịch.
- **`payment/AccountListFragment.java`** (`bankapp://navigate/accounts`): liệt kê tài khoản Thanh toán / Tiết kiệm / Khoản vay, bấm vào mở chi tiết tương ứng.
- **`payment/CheckingDetailFragment.java`** + **`fragment_checking_detail.xml`**: hiển thị số dư, hạn mức ngày, lối tắt Nạp VNPay / Chuyển khoản / Rút tiền / Lịch sử.
- **`payment/TransferFragment.java`** + **`fragment_transfer.xml`** (`bankapp://navigate/transfer`): tra cứu `accountDirectory/{accountNumber}`, tạo `TxRequest` `TRANSFER_INTERNAL`.
- **`payment/WithdrawFragment.java`** + **`fragment_withdraw.xml`**: rút tiền `WITHDRAW`.
- **`payment/VnPayHelper.java` & `VnPayDepositFragment.java`** + **`fragment_vnpay_deposit.xml`**: VNPay Sandbox v2.1.0 (HMAC-SHA512, tối đa 50.000.000 đ); bản debug có hộp thoại giả lập thành công nếu chưa cấu hình `vnp.*` trong `local.properties`.
- **`payment/TransactionHistoryFragment.java`** + **`fragment_transaction_history.xml`** + **`item_transaction.xml`** (`bankapp://navigate/history?month={month}&accountId={accountId}`): lọc theo tháng và theo tài khoản.
- **`res/navigation/nav_payment.xml`** & **`res/navigation/nav_root.xml`**: ghép `nav_transaction` và `nav_payment`.

#### 2.4. Phần Dev C còn lại — Utilities, Liên ngân hàng, Bản đồ, Chatbot
- **C4 Tiện ích & C8 Liên ngân hàng (`utility/` + `nav_utility.xml`):**
  - `BillPaymentFragment.java` (`bankapp://navigate/pay_bills`): tra/chọn hóa đơn `UNPAID` (`ELECTRIC`/`WATER`), gắn `meta.billId`.
  - `PhoneTopupFragment.java` (`bankapp://navigate/pay_phone`): chọn nhà mạng, nhập SĐT, chọn mệnh giá `TOPUP_PHONE`.
  - `CheckoutFragment.java` (`bankapp://navigate/booking`): 1 màn checkout chung 4 tab (`flights`, `movies`, `hotels`, `products`) → `CHECKOUT`.
  - `InterbankTransferFragment.java` (`bankapp://navigate/interbank`): đọc `banks`, tra `externalAccounts/{bankCode}_{accountNo}` → `TRANSFER_EXTERNAL`.
- **C5 Bản đồ (`map/BranchMapFragment.java` + `fragment_branch_map.xml` + `nav_map.xml`, `bankapp://navigate/branches`):**
  - Xin quyền vị trí (`FusedLocationProviderClient`, fallback tọa độ mẫu TDTU), lọc 3 chi nhánh gần nhất bằng Haversine, gọi Routes API `computeRoutes` (`travelMode = WALK`) vẽ polyline đi bộ ngắn nhất (fallback Haversine nếu chưa có key), mở Google Maps ngoài.
- **C6 Chatbot (`chatbot/ChatbotFragment.java` + `fragment_chatbot.xml` + `item_chat_message.xml` + `nav_chatbot.xml`, `bankapp://navigate/chatbot`):**
  - Gọi Gemini REST (`BuildConfig.GEMINI_API_KEY`) hoặc `FirebaseVertexAI` (`firebase-vertexai:16.2.0`), fallback nhận diện ý định cục bộ trên gói Spark, trả nút điều hướng `DeepLinkRouter` cho 5 route (`pay_phone`, `pay_bills`, `history`, `transfer`, `branches`).

---

### Đợt B — Đang nằm trên Working Tree của `Anh-wip` (chưa commit)

Nâng cấp eKYC khuôn mặt dùng chuẩn hóa hình học đường viền ML Kit (thay vì `mlkit-landmark-v1` cũ và thay cơ chế mở màn verify sang Navigation graph):
- **Sửa:**
  - `app/src/main/java/com/tdtu/mobilebanking/kyc/FaceEmbeddingHelper.java`: chuyển sang `MODEL_NAME = "mlkit-contour-geometry-v2"`, `DEFAULT_THRESHOLD = 0.60`, `embed(Face)` theo 9 `FaceContour` chuẩn hóa theo tâm & khoảng cách 2 mắt + góc xoay, `average`, `similarity` RMS, `readEmbedding` (từ chối `PLACEHOLDER_EMBEDDING` & v1), `toBase64Jpeg`.
  - `app/src/main/java/com/tdtu/mobilebanking/kyc/RealKycVerifier.java`: đọc `kyc/{uid}` (`Source.SERVER`), kiểm tra `readEmbedding` (báo `FACE_NOT_ENROLLED` nếu chưa có), mở `R.id.nav_face_verify` và nhận kết quả qua `FragmentResult` (`REQUEST_KEY`).
  - `app/src/main/java/com/tdtu/mobilebanking/kyc/ui/KycFaceVerifyFragment.java`: dùng `FaceCaptureController` + layout chung `fragment_kyc_face`, log điểm dưới tag `FACE`, thử tối đa 3 lần, trả kết quả qua `setFragmentResult` + `popBackStack()`.
  - `app/src/main/java/com/tdtu/mobilebanking/kyc/ui/KycFaceEnrollFragment.java`: dùng `FaceCaptureController` + `fragment_kyc_face`, ghi batch `kyc/{targetUid}` (merge) + `users/{targetUid}.kycStatus = "VERIFIED"`, xong điều hướng tới `action_face_enroll_to_result` (`KycResultFragment`, fallback `popBackStack()`).
  - `app/src/main/res/navigation/nav_kyc.xml` & `app/src/main/res/navigation/nav_root.xml`: trỏ `tools:layout` về `@layout/fragment_kyc_face` và include `nav_face_verify`.
  - `docs/firebase-schema.md` (lên v1.1) & `docs/todolist.md`.
- **Tạo mới:**
  - `app/src/main/java/com/tdtu/mobilebanking/kyc/FaceCaptureController.java` (liveness chớp mắt trong 8s + thu 5 khung hình trung bình).
  - `app/src/main/res/layout/fragment_kyc_face.xml` (layout dùng chung cho enroll & verify).
  - `app/src/main/res/navigation/nav_face_verify.xml`.
- **Đã xóa:** `app/src/main/res/layout/fragment_kyc_face_enroll.xml`, `app/src/main/res/layout/fragment_kyc_face_verify.xml`.

---

## 3. Việc cần làm tiếp ở phiên sau (theo thứ tự)

1. **Commit đợt B lên `Anh-wip`** (sau khi rà lại diff):
   - Lưu các thay đổi eKYC v2 + `docs/` vào Git để không mất khi chuyển nhánh.
2. **Thao tác thủ công trên Firebase Console (`mobile-banking-tdtu`):**
   - **Firestore → Rules:** Copy toàn bộ `firestore.rules` hiện tại dán và **Publish**.
   - **Firestore → Indexes:** Tạo nốt Index #5 cho `profileRequests` (`uid` Ascending, `status` Ascending, `createdAt` Descending).
   - **Firestore → Data (để test eKYC thật với `customer1`):**
     - `users/{uid_customer1}`: đổi `kycStatus` thành `PENDING`.
     - `kyc/{uid_customer1}`: xóa document chứa `"PLACEHOLDER_EMBEDDING"`.
3. **Cấu hình `local.properties` (tùy chọn trước khi test bản Release / demo đầy đủ):**
   - `smtp.user` & `smtp.password` (Gmail App Password 16 ký tự nếu cần gửi email OTP thật).
   - `vnp.tmnCode` & `vnp.hashSecret` (VNPay Sandbox).
   - `maps.apiKey` (hoặc sửa `maps_api_key` trong `app/src/main/res/values/strings.xml`) và bật Maps SDK + Routes API.
   - `gemini.apiKey` (nếu dùng Gemini Developer API miễn phí trên gói Spark).
4. **Chạy app bản Debug để test end-to-end (Android Studio Run hoặc `assembleDebug`):**
   - Đăng nhập Officer (`officer@bank.tdtu.vn` / `Officer2024!`) → bấm **Nạp dữ liệu mẫu** (`btnSeedData`) để đổ dữ liệu `rates`, `banks`, `externalAccounts`, `bills`, `flights`, `movies`, `hotels`, `products`, `branches`.
   - Đăng nhập `customer1@test.com` (`Customer2024!`) → vào Hồ sơ → eKYC (CCCD + Face Enroll) → sau đó test Xác thực khuôn mặt và lọc **Logcat tag `FACE`** (5 lần chính chủ + 5 lần người khác) để tinh chỉnh `DEFAULT_THRESHOLD` hoặc trường `threshold` trên Firestore.
   - Test chuyển khoản `< 10 triệu` (OTP qua Logcat tag `OTP` / email), `>= 10 triệu` (Face + OTP), sai OTP 3 lần, bấm Back khi đang xác nhận / WebView VNPay, gửi tiết kiệm, trả mortgage, hóa đơn, nạp ĐT, checkout, liên ngân hàng, bản đồ, chatbot.
5. **Chốt phát hành & nộp bài:**
   - Merge `Anh-wip` → `Anh` và push lên `origin/Anh` (nếu muốn đồng bộ nhánh chính).
   - Build lại `.\gradlew.bat assembleRelease --no-daemon` để cập nhật `app/build/outputs/apk/release/app-release.apk`.
   - Cập nhật `docs/diagrams.md` nếu cần + hoàn thiện báo cáo & quay video demo.
