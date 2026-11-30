# Dev A — Todolist (Cập nhật: 01/12/2026)

## ✅ Đã hoàn thành

### D1 — Setup & Auth
- [x] Project structure (MVVM, ViewBinding, Navigation Component)
- [x] `build.gradle` — Firebase BOM 33.10.0, CameraX, ML Kit, etc.
- [x] `AndroidManifest.xml` — permissions
- [x] `MainActivity.java` — single-activity NavHostFragment
- [x] `google-services.json`
- [x] Auth module: `AuthRepository`, `AuthViewModel`, `LoginFragment`, `RegisterFragment`, `ForgotPasswordFragment`
- [x] Models: `User`, `Account`, `CheckingAccount`, `SavingAccount`, `MortgageAccount`, `TxRequest`, `TxType`, `ProfileRequest`, `ErrorCodes`
- [x] Common contracts: `KycVerifier`, `OtpService`, `TransactionService`, `AccountRepository`
- [x] Stubs: `FakeKycVerifier`, `FakeOtpService`
- [x] Navigation graphs: `nav_root`, `nav_auth`, `nav_officer`, `nav_kyc`
- [x] Themes/Colors/Dimens Material3
- [x] Keystore release (`keystore/mobilebanking-release.jks`)

### D2 — Officer Module & Security Rules
- [x] `firestore.rules` v2 (validDebit, validCredit, isNewTx)
- [x] `OfficerKycHelper.java` — Secondary FirebaseApp, createCustomer, openAccounts
- [x] Officer UI: `OfficerHomeFragment`, `CreateCustomerFragment`, `OpenAccountFragment`
- [x] `docs/firebase-schema.md`, `docs/demo-accounts.md`, `docs/use-case.md`

### Firebase Console
- [x] Firebase project created, app registered
- [x] Email/Password auth enabled
- [x] SHA-1 release fingerprint added
- [x] Firestore database created
- [x] Security Rules deployed
- [x] Seed script run — 4 Auth users + Firestore data
- [x] Composite indexes (4/5 đã tạo thủ công, đang Building)

### D3 — Customer Profile, eKYC, Officer Profile Requests
- [x] A5: `CustomerProfileFragment` — view/edit profile, submit change requests
- [x] A5: `ChangePasswordFragment` — reauthenticate + updatePassword
- [x] A5: `ChangePinFragment` — SHA-256 hash PIN
- [x] A6: `ProfileRequestsFragment` — RecyclerView PENDING requests
- [x] A6: `ProfileRequestDetailFragment` — approve/reject batch write
- [x] A6: `ProfileRequestAdapter`
- [x] A4: `KycFaceEnrollFragment` — CameraX + ML Kit face detection + pseudo-embedding
- [x] A7: `KycCccdFragment` — CameraX + ML Kit TextRecognition, extract CCCD/name/DOB
- [x] A7: `KycResultFragment` — success/failure screen
- [x] `nav_account.xml` created (profile routes)

### Diagrams
- [x] `docs/diagrams.md` — Use Case, Class Diagram, ERD (PlantUML + Mermaid)
- [x] `.drawio` diagram files (use-case-tong-quan, use-case-chi-tiet, class-diagram, erd-collections, erd-schema)

### D4 — Bug Fixes
- [x] Bug 1: `firestore.rules` — thêm `pinHash`, `kycStatus` vào whitelist customer self-update
- [x] Bug 2: `firestore.rules` — cho phép customer tự write `kyc/{uid}` (face enroll, CCCD scan)
- [x] Bug 3: `nav_root.xml` — uncomment `nav_account` include
- [x] Bug 4: `ProfileRequestsFragment.java` — đổi orderBy `ASCENDING` → `DESCENDING` khớp index

### D4 — Code Features
- [x] **A4 Part 2: `KycFaceVerifyFragment.java`** — CameraX + ML Kit + cosine similarity (≥ 0.75) + liveness chớp mắt (`DialogFragment` overlay + `nav_kyc`)
- [x] **`RealKycVerifier.java`** + **`FaceEmbeddingHelper.java`** — implements `KycVerifier` & tách helper dùng chung với `KycFaceEnrollFragment`
- [x] **`fragment_kyc_face_verify.xml`** + **`bg_face_oval.xml`** — layout màn xác thực khuôn mặt
- [x] **A3: `CustomerDetailFragment.java`** — info khách, sửa thông tin khách, danh sách tài khoản, khóa/mở TK, chỉnh `dailyLimit`, mở thêm TK
- [x] **`AccountListAdapter.java`** — RecyclerView adapter cho danh sách tài khoản
- [x] **`fragment_customer_detail.xml`** + **`item_account_row.xml`** + **`bg_badge_rounded.xml`** — layouts
- [x] **`OfficerHomeFragment.java`** + **`fragment_officer_home.xml`** — thêm search customer (email / CCCD / SĐT / họ tên)
- [x] **`CustomerProfileFragment.java`** — thêm điều hướng eKYC, test `RealKycVerifier`, đăng xuất
- [x] **Gradle compile test** — `./gradlew.bat compileDebugJavaWithJavac` pass
- [x] **`signingConfigs.release`** — mở comment trong `app/build.gradle`
- [x] **Merge `origin/Sang` (`06ae336`)** — untrack `app/build/` khỏi Git
- [x] **Git commit D4 + push lên nhánh `Anh`**

### Merge Dev C (Hương) — 27/11/2026
- [x] Merge `origin/Hương` → `Anh` (commit `4be7b4a`): saving, mortgage, home, seed data, common utils, design system
- [x] **fix: gỡ 2 conflict markers** trong `nav_root.xml` và `fragment_customer_profile.xml`
- [x] **fix: dedup `md_theme_*` colors** — xóa duplicate khỏi `colors.xml`, giữ định nghĩa trong `colors_design.xml`
- [x] **fix: sửa style `Widget.Material3.Button.OutlinedButton` → `Widget.App.Button.Outlined`** trong `fragment_customer_profile.xml`
- [x] **fix: thêm rules cho 8 collection SeedData** vào `firestore.rules` (`banks`, `externalAccounts`, `bills`, `flights`, `movies`, `hotels`, `products`, `branches`)
- [x] **Compile test: BUILD SUCCESSFUL** (18s)
- [x] **Push commit `fdefbb8` lên `origin/Anh`**

### Hoàn thiện toàn bộ Dev B, Dev C còn lại & eKYC v2 (28–29/11/2026)
- [x] `BackNav.java` + cập nhật `ScreenHeader` & các màn con Profile/Officer/Auth
- [x] `EmailOtpService.java` (implements `OtpService`, SMTP + fallback debug Logcat `OTP`)
- [x] `TransactionRepository.java` + `ConfirmTransactionFragment.java` + `nav_transaction.xml` (precheck, eKYC, OTP, atomic commit cho cả `SAVING_DEPOSIT` mới, `MORTGAGE_PAYMENT`, `bills` `PAID`)
- [x] Dev B screens (`nav_payment.xml`): `AccountListFragment`, `CheckingDetailFragment`, `TransferFragment`, `WithdrawFragment`, `VnPayHelper` + `VnPayDepositFragment`, `TransactionHistoryFragment`
- [x] Dev C C4 & C8 (`nav_utility.xml`): `BillPaymentFragment`, `PhoneTopupFragment`, `CheckoutFragment`, `InterbankTransferFragment`
- [x] Dev C C5 & C6 (`nav_map.xml`, `nav_chatbot.xml`): `BranchMapFragment` (Haversine + Routes API WALK), `ChatbotFragment` (Gemini + fallback intent routing)
- [x] eKYC khuôn mặt v2 (`mlkit-contour-geometry-v2`): `FaceEmbeddingHelper`, `FaceCaptureController` (liveness chớp mắt + 5 frames), `RealKycVerifier` (`nav_face_verify`), `KycFaceVerifyFragment`, `KycFaceEnrollFragment` + `fragment_kyc_face.xml`
- [x] Cập nhật `firestore.rules` (thêm rule khách mở sổ `SAVING`, giảm `outstanding` `MORTGAGE_PAYMENT`, update `bills`)
- [x] Mở debug nút `SeedData` trên `OfficerHomeFragment`
- [x] Compile check: `compileDebugJavaWithJavac --no-daemon --offline` **BUILD SUCCESSFUL**
- [x] Update `docs/firebase-schema.md` (v1.1)

### Chốt lỗi & UI Polish + Release Build (30/11–01/12/2026)
- [x] Chức năng 1.3a/b/c: Officer đăng ký mặt (`nav_face_enroll` mở thẳng `KycFaceEnrollFragment`), Tất toán sổ tiết kiệm (`SAVING_SETTLE` + nhãn `Đã tất toán` trên `SavingListFragment` & `SavingDetailFragment` & `AccountListFragment`), Nạp tiền tại quầy (`COUNTER_DEPOSIT` + `fromLabel`/`toLabel` + bypass eKYC officer)
- [x] Sửa lỗi phân quyền chữ hoa/thường `role`: `AuthRepository` (`"customer"`) & `User.isOfficer()` (`"officer"`) khớp `firestore.rules`
- [x] Thêm guard `!isAdded() || binding == null` chống NPE ở `KycCccdFragment`, `KycFaceEnrollFragment`, `CustomerProfileFragment`, `ProfileRequestsFragment`, `ProfileRequestDetailFragment`, `ChangePasswordFragment`, `ChangePinFragment`, `CreateCustomerFragment`, `OpenAccountFragment`, `TransactionHistoryFragment`
- [x] UI Polish: `MoneyTextWatcher` + `DigitsKeyListener("0123456789.")` gắn đủ các màn nhập tiền (`Transfer`, `Withdraw`, `Interbank`, `VnPay`, `RateList`, `CustomerDetail`, `OpenAccount`)
- [x] UI Polish: Component `view_error_retry.xml` + `ErrorStateView` nút Thử lại cho 8 màn danh sách (+ `reload*` ViewModel)
- [x] UI Polish: Lịch sử giao dịch nhóm theo ngày (`Hôm nay`, `Hôm qua`, `dd/MM/yyyy`), icon loại GD, định dạng `−`/`+`
- [x] UI Polish: Đổi tên app `TDTU Bank`, icon ngân hàng vector, bảng màu Dark Mode (`values-night/`), inline `setError` trên form & dialog
- [x] Unit test JVM (`MoneyFormatterTest`, `SavingCalculatorTest`, `MortgageCalculatorTest`) + đồng bộ `docs/diagrams.md` & `docs/use-case.md`

---

## 🔧 Cần làm tiếp

### Firebase Console (cần làm thủ công trên trình duyệt)
- [ ] **Publish Security Rules mới** lên Firebase Console — copy toàn bộ `firestore.rules` (đã thêm SeedData + `SAVING_DEPOSIT` + `MORTGAGE_PAYMENT` + `bills`) → Publish
- [ ] **Tạo index #5** trên Firestore Console: collection `profileRequests`, fields `uid↑, status↑, createdAt↓`
- [ ] **Reset eKYC mẫu cho `customer1`** để test đăng ký & xác thực mặt thật:
  - `users/{uid_customer1}`: sửa `kycStatus` → `"PENDING"`
  - `kyc/{uid_customer1}`: xóa document chứa `PLACEHOLDER_EMBEDDING`

### D5–D7 — Kiểm thử thiết bị & Nộp bài
- [ ] **Chạy bản Debug trên emulator/máy thật**:
  - Đăng nhập Officer (`officer@bank.tdtu.vn`) → bấm **Nạp dữ liệu mẫu** (SeedData)
  - Đăng nhập `customer1` → làm eKYC thật → test xác thực khuôn mặt & chỉnh ngưỡng qua Logcat tag `FACE`
  - Test luồng chuyển tiền < 10M (OTP) và ≥ 10M (Face + OTP), VNPay, tiết kiệm + tất toán, nạp tại quầy, khoản vay, hóa đơn, bản đồ, chatbot
- [ ] **(Tùy chọn)** Điền thêm `gemini.apiKey`, `smtp.*`, `vnp.*` trong `local.properties` nếu demo dịch vụ thật thay vì chế độ debug Logcat/giả lập (`maps.apiKey` đã điền)
- [ ] Merge `Anh-wip` → `Anh` sau khi hài lòng, quay video demo & viết báo cáo nộp bài

---

## 📊 Tổng kết tiến độ

| Ngày | Kế hoạch | Trạng thái |
|------|----------|------------|
| D1   | Setup & Auth | ✅ Done |
| D2   | Officer Module & Rules | ✅ Done |
| D3   | Profile, eKYC, Diagrams | ✅ Done |
| D4   | Bug fixes + KycVerify + CustomerDetail + Compile check | ✅ Done |
| Merge C | Hương: Home, Saving, Mortgage, Seed, Common, Design system | ✅ Done (27/11) |
| D5   | Deploy Rules/Indexes + Build APK + Device test + Docs freeze | ⏳ Đang làm |
| D6   | APK release + Device test + Report | ⏳ Pending |
| D7   | Proofread & Submit | ⏳ Pending |

---

## Demo accounts

| Role | Email | Password |
|------|-------|----------|
| Officer | officer@bank.tdtu.vn | Officer2024! |
| Customer 1 | customer1@test.com | Customer2024! |
| Customer 3 | customer3@test.com | Customer2024! |
