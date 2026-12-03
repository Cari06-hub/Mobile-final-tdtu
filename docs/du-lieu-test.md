# Dữ liệu test SHA Bank

## 1. Nạp dữ liệu lên Firestore

1. Đăng nhập app bằng tài khoản **nhân viên (officer)**.
2. Ở trang chủ nhân viên, bấm **Nạp dữ liệu mẫu**. App ghi khoảng 170 document
   (ngân hàng, tài khoản ngân hàng khác, hóa đơn, chuyến bay, phim, khách sạn, sản phẩm, chi nhánh).
3. Chạy lại bao nhiêu lần cũng được: ID cố định nên chỉ ghi đè, không nhân bản.

Sau khi đổi code danh sách ngân hàng (`common/BankCatalog.java`) hoặc tài khoản (`seed/SeedData.java`)
thì phải bấm **Nạp dữ liệu mẫu** lại để Firestore có dữ liệu mới.

## 2. Chuyển liên ngân hàng: 24 ngân hàng, 49 tài khoản

Chọn ngân hàng → nhập số tài khoản → app tự tra tên chủ tài khoản.
Số không có trong bảng sẽ báo "Không tìm thấy TK".

| Ngân hàng | Số tài khoản | Chủ tài khoản |
|---|---|---|
| Vietcombank (VCB) | `0071000123456` | NGUYEN VAN AN |
| Vietcombank (VCB) | `0071000654321` | TRAN THI BICH |
| Vietcombank (VCB) | `1023456789` | LE MINH TUAN |
| BIDV (BIDV) | `31410001234567` | LE HOANG NAM |
| BIDV (BIDV) | `21510009876543` | NGUYEN THI THU |
| VietinBank (CTG) | `101867543210` | PHAM MINH CHAU |
| VietinBank (CTG) | `108002345678` | TRAN QUOC VIET |
| Agribank (AGR) | `1600205123456` | VO THI DUNG |
| Agribank (AGR) | `6300205456789` | HUYNH VAN LOC |
| Techcombank (TCB) | `19033456789012` | HOANG GIA BAO |
| Techcombank (TCB) | `19036677889900` | PHAN THANH TRUC |
| MB Bank (MB) | `0901234567` | DANG THU HA |
| MB Bank (MB) | `9704229912345` | NGUYEN DUC THINH |
| ACB (ACB) | `12345678` | BUI QUOC KHANH |
| ACB (ACB) | `24681357` | LY KIM NGAN |
| VPBank (VPB) | `234567890` | NGO THANH LAM |
| VPBank (VPB) | `198765432` | TRINH BAO NGOC |
| TPBank (TPB) | `00012345678` | CAO MINH PHUC |
| TPBank (TPB) | `02233445566` | LAM HOAI THUONG |
| OCB (OCB) | `0041100012345` | DO THI MAI |
| OCB (OCB) | `0041100098765` | VU HOANG LONG |
| Sacombank (STB) | `060123456789` | TRUONG MY LINH |
| Sacombank (STB) | `070987654321` | NGUYEN HUU TAI |
| HDBank (HDB) | `068704070001234` | DUONG KHANH VY |
| HDBank (HDB) | `068704070005678` | TA QUANG HUY |
| VIB (VIB) | `601704060012345` | MAI PHUONG ANH |
| VIB (VIB) | `601704060067890` | KIEU VAN SON |
| SHB (SHB) | `1012345678` | LUONG THI HONG |
| SHB (SHB) | `1098765432` | DINH CONG MINH |
| MSB (MSB) | `03001012345678` | TRAN NGOC HAN |
| MSB (MSB) | `03001019876543` | LE VAN HIEU |
| Eximbank (EIB) | `200014851234567` | PHAM THI YEN |
| Eximbank (EIB) | `200014859876543` | HO DANG KHOA |
| LPBank (LPB) | `000012345678` | NONG THI LAN |
| LPBank (LPB) | `000098765432` | TIEU MINH DUC |
| SeABank (SEAB) | `000001234567` | QUACH NGOC TRAM |
| SeABank (SEAB) | `000009876543` | DOAN VAN HAU |
| Nam A Bank (NAB) | `0123456789` | VUONG THU TRANG |
| Nam A Bank (NAB) | `0987654321` | LA QUOC BINH |
| ABBANK (ABB) | `1234567890` | TONG THI NHUNG |
| ABBANK (ABB) | `1122334455` | CHAU MINH KHOI |
| Bac A Bank (BAB) | `0201000123456` | HA THI THANH |
| Bac A Bank (BAB) | `0201000654321` | NGHIEM VAN TOAN |
| PVcomBank (PVCB) | `102000123456` | KHUC THI HIEN |
| PVcomBank (PVCB) | `102000654321` | BANH DUC ANH |
| KienlongBank (KLB) | `1001234567` | THACH THI SA |
| KienlongBank (KLB) | `1007654321` | DANH VAN KHANH |
| Cake by VPBank (CAKE) | `0388123456` | NGUYEN NHAT NAM |
| Cake by VPBank (CAKE) | `0977123456` | PHAM KHANH LINH |

Logo lấy từ `https://api.vietqr.io/img/<mã>.png`. Khi không có mạng hoặc tải lỗi,
app hiện huy hiệu màu thương hiệu kèm mã ngân hàng.

## 3. Nạp tiền điện thoại: tự nhận nhà mạng

| Nhà mạng | Đầu số | Số thử |
|---|---|---|
| Viettel | 086, 096, 097, 098, 032–039 | 0987654321, 0352223333 |
| VinaPhone | 088, 091, 094, 081–085 | 0912345678, 0834445555 |
| MobiFone | 089, 090, 093, 070, 076–079 | 0901234567, 0786667777 |
| Vietnamobile | 092, 052, 056, 058 | 0921234567, 0563334444 |
| Gmobile | 099, 059 | 0991234567 |

Nhập được cả dạng `+84 912 345 678` hoặc `84912345678`. Nếu thuê bao đã chuyển mạng giữ số,
người dùng vẫn bấm chọn tay nhà mạng khác được.

## 4. Đặt vé / mua sắm

- Chuyến bay và suất chiếu lặp lại **hằng tuần**: khi giờ trong dữ liệu đã qua, app tự lấy lần kế tiếp,
  nên danh sách luôn có lịch sắp tới mà không phải nạp lại dữ liệu.
- Bấm một mục → bottom sheet có nút − / + chọn số lượng. Tổng tiền cập nhật ngay.
  Giới hạn: vé máy bay tối đa 9 (hoặc số chỗ còn lại), vé phim 10, khách sạn 14 đêm, sản phẩm 10.

## 5. Hóa đơn điện / nước

Mã khách hàng: điện `PE0100001`, `PE0100002`, `PE0100003`; nước `SW0200001`, `SW0200002`.
