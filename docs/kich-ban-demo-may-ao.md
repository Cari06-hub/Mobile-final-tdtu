# Kịch bản demo trên máy ảo — SHA Bank (~5 phút)

> Bản rút gọn của `kich-ban-demo.md`, quay trên máy ảo Android Studio (Demo API 34).
> Mỗi cảnh: **[Làm]** thao tác trên máy — **[Nói]** câu đọc. Cột thời gian là mốc gợi ý.
> Thiếu thời gian thì bỏ các dòng ghi _(bỏ được)_ → còn khoảng 3 phút 30 giây.

---

## A. Chuẩn bị (không quay) — làm trước 15 phút

**1. Máy ảo**
- [ ] Device Manager → ✏️ máy ảo → **Show Advanced Settings** → **Front camera: Webcam0** (để quét khuôn mặt bằng webcam laptop) → Finish → **Cold Boot Now**.
- [ ] Máy ảo → ⋯ (Extended controls) → **Location** → đặt vị trí TDTU Q.7 (10.7326, 106.6992) → **Set location**.
- [ ] Cài bản mới nhất: `git pull origin Anh-wip` rồi `.\gradlew installDebug`.

**2. OTP email phải gửi được trên máy ảo** (quan trọng nhất)
- [ ] PowerShell: `Test-NetConnection smtp.gmail.com -Port 587` → phải ra `TcpTestSucceeded : True`.
- [ ] Thử 1 giao dịch nhỏ. Nếu báo "Không gửi được email OTP": tắt **tính năng quét email** của phần mềm diệt virus, hoặc cho laptop bắt **4G phát từ điện thoại** rồi thử lại.
- [ ] Mở Gmail của tài khoản demo trên trình duyệt laptop, để sẵn một tab bên cạnh máy ảo.

**3. Dữ liệu**
- [ ] Firebase Console → Firestore → Rules: dán `firestore.rules` mới nhất → **Publish**.
- [ ] Đăng nhập nhân viên → **Nạp dữ liệu mẫu** (ngân hàng, hóa đơn, vé, chi nhánh).
- [ ] Khách 1 có số dư ≥ 15.000.000 ₫ (thiếu thì nhân viên **Nạp tiền tại quầy**).
- [ ] Khách 1 đã **đăng ký khuôn mặt bằng chính webcam máy ảo** (đăng ký bằng điện thoại thì vector khác, quét trên máy ảo dễ báo không khớp).
- [ ] Khách 1 có 1 khoản vay thế chấp (nhân viên mở trong hồ sơ khách).
- [ ] Có sẵn 1 **yêu cầu sửa hồ sơ** đang chờ (khách 2 gửi đổi địa chỉ).
- [ ] Ghi ra giấy **số tài khoản thật của khách 2** (xem trong hồ sơ khách 2 ở màn nhân viên).
- [ ] `local.properties` đã có `vnp.tmnCode`, `vnp.hashSecret`, `gemini.apiKey`, `maps.apiKey`, `smtp.*` rồi mới build.

| Vai trò | Email | Mật khẩu |
|---|---|---|
| Nhân viên | `officer@bank.tdtu.vn` | `Officer2024!` |
| Khách 1 (người gửi) | `customer1@test.com` | `Customer2024!` |
| Khách 2 (người nhận) | `customer2@test.com` | `Customer2024!` |

Dữ liệu khi demo: liên ngân hàng **VCB – 0071000654321 – TRAN THI BICH**; hóa đơn **PE0100001**;
nạp ĐT **0912345678** (VinaPhone); thẻ VNPay **NCB – 9704198526191432198 – NGUYEN VAN A – 07/15 – OTP 123456**.

**Quay màn hình:** Android Studio → Running Devices → ⋮ → **Record screen**, hoặc OBS quay cả máy ảo + tab Gmail.

---

## B. Kịch bản quay

### 0:00 — Mở đầu (15s)
**[Làm]** App đang ở màn Đăng nhập.
**[Nói]** Nhóm em xin demo ứng dụng ngân hàng **SHA Bank**, viết bằng Java, dùng Firebase Authentication và Cloud Firestore, có hai vai trò: nhân viên và khách hàng.

### 0:15 — Nhân viên (45s)
**[Làm]** Đăng nhập `officer@bank.tdtu.vn` → gõ "An" tìm khách → mở hồ sơ → bấm 1 tài khoản để thấy menu **Khóa / Đổi hạn mức** → quay lại.
**[Nói]** Nhân viên tìm khách theo tên, CCCD hoặc số điện thoại, xem các tài khoản thanh toán, tiết kiệm, vay; có thể khóa tài khoản và đổi hạn mức ngày.

**[Làm]** **Lãi suất** → sửa kỳ hạn 12 tháng thành 7,8% → Lưu. **Yêu cầu sửa hồ sơ** → mở yêu cầu → **Duyệt**.
**[Nói]** Nhân viên cập nhật lãi suất tiết kiệm và duyệt yêu cầu sửa thông tin của khách. Khách không tự sửa được SĐT, email.

_(bỏ được)_ **Tạo khách hàng** → chỉ mở form, nói: hệ thống chặn trùng CCCD, số điện thoại và bắt đổi mật khẩu lần đầu.

**[Làm]** Đăng xuất.

### 1:00 — Khách hàng: trang chủ (15s)
**[Làm]** Đăng nhập `customer1@test.com` → bấm 👁 ẩn/hiện số dư.
**[Nói]** Trang chủ khách hàng hiện số dư thật, cập nhật tức thời sau mỗi giao dịch, cùng các dịch vụ và giao dịch gần đây.

### 1:15 — Chuyển tiền nội bộ + OTP + biên lai (40s)
**[Làm]** **Chuyển tiền** → nhập số TK khách 2 → **Kiểm tra** (hiện tên) → 200.000 → Tiếp tục → **Xác nhận** → lấy OTP ở tab Gmail → nhập → biên lai.
**[Nói]** App tra tên người nhận để tránh chuyển nhầm. Mọi giao dịch đều qua một màn xác nhận chung và mã **OTP gửi email** có hiệu lực 60 giây, sai 3 lần thì hủy. Tiền được trừ, cộng và ghi lịch sử trong **một Firestore transaction**, Security Rules kiểm tra số dư và chống ghi trùng. Đây là biên lai giao dịch, có thể chia sẻ.

**[Làm]** **Về trang chủ** → số dư đã giảm.

### 1:55 — Giao dịch lớn: xác thực khuôn mặt (30s)
**[Làm]** Chuyển 10.000.000 cho khách 2 → Xác nhận → màn camera → nhìn webcam, **chớp mắt** → OTP → biên lai ghi "Khuôn mặt + OTP".
**[Nói]** Từ 10 triệu trở lên, app bắt xác thực khuôn mặt: ML Kit phát hiện mặt và kiểm tra chớp mắt chống ảnh giả, FaceNet so khớp với khuôn mặt đã đăng ký eKYC, đạt ngưỡng mới cho nhập OTP.

### 2:25 — Liên ngân hàng (20s)
**[Làm]** **Liên ngân hàng** → bấm ô chọn ngân hàng (danh sách có logo) → gõ "vcb" → chọn → nhập `0071000654321` → bấm Xong → hiện **TRAN THI BICH** → 300.000 → Tiếp tục → OTP.
**[Nói]** Chuyển liên ngân hàng hỗ trợ 24 ngân hàng có logo và tìm kiếm; nhập số tài khoản là tự tra tên chủ tài khoản.

### 2:45 — Nạp tiền VNPay (30s)
**[Làm]** **Nạp tiền** → 100.000 → trang VNPay Sandbox → Thẻ nội địa → NCB → nhập thẻ test → OTP `123456` → quay về app → xác nhận OTP email → biên lai.
**[Nói]** Nạp tiền qua cổng VNPay Sandbox. Link thanh toán ký HMAC-SHA512; khi VNPay trả về, app kiểm tra chữ ký, mã đơn và số tiền rồi mới cộng.

### 3:15 — Hóa đơn + nạp điện thoại (25s)
**[Làm]** **Điện, nước** → nhập `PE0100001` → Tra cứu → bấm hóa đơn → OTP.
**[Nói]** Tra hóa đơn theo mã khách hàng; thanh toán xong hóa đơn chuyển sang đã thanh toán, không trả được lần hai.

**[Làm]** **Nạp điện thoại** → gõ `0912345678` → nút **VinaPhone** tự sáng → chọn 100k → Tiếp tục. _(dừng ở màn xác nhận, bấm Hủy để tiết kiệm thời gian)_
**[Nói]** Nạp điện thoại tự nhận nhà mạng theo đầu số.

### 3:40 — Đặt vé (15s) _(bỏ được)_
**[Làm]** **Vé & khách sạn** → chọn 1 chuyến bay → bảng chọn số lượng bấm **+** lên 2 vé → tổng tiền đổi → Thanh toán → Hủy.
**[Nói]** Đặt vé máy bay, vé phim, khách sạn, mua sắm dùng chung một luồng thanh toán.

### 3:55 — Tiết kiệm + vay thế chấp (35s)
**[Làm]** **Tiết kiệm** → thấy kỳ 12 tháng **7,8%** (vừa sửa) → Mở sổ 2.000.000 → xem lãi dự kiến → xác nhận OTP → mở chi tiết sổ, bảng lãi theo tháng.
**[Nói]** Khách thấy ngay lãi suất nhân viên vừa cập nhật, mở sổ online, xem trước tiền lãi và bảng lãi từng tháng.

**[Làm]** **Khoản vay** → mở khoản vay → bảng lịch trả nợ → **Trả kỳ** → OTP → dư nợ giảm.
**[Nói]** Khoản vay thế chấp tính theo phương pháp niên kim, hỗ trợ trả hàng tháng hoặc 2 tuần một lần; trả kỳ nào thì dư nợ gốc giảm đúng phần gốc của kỳ đó.

### 4:30 — Lịch sử giao dịch (15s)
**[Làm]** **Lịch sử** → bấm tab tháng, bấm **Tiền vào / Tiền ra**.
**[Nói]** Lịch sử nhóm theo ngày, lọc theo tháng và tiền vào, tiền ra; thấy đủ các giao dịch vừa làm.

### 4:45 — Chi nhánh + Trợ lý AI (30s)
**[Làm]** **Chi nhánh** → cho phép vị trí → chọn chi nhánh gần nhất → hiện đường đi.
**[Nói]** Tìm chi nhánh gần nhất bằng Google Maps và vẽ đường đi.

**[Làm]** **Trợ lý** → gõ "tôi muốn thanh toán tiền điện" → bấm nút mở chức năng.
**[Nói]** Trợ lý dùng Gemini hiểu câu hỏi tiếng Việt và mở thẳng chức năng tương ứng.

### 5:15 — Kết (10s) _(eKYC CCCD bỏ được)_
**[Làm]** **Cá nhân** → hồ sơ, đổi PIN, eKYC.
**[Nói]** Ngoài ra khách đổi mật khẩu, mã PIN, và làm eKYC bằng quét CCCD và đăng ký khuôn mặt. Phần demo của nhóm em đến đây là hết, em cảm ơn thầy đã theo dõi.

---

## C. Nếu gặp sự cố khi quay

| Sự cố | Cách xử lý nhanh |
|---|---|
| "Không gửi được email OTP" | Đổi laptop sang 4G điện thoại, hoặc tắt quét email của antivirus, quay lại cảnh đó |
| OTP hết hạn (60s) | Bấm **Gửi lại** (sau 30s) |
| Quét mặt báo không khớp | Ngồi đủ sáng, nhìn thẳng webcam; nếu vẫn lỗi thì đăng ký lại khuôn mặt bằng webcam máy ảo |
| VNPay trắng / không tải | Máy ảo mất mạng → Cold Boot Now |
| Bản đồ không hiện vị trí | Extended controls → Location → **Set location** lại |
| Chatbot không trả lời AI | Vẫn trả lời bằng từ khóa cục bộ và có nút mở chức năng, demo tiếp bình thường |
