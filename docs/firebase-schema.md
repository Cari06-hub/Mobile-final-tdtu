# Firestore Schema — Mobile Banking App

> Version: 1.1 — Cập nhật D4–D5 (eKYC contour v2 + SeedData)  
> Owner: Dev A  
> Tài liệu schema đã đồng bộ với `firestore.rules` và code thực tế.

---

## Collections

### `users/{uid}`

Mô tả: Thông tin người dùng (khách hàng hoặc nhân viên).

| Field | Type | Mô tả | Ghi chú |
|-------|------|--------|---------|
| uid | string | Firebase Auth UID | = document ID |
| role | string | customer \| officer | chữ thường theo `firestore.rules` |
| fullName | string | Họ và tên | Bị khóa sau eKYC VERIFIED |
| cccd | string | Số CCCD (12 chữ số) | Bị khóa sau eKYC VERIFIED |
| dob | string | Ngày sinh ISO | Bị khóa sau eKYC VERIFIED |
| phone | string | Số điện thoại | Khách gửi yêu cầu, officer duyệt (duy nhất qua `phoneIndex`) |
| email | string | Email | Khách gửi yêu cầu qua `profileRequests`, officer duyệt |
| address | string | Địa chỉ | Khách có thể sửa |
| pinHash | string? | SHA-256 hash của mã PIN 6 số | Khách tự đổi trong Hồ sơ |
| mustChangePassword | boolean? | Bắt buộc đổi mật khẩu lần đầu | Khách tự clear về false |
| kycStatus | string | PENDING \| VERIFIED \| REJECTED | — |
| createdAt | timestamp | Ngày tạo | @ServerTimestamp |

---

### `accounts/{accountId}`

Mô tả: Tài khoản ngân hàng. 3 loại: CHECKING, SAVING, MORTGAGE.

**Trường chung (tất cả loại):**

| Field | Type | Mô tả |
|-------|------|--------|
| id | string | = document ID |
| ownerId | string | UID chủ tài khoản |
| type | string | CHECKING \| SAVING \| MORTGAGE |
| balance | number (long) | Số dư VND, luôn ≥ 0 |
| status | string | ACTIVE \| LOCKED \| CLOSED |
| lastTxId | string | ID giao dịch gần nhất (idempotency) |
| createdAt | timestamp | Ngày mở tài khoản |

**CheckingAccount — trường bổ sung:**

| Field | Type | Mô tả |
|-------|------|--------|
| dailyLimit | number (long) | Hạn mức rút/chuyển mỗi ngày (VND) |

**SavingAccount — trường bổ sung:**

| Field | Type | Mô tả |
|-------|------|--------|
| productId | string | Ref: rates/{productId} |
| principal | number (long) | Tiền gốc ban đầu (VND) |
| termMonths | number | Kỳ hạn (tháng) |
| openedAt | timestamp | Ngày mở |

**MortgageAccount — trường bổ sung:**

| Field | Type | Mô tả |
|-------|------|--------|
| principal | number (long) | Số tiền vay gốc (VND) |
| annualRate | number | Lãi suất năm (%) |
| termMonths | number | Thời hạn vay (tháng) |
| frequency | string | MONTHLY \| BIWEEKLY |
| startDate | string | Ngày bắt đầu (ISO date) |
| outstanding | number (long) | Dư nợ còn lại (VND) |

---

### `transactions/{txId}`

Mô tả: Lịch sử giao dịch. `txId` = `idempotencyKey` trong TxRequest.

| Field | Type | Mô tả |
|-------|------|--------|
| type | string | Enum TxType |
| fromAccountId | string? | null nếu tiền vào từ gateway |
| toAccountId | string? | null nếu tiền ra ngoài |
| amount | number (long) | > 0, VND |
| participants | string[] | [uid người gửi, uid người nhận] — dùng cho security rules |
| meta | map | Thông tin bổ sung (mã hóa đơn, ngân hàng nhận...) |
| createdBy | string | UID người thực hiện |
| createdAt | timestamp | @ServerTimestamp |
| status | string | SUCCESS \| FAILED |

---

### `kyc/{uid}`

Mô tả: Dữ liệu eKYC của khách. Khách (khi đăng ký eKYC) hoặc Officer được ghi; chủ sở hữu và Officer được đọc.

| Field | Type | Mô tả |
|-------|------|--------|
| uid | string | UID khách hàng |
| embedding | number[] | Vector embedding 128 chiều L2-normalized từ FaceNet TFLite (`facenet.tflite`) |
| photoBase64 | string | Ảnh khuôn mặt nén JPEG ≤ 40KB, Base64 |
| cccdPhotoBase64 | string? | Ảnh CCCD nén, Base64 |
| enrolledAt | timestamp | Thời điểm đăng ký |
| enrolledBy | string | UID người thực hiện (khách hoặc officer) |
| modelName | string | Tên phiên bản (`facenet-tflite-v1`) |
| threshold | number | Ngưỡng cosine similarity (mặc định `0.55`) |

---

### `rates/{productId}`

Mô tả: Sản phẩm tiết kiệm và lãi suất. Officer chỉnh, khách đọc.

| Field | Type | Mô tả |
|-------|------|--------|
| productName | string | Tên sản phẩm |
| termMonths | number | Kỳ hạn (tháng) |
| annualRate | number | Lãi suất năm (%) |
| minDeposit | number (long) | Tiền gửi tối thiểu (VND) |
| updatedAt | timestamp | @ServerTimestamp |

---

### `profileRequests/{reqId}`

Mô tả: Yêu cầu sửa hồ sơ của khách, officer duyệt/từ chối.

| Field | Type | Mô tả |
|-------|------|--------|
| uid | string | UID khách gửi yêu cầu |
| requestedChanges | map | {field: newValue} |
| status | string | PENDING \| APPROVED \| REJECTED |
| reason | string? | Lý do từ chối |
| reviewedBy | string? | UID officer |
| createdAt | timestamp | @ServerTimestamp |
| reviewedAt | timestamp? | @ServerTimestamp |

---

### `config/limits`

Mô tả: Config hệ thống (set thủ công qua console, không sửa code).

| Field | Type | Mô tả |
|-------|------|--------|
| highValueThreshold | number (long) | Ngưỡng giao dịch cần eKYC (mặc định: 10.000.000) |
| maxDailyWithdraw | number (long) | Hạn mức rút mặc định (mặc định: 50.000.000) |

---

## Phi chuẩn hóa có chủ đích

| Nơi phi chuẩn hóa | Lý do |
|---------------------|-------|
| `participants[]` trong transactions | Security Rules cần array-contains để check quyền đọc |
| `lastTxId` trong accounts | Idempotency check trong AB-R Rules mà không cần read thêm |
| `kycStatus` trong users | Validate nhanh trong ConfirmTransaction mà không cần join kyc/ |

---

## Security Rules tóm tắt

| Collection | Customer đọc | Customer ghi | Officer đọc | Officer ghi |
|------------|-------------|--------------|-------------|-------------|
| users/{uid} | Chỉ của mình | address/pinHash/mustChangePassword/kycStatus | Tất cả | Tất cả (giữ nguyên role; khóa fullName/cccd/dob sau eKYC) |
| accounts/{accId} | Chỉ của mình | Tạo SAVING qua SAVING_DEPOSIT; update qua AB-R / MORTGAGE_PAYMENT | Tất cả | Tạo mới / khóa / hạn mức |
| transactions/{txId} | Nếu là participant | Qua runTransaction | Tất cả | Không |
| kyc/{uid} | Chỉ của mình | Tự ghi khi eKYC | Tất cả | Tất cả |
| rates/{productId} | Tất cả | Không | Tất cả | Tất cả |
| profileRequests/{reqId} | Chỉ của mình | Tạo mới | Tất cả | Duyệt/từ chối |
| config/{docId} | Đọc | Không | Đọc | Không |
| SeedData (`banks`, `externalAccounts`, `flights`, `movies`, `hotels`, `products`, `branches`) | Tất cả | Không | Tất cả | Tất cả (ghi seed) |
| bills/{billId} | Tất cả | Update `status=PAID` + `paidTxId` khớp tx | Tất cả | Tất cả |


---

## Cập nhật D2 — Collection mới

### `accountDirectory/{accountNumber}`

Mô tả: Tra cứu số tài khoản khi chuyển tiền. Khách chỉ tra đúng 1 số (get), không list được.

| Field | Type | Mô tả |
|-------|------|--------|
| accountNumber | string | = document ID, 12 chữ số |
| accountId | string | Ref: accounts/{accountId} |
| ownerId | string | UID chủ tài khoản |
| ownerName | string | Tên chủ (phi chuẩn hóa, để hiện "Gửi đến: Nguyễn Văn A") |
| type | string | CHECKING \| SAVING \| MORTGAGE |
| status | string | ACTIVE \| LOCKED \| CLOSED |

### Trường mới trong `accounts/{accountId}`

| Field | Type | Mô tả |
|-------|------|--------|
| accountNumber | string | 12 chữ số, unique, ref sang accountDirectory |
| currency | string | "VND" (cố định) |

### Loại giao dịch mới trong TxType

| Loại | Mô tả |
|------|--------|
| COUNTER_DEPOSIT | Officer nạp tiền tại quầy cho khách |

---

## Cập nhật 03/12 — Chống trùng định danh khách hàng

Nghiệp vụ ngân hàng: **1 CCCD = 1 khách hàng (CIF)**, **1 SĐT = 1 khách hàng**, **1 email = 1 khách hàng**.
Một khách vẫn có nhiều tài khoản (checking/saving/mortgage) qua `accounts.ownerId`.

### `cccdIndex/{cccd}` và `phoneIndex/{phone}`

| Trường | Kiểu | Ghi chú |
|---|---|---|
| (doc ID) | string | Số CCCD 12 số / SĐT 10 số |
| `uid` | string | Chủ sở hữu (`users/{uid}`) |
| `createdAt` | timestamp | serverTimestamp |

- Ghi **cùng batch** với `users/{uid}` khi officer tạo khách, khách tự đăng ký, officer sửa SĐT/CCCD, officer duyệt yêu cầu đổi SĐT (`IdentityIndex`).
- Rules **chỉ cho tạo mới, không cho ghi đè** → nếu CCCD/SĐT đã có chủ, cả batch bị từ chối (chống cả trường hợp 2 máy tạo cùng lúc).
- `users` create bắt buộc chỉ mục CCCD + SĐT trỏ về đúng `uid`; officer update đổi CCCD/SĐT phải kèm chỉ mục mới.
- Email đăng nhập do Firebase Auth đảm bảo duy nhất; `users.email` lưu chữ thường. Đổi email qua `profileRequests`: officer kiểm tra trùng khi duyệt, khách nhận link xác minh (`verifyBeforeUpdateEmail`) ở lần đăng nhập kế tiếp.
- Sau eKYC (`kycStatus = VERIFIED`), `fullName`, `cccd`, `dob` bị khóa cả ở UI lẫn Rules. Khách không tự sửa `phone`/`email` trực tiếp, phải gửi yêu cầu.

## Cập nhật C7 — Collections SeedData (Demo)

| Collection | Mục đích | Tài liệu mẫu |
|---|---|---|
| `banks/{code}` | 10 ngân hàng liên kết | `VCB`, `BIDV`, `CTG`... |
| `externalAccounts/{bank_no}` | Tài khoản ngân hàng ngoài để tra tên | `VCB_0071000123456` |
| `bills/{id}` | Hóa đơn điện (`ELECTRIC`) / nước (`WATER`) | `PE0100001_YYYY-MM` |
| `flights/{id}`, `movies/{id}`, `hotels/{id}`, `products/{id}` | Dữ liệu màn Checkout chung (C4) | `FL01`, `MV01`, `HT01`, `PR01` |
| `branches/{id}` | ≥ 10 chi nhánh quanh ĐH TDTU kèm `lat`, `lng` | `BR01`..`BR10` |

---

## ERD (Mermaid)

```mermaid
erDiagram
    USER ||--o{ ACCOUNT : owns
    USER ||--o{ ACCOUNT : opens
    USER |o--o{ USER : "officer creates"
    USER ||--o| KYC_PROFILE : has
    ACCOUNT ||--o| CHECKING_ACCOUNT : is-a
    ACCOUNT ||--o| SAVING_ACCOUNT : is-a
    ACCOUNT ||--o| MORTGAGE_ACCOUNT : is-a
    SAVING_PRODUCT ||--o{ SAVING_ACCOUNT : "applies rate"
    ACCOUNT ||--|| ACCOUNT_DIRECTORY : "public lookup"
    ACCOUNT |o--o{ TRANSACTION : "debited"
    ACCOUNT |o--o{ TRANSACTION : "credited"
    USER ||--o{ TRANSACTION : creates

    USER {
        string uid PK
        string fullName
        string email
        string phone
        string cccd
        string dob
        string address
        string role "customer or officer"
        string kycStatus "PENDING VERIFIED REJECTED"
        string status "ACTIVE LOCKED"
        boolean mustChangePassword
        string createdBy FK
        timestamp createdAt
    }
    ACCOUNT {
        string accountId PK
        string accountNumber UK
        string ownerId FK
        string type "CHECKING SAVING MORTGAGE"
        long balance
        string status
        string lastTxId FK
        string createdBy FK
        timestamp createdAt
    }
    CHECKING_ACCOUNT {
        string accountId PK
        long dailyLimit
    }
    SAVING_ACCOUNT {
        string accountId PK
        string productId FK
        long principal
        int termMonths
        timestamp openedAt
    }
    MORTGAGE_ACCOUNT {
        string accountId PK
        long principal
        double annualRate
        int termMonths
        string frequency "MONTHLY BIWEEKLY"
        timestamp startDate
        long outstanding
    }
    SAVING_PRODUCT {
        string productId PK
        string productName
        int termMonths
        double annualRate
        long minDeposit
        timestamp updatedAt
    }
    TRANSACTION {
        string txId PK
        string type
        string fromAccountId FK
        string toAccountId FK
        long amount
        string status
        string createdBy FK
        string participants "array"
        timestamp createdAt
    }
    KYC_PROFILE {
        string uid PK
        string embedding
        string photoBase64
        string enrolledBy FK
        timestamp enrolledAt
    }
    ACCOUNT_DIRECTORY {
        string accountNumber PK
        string accountId FK
        string ownerId FK
        string ownerName
        string type
        string status
    }
```
