# Kịch bản quay demo — SHA Bank (Mobile Banking TDTU)

> Thời lượng dự kiến: **12–15 phút**. Mỗi cảnh có **[Thao tác]** (làm gì trên máy) và **[Nói]** (câu đọc khi quay).
> Đọc chậm, mỗi câu nói xong mới bấm. Phần _(tuỳ chọn)_ có thể bỏ nếu thiếu thời gian.

---

## 0. Chuẩn bị trước khi quay (không quay phần này)

- [ ] Cài bản APK mới nhất, đăng xuất sẵn, máy có mạng + bật vị trí.
- [ ] Đăng nhập Officer 1 lần, bấm **Nạp dữ liệu mẫu** (bản Debug) để có hóa đơn, ngân hàng, vé, chi nhánh.
- [ ] `customer1@test.com` có số dư ≥ 15.000.000 ₫ (nếu thiếu: Officer **Nạp tiền tại quầy** trước).
- [ ] `customer1` đã đăng ký khuôn mặt (Hồ sơ → eKYC khuôn mặt) để demo giao dịch lớn.
- [ ] Mở hộp thư Gmail của tài khoản demo trên máy tính/điện thoại phụ để lấy OTP.
- [ ] Chuẩn bị 1 CCCD thật/ảnh CCCD để quét eKYC.
- [ ] Tắt thông báo, sạc pin, bật "Không làm phiền".

| Vai trò | Email | Mật khẩu |
|---|---|---|
| Nhân viên | `officer@bank.tdtu.vn` | `Officer2024!` |
| Khách 1 (người gửi) | `customer1@test.com` | `Customer2024!` |
| Khách 2 (người nhận) | `customer2@test.com` | `Customer2024!` |

Dữ liệu dùng khi demo:
- Số TK khách 1: `100000000001` — khách 2: `100000000002`
- Chuyển liên ngân hàng: **VCB – 0071000654321 – TRAN THI BICH**
- Hóa đơn điện: **PE0100001** (685.400 ₫) — nước: **SW0200001**
- Ngưỡng giao dịch lớn (cần quét mặt): **10.000.000 ₫**
- Thẻ test VNPay Sandbox: NCB – `9704198526191432198` – NGUYEN VAN A – `07/15` – OTP `123456`

---

## 1. Mở đầu (≈ 40 giây)

**[Thao tác]** Mở app, dừng ở màn Đăng nhập.

**[Nói]**
> Xin chào thầy/cô. Nhóm em xin trình bày đồ án môn Phát triển ứng dụng di động: ứng dụng ngân hàng **SHA Bank**.
> App viết bằng **Java trên Android**, kiến trúc **single-activity** với Navigation Component, ViewBinding và mô hình MVVM.
> Backend dùng **Firebase Authentication** và **Cloud Firestore**; dữ liệu được bảo vệ bằng **Security Rules** kiểm tra số dư, quyền và chống giao dịch trùng.
> App có hai vai trò: **Nhân viên ngân hàng** và **Khách hàng**. Em sẽ demo phần nhân viên trước, sau đó tới khách hàng.

---

## 2. Giao diện & Đăng nhập (≈ 40 giây)

**[Thao tác]** Chỉ vào header, các ô nhập, 3 ô lối tắt dưới cùng. Bấm "Quên mật khẩu?" rồi quay lại.

**[Nói]**
> Giao diện được thiết kế trên **Figma** với tông xanh lá, font Be Vietnam Pro, rồi chuyển sang XML; app hỗ trợ cả chế độ sáng và tối.
> Màn đăng nhập có quên mật khẩu — Firebase gửi link đặt lại qua email — và đăng ký mở tài khoản mới.
> Hệ thống tự phân quyền sau khi đăng nhập: tài khoản nhân viên vào trang quản trị, khách hàng vào trang chủ.

---

## 3. Phần Nhân viên (≈ 3 phút)

**[Thao tác]** Đăng nhập `officer@bank.tdtu.vn`.

**[Nói]**
> Em đăng nhập bằng tài khoản nhân viên.

### 3.1 Tìm & xem khách hàng
**[Thao tác]** Gõ "An" hoặc CCCD `079000000002` vào ô tìm kiếm → mở hồ sơ Nguyễn Văn An.

**[Nói]**
> Nhân viên tìm khách theo email, CCCD, số điện thoại hoặc họ tên. Trong hồ sơ khách có thông tin cá nhân và danh sách tài khoản: thanh toán, tiết kiệm, vay thế chấp.
> Nhân viên có thể **khóa/mở tài khoản** và **chỉnh hạn mức giao dịch trong ngày**.

### 3.2 Tạo khách hàng mới + mở tài khoản
**[Thao tác]** Quay lại → **Tạo khách hàng** → nhập họ tên, email thật, SĐT, CCCD, ngày sinh → Lưu → **Mở tài khoản thanh toán**.

**[Nói]**
> Khi khách tới quầy, nhân viên tạo hồ sơ và tài khoản đăng nhập cho khách. App kiểm tra trùng CCCD và số điện thoại.
> Mật khẩu tạm được gửi cho khách; lần đầu đăng nhập khách **bắt buộc đổi mật khẩu**.
> Sau đó nhân viên mở tài khoản thanh toán, hệ thống sinh số tài khoản riêng.

### 3.3 Nạp tiền tại quầy
**[Thao tác]** Chọn khách 1 → **Nạp tiền tại quầy** → 1.000.000 → Xác nhận.

**[Nói]**
> Khách nộp tiền mặt tại quầy, nhân viên ghi nhận giao dịch nạp tiền. Mọi thay đổi số dư đều chạy trong **Firestore transaction** và được Security Rules kiểm tra.

### 3.4 Quản lý lãi suất & duyệt yêu cầu sửa hồ sơ
**[Thao tác]** Mở **Lãi suất** → sửa kỳ hạn 12 tháng từ 7,5% lên 7,8% → Lưu. Mở **Yêu cầu sửa hồ sơ** → mở 1 yêu cầu → Duyệt.

**[Nói]**
> Nhân viên cập nhật lãi suất các kỳ hạn tiết kiệm; khách sẽ thấy lãi suất mới ngay.
> Khách không được tự sửa thông tin quan trọng như họ tên, CCCD; họ gửi yêu cầu và nhân viên **duyệt hoặc từ chối** tại đây.

**[Thao tác]** Đăng xuất.

---

## 4. Phần Khách hàng (≈ 7–8 phút)

**[Thao tác]** Đăng nhập `customer1@test.com`.

### 4.1 Trang chủ
**[Thao tác]** Bấm con mắt ẩn/hiện số dư, chạm số tài khoản để sao chép, cuộn xuống.

**[Nói]**
> Đây là trang chủ của khách hàng Nguyễn Văn An. Card trên cùng là tài khoản thanh toán mặc định với số dư thật lấy từ Firestore; có thể ẩn số dư, chạm để sao chép số tài khoản.
> Ba nút nhanh: chuyển tiền, nạp tiền, rút tiền. Bên dưới là lưới dịch vụ, ưu đãi tiết kiệm, thanh toán hóa đơn và **giao dịch gần đây**.

### 4.2 Chuyển tiền nội bộ + OTP (chức năng chính)
**[Thao tác]** **Chuyển tiền** → nhập `100000000002` → **Kiểm tra** → hiện "LÊ THỊ BÌNH" → số tiền 200.000 → nội dung "demo chuyen tien" → Tiếp tục.

**[Nói]**
> Khách nhập số tài khoản người nhận, bấm kiểm tra thì app tra cứu và hiện đúng tên chủ tài khoản để tránh chuyển nhầm.

**[Thao tác]** Màn Xác nhận → **Xác nhận** → mở Gmail lấy OTP → nhập.

**[Nói]**
> Trước khi trừ tiền, app hiện màn xác nhận và yêu cầu **mã OTP gửi qua email**. Mã có hiệu lực giới hạn, nhập sai nhiều lần sẽ bị khóa tạm.
> Sau khi OTP đúng, giao dịch được ghi bằng một **transaction** duy nhất: trừ tài khoản nguồn, cộng tài khoản đích và ghi lịch sử. Security Rules chặn mọi trường hợp tự cộng tiền hoặc dùng lại mã giao dịch.

**[Thao tác]** Màn biên lai/kết quả → về trang chủ, số dư đã giảm.

### 4.3 Giao dịch lớn — xác thực khuôn mặt
**[Thao tác]** Chuyển tiếp 10.000.000 ₫ cho `100000000002` → Xác nhận → OTP → màn quét khuôn mặt → nhìn camera, chớp mắt.

**[Nói]**
> Với giao dịch từ **10 triệu đồng** trở lên, ngoài OTP app còn yêu cầu **xác thực khuôn mặt**.
> App dùng **ML Kit** để phát hiện khuôn mặt và kiểm tra người thật qua việc **chớp mắt**, sau đó dùng mô hình **FaceNet TFLite** tạo vector 128 chiều và so sánh độ tương đồng cosine với khuôn mặt đã đăng ký eKYC. Đạt ngưỡng thì giao dịch mới được thực hiện.

_(tuỳ chọn)_ Che mặt / đưa người khác quét để thấy báo **không khớp**.

### 4.4 Chuyển liên ngân hàng
**[Thao tác]** **Liên ngân hàng** → chọn **Vietcombank** → `0071000654321` → hiện TRAN THI BICH → 300.000 → OTP.

**[Nói]**
> Chuyển liên ngân hàng: khách chọn ngân hàng nhận, app tra tên chủ tài khoản rồi đi qua cùng quy trình xác nhận và OTP.

### 4.5 Nạp tiền qua VNPay & Rút tiền
**[Thao tác]** Trang chủ → **Nạp tiền** → 500.000 → trang VNPay Sandbox → chọn NCB, nhập thẻ test → OTP `123456` → quay về app.

**[Nói]**
> Nạp tiền qua cổng **VNPay Sandbox**. URL thanh toán được ký **HMAC-SHA512**, khi VNPay trả kết quả app kiểm tra lại chữ ký rồi mới cộng tiền.

**[Thao tác]** **Rút tiền** → 200.000 → xác nhận.

**[Nói]**
> Rút tiền kiểm tra số dư và hạn mức rút trong ngày.

### 4.6 Thanh toán hóa đơn & nạp điện thoại
**[Thao tác]** **Điện, nước** → nhập `PE0100001` → Tra cứu → hiện 685.400 ₫ EVN HCMC → Thanh toán → OTP.

**[Nói]**
> Thanh toán hóa đơn điện nước: tra cứu theo mã khách hàng, app hiện kỳ hóa đơn và số tiền; thanh toán xong hóa đơn chuyển sang trạng thái **đã thanh toán**, không trả được lần hai.

_(tuỳ chọn)_ **Nạp điện thoại** → chọn nhà mạng, mệnh giá → OTP.

### 4.7 Vé & khách sạn (checkout)
**[Thao tác]** **Vé & khách sạn** → Vé máy bay SGN → HAN → chọn chuyến → Thanh toán. _(tuỳ chọn: phim, khách sạn, mua sắm)_

**[Nói]**
> Mục tiện ích có đặt vé máy bay, vé phim, khách sạn và mua sắm, dùng chung một luồng thanh toán và xác thực.

### 4.8 Tiết kiệm
**[Thao tác]** **Tiết kiệm** → xem bảng lãi suất (thấy 7,8% vừa sửa) → Mở sổ 12 tháng, 2.000.000 → xem tiền lãi dự kiến → xác nhận. Mở chi tiết sổ.

**[Nói]**
> Khách xem lãi suất mới nhất — đúng mức nhân viên vừa cập nhật — và mở sổ tiết kiệm online. App tính trước tiền lãi khi đáo hạn; trong chi tiết sổ có thể tất toán.

### 4.9 Khoản vay thế chấp
**[Thao tác]** **Khoản vay** → xem dư nợ, kỳ trả tiếp theo → **Lịch trả nợ đầy đủ** → trả kỳ này.

**[Nói]**
> Với khoản vay thế chấp, app tính **lịch trả nợ theo phương pháp niên kim** — mỗi kỳ trả cùng một số tiền, gồm gốc và lãi — và cho phép trả kỳ hiện tại.

### 4.10 Lịch sử giao dịch
**[Thao tác]** Nút chuông / **Lịch sử** → lọc theo tháng.

**[Nói]**
> Lịch sử giao dịch nhóm theo ngày, tiền vào màu xanh, tiền ra màu đỏ, lọc được theo tháng. Có thể thấy đủ các giao dịch vừa thực hiện.

### 4.11 Chi nhánh gần nhất
**[Thao tác]** **Chi nhánh** → cho phép vị trí → chọn chi nhánh gần nhất → hiện đường đi bộ.

**[Nói]**
> Tìm chi nhánh dùng **Google Maps SDK**, sắp xếp theo khoảng cách tới vị trí hiện tại, và vẽ đường đi bộ bằng **Routes API**.

### 4.12 Trợ lý SHA (Chatbot AI)
**[Thao tác]** **Trợ lý** → gõ "tôi muốn thanh toán tiền điện" → bot trả lời + nút mở màn Hóa đơn → bấm.

**[Nói]**
> Trợ lý SHA dùng **Gemini** để hiểu câu hỏi tiếng Việt và trả về **deep link** mở thẳng chức năng tương ứng. Khi mất mạng hoặc chưa có API key, app tự chuyển sang bộ phân tích từ khóa cục bộ.

### 4.13 Hồ sơ cá nhân & eKYC
**[Thao tác]** **Cá nhân** → xem hồ sơ → **Gửi yêu cầu sửa** (đổi địa chỉ) → **Đổi PIN** → mở **eKYC CCCD** → quét CCCD → các ô tự điền.

**[Nói]**
> Ở hồ sơ, khách đổi mật khẩu, đổi mã PIN, và gửi yêu cầu sửa thông tin cho nhân viên duyệt.
> eKYC gồm hai bước: quét **CCCD** bằng **ML Kit OCR** để tự đọc số CCCD, họ tên, ngày sinh; và đăng ký **khuôn mặt** để dùng cho các giao dịch lớn.

_(tuỳ chọn)_ Đăng xuất → đăng nhập `customer2@test.com` → trang chủ thấy **+200.000 ₫ từ Nguyễn Văn An** trong giao dịch gần đây.

**[Nói]**
> Đăng nhập tài khoản người nhận, có thể thấy số tiền vừa chuyển đã về.

---

## 5. Kết thúc (≈ 40 giây)

**[Thao tác]** Quay lại trang chủ.

**[Nói]**
> Tóm lại, SHA Bank đáp ứng các chức năng: đăng nhập phân quyền, quản trị cho nhân viên, các loại tài khoản thanh toán, tiết kiệm, vay; chuyển tiền nội bộ và liên ngân hàng; nạp tiền VNPay, rút tiền; thanh toán hóa đơn, tiện ích; bản đồ chi nhánh và trợ lý AI.
> Bảo mật nhiều lớp với **OTP email**, **xác thực khuôn mặt** cho giao dịch lớn và **Security Rules** phía server.
> Hạn chế hiện tại là do dùng Firebase gói miễn phí nên OTP và chữ ký VNPay đang xử lý phía client; hướng phát triển là chuyển các phần này lên Cloud Functions.
> Cảm ơn thầy/cô đã theo dõi.

---

### Mẹo khi quay
- Quay màn hình điện thoại bằng `scrcpy --record demo.mp4` (hoặc tính năng quay màn hình của máy), thu tiếng riêng rồi ghép.
- Nếu OTP email đến chậm, cắt đoạn chờ khi dựng video.
- Nếu một chức năng lỗi lúc quay: dừng, quay lại đoạn đó, không cần quay lại cả video.
- Chia đoạn theo thành viên: Anh (đăng nhập, nhân viên, eKYC, hồ sơ) — Sang/Dev B (chuyển tiền, OTP, VNPay, rút, lịch sử) — Hương (tiết kiệm, vay, hóa đơn, tiện ích, bản đồ, chatbot). Đổi lại cho đúng phân công của nhóm.
