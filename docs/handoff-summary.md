# Tổng hợp thay đổi & Handoff phiên làm việc (01/12/2026)

> File này lưu toàn bộ ngữ cảnh, danh sách file đã sửa/tạo, trạng thái Git/Build và các bước làm tiếp để phiên sau hoặc AI/thành viên khác tiếp nhận làm việc ngay mà không cần dò lại từ đầu.

---

## 1. Trạng thái Git & Build hiện tại

- **Nhánh đang đứng:** `Anh-wip`
- **Nhánh `Anh`:** đang ở `810126d [origin/Anh]` (chưa merge `Anh-wip` vào `Anh`).
- **Maps API key:** đã cấu hình trong `local.properties` (`maps.apiKey`) và `app/src/main/res/values/strings.xml` (`maps_api_key`).
- **Đã tích hợp trên `Anh-wip`:**
  - `6c86fcf`: Phần Dev B (`otp/`, `transaction/`, `payment/`) & Dev C (`utility/`, `map/`, `chatbot/`), `BackNav`, `firestore.rules`.
  - `90489da`: eKYC v2 (`mlkit-contour-geometry-v2`, `FaceCaptureController`, `nav_face_verify`, `fragment_kyc_face`) + Maps API key.
  - `bcb9696`: Chức năng 1.3a/b/c (Officer face enroll, Tất toán sổ tiết kiệm, Nạp tiền tại quầy + bypass officer).
  - Đợt chốt Bug Fixes + UI Polish + Unit Tests + Docs đồng bộ.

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

### Đợt B — Đã commit trong `90489da` & `bcb9696` trên `Anh-wip`

- **eKYC v2 (`90489da`):** `FaceEmbeddingHelper` (`mlkit-contour-geometry-v2`, `DEFAULT_THRESHOLD = 0.60`), `FaceCaptureController` (liveness chớp mắt 8s + 5 khung hình), `RealKycVerifier` (`nav_face_verify`), `KycFaceVerifyFragment`, `KycFaceEnrollFragment`, layout chung `fragment_kyc_face.xml` + `maps_api_key`.
- **Chức năng 1.3 (`bcb9696`):** Officer đăng ký khuôn mặt cho khách, tất toán sổ tiết kiệm (`SAVING_SETTLE` + nhãn `Đã tất toán`), nạp tiền tại quầy (`COUNTER_DEPOSIT` + bypass eKYC officer).

### Đợt C — Chốt lỗi, UI Polish, Unit Test & Release Build (01/12/2026)

- **Sửa lỗi trọng yếu:**
  - `AuthRepository.register` (`"customer"`) & `User.isOfficer()` (`"officer"`) khớp `firestore.rules`.
  - Tạo `nav_face_enroll.xml` mở thẳng `KycFaceEnrollFragment` khi Officer bấm đăng ký khuôn mặt cho khách (không còn đi qua `KycCccdFragment`).
  - `SavingListFragment` cộng và hiển thị `s.balance` (thay vì `s.principal`) và nhãn `✅ Đã tất toán` khi `balance <= 0`; `SavingDetailFragment` bổ sung `fromLabel`/`toLabel`.
  - `CustomerDetailFragment` thêm `fromLabel`/`toLabel` cho `COUNTER_DEPOSIT`, dùng `MoneyFormatter.parse`, giữ dialog mở khi lỗi nhập liệu; `AccountListAdapter` dùng `MoneyFormatter`.
  - Bổ sung guard `!isAdded() || binding == null` ở các Fragment async (`KycCccd`, `KycFaceEnroll`, `CustomerProfile`, `ProfileRequests`, `ProfileRequestDetail`, `ChangePassword`, `ChangePin`, `CreateCustomer`, `OpenAccount`, `TransactionHistory`).
- **UI Polish:**
  - `MoneyTextWatcher` cài `DigitsKeyListener("0123456789.")` để dấu chấm phân nhóm hoạt động đúng trên ô `number`, gắn đủ các màn nhập tiền (`Transfer`, `Withdraw`, `Interbank`, `VnPay`, `RateList`, `CustomerDetail`, `OpenAccount`).
  - Component `view_error_retry.xml` + `ErrorStateView` nút Thử lại cho 8 màn danh sách (+ `reload*` ở `SavingViewModel` / `MortgageViewModel`).
  - `TransactionHistoryFragment` nhóm theo ngày (`Hôm nay`, `Hôm qua`, `dd/MM/yyyy`), icon loại GD, dấu `−`/`+` theo màu.
  - App name `TDTU Bank`, launcher icon vector mới, hỗ trợ Dark Mode (`values-night/`), inline `setError`.
- **Unit Test & Docs:** Thêm `MoneyFormatterTest`, `SavingCalculatorTest`, `MortgageCalculatorTest`; đồng bộ `docs/diagrams.md`, `docs/use-case.md`, `docs/firebase-schema.md`, `docs/todolist.md`.

---

## 3. Việc thủ công trên Firebase Console & kiểm thử thiết bị

1. **Firebase Console (`mobile-banking-tdtu`):**
   - **Firestore → Rules:** Copy toàn bộ `firestore.rules` dán và **Publish**.
   - **Firestore → Indexes:** Tạo Index #5 cho `profileRequests` (`uid` Ascending, `status` Ascending, `createdAt` Descending).
   - **Firestore → Data (test eKYC thật với `customer1`):** `users/{uid_customer1}.kycStatus = "PENDING"`, xóa doc `kyc/{uid_customer1}` chứa `"PLACEHOLDER_EMBEDDING"`.
2. **Cấu hình khóa tùy chọn trong `local.properties`:** `smtp.*` (Gmail App Password), `vnp.*` (VNPay Sandbox), `gemini.apiKey` (`maps.apiKey` đã điền).
3. **Chạy kiểm thử trên Emulator / Máy thật (bản Debug):**
   - Officer (`officer@bank.tdtu.vn` / `Officer2024!`) → bấm **Nạp dữ liệu mẫu** (`btnSeedData`).
   - Test đăng ký mới, eKYC CCCD + Face, chuyển tiền `< 10M` / `>= 10M`, VNPay, tất toán tiết kiệm, nạp tại quầy, khoản vay, hóa đơn, bản đồ, chatbot.
   - Khi xong, merge `Anh-wip` → `Anh` nếu cần đồng bộ nhánh chính.
