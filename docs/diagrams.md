# Diagrams — Mobile Banking App TDTU

> Owner: Dev A | Cập nhật: Final (đồng bộ 100% với mã nguồn) | Package: `com.tdtu.mobilebanking`

---

## 1. Use Case Diagram

> Render bằng PlantUML (paste vào https://www.plantuml.com/plantuml/uml/)

```plantuml
@startuml MobileBankingUseCases
left to right direction
skinparam packageStyle rectangle
skinparam actorStyle awesome

actor "Customer" as C
actor "Officer" as O
actor "Firebase Auth" as FA <<system>>
actor "Firestore" as FS <<system>>
actor "VNPay Gateway" as VP <<system>>
actor "Google Maps" as GM <<system>>
actor "Gemini AI" as AI <<system>>

rectangle "Authentication" {
  usecase "UC-01\nĐăng nhập" as UC01
  usecase "UC-02\nQuên mật khẩu" as UC02
  usecase "UC-03\nĐăng xuất" as UC03
  usecase "UC-04\nTự động đăng nhập\n(session còn hạn)" as UC04
  usecase "UC-05\nĐăng ký tài khoản" as UC05
}

rectangle "Customer Profile (A5)" {
  usecase "UC-10\nXem hồ sơ cá nhân" as UC10
  usecase "UC-11\nYêu cầu sửa hồ sơ\n(phone/email/address)" as UC11
  usecase "UC-12\nĐổi mật khẩu" as UC12
  usecase "UC-13\nĐổi PIN giao dịch" as UC13
}

rectangle "eKYC (A4, A7)" {
  usecase "UC-20\nChụp CCCD\n(ML Kit OCR)" as UC20
  usecase "UC-21\nXác minh CCCD\nvới hồ sơ" as UC21
  usecase "UC-22\nĐăng ký khuôn mặt\n(Liveness + Contour)" as UC22
  usecase "UC-23\nXác thực khuôn mặt\n(giao dịch >= 10M)" as UC23
}

rectangle "Officer — KYC & Accounts" {
  usecase "UC-30\nTạo tài khoản\nkhách hàng" as UC30
  usecase "UC-31\nMở tài khoản\n(Saving/Mortgage)" as UC31
  usecase "UC-32\nDuyệt yêu cầu\nsửa hồ sơ" as UC32
  usecase "UC-33\nTừ chối yêu cầu\nsửa hồ sơ" as UC33
  usecase "UC-34\nNạp tiền tại quầy\n(COUNTER_DEPOSIT)" as UC34
  usecase "UC-35\nQuản lý lãi suất" as UC35
}

rectangle "Transactions (Dev B)" {
  usecase "UC-40\nChuyển khoản\nnội bộ" as UC40
  usecase "UC-41\nXem lịch sử\ngiao dịch" as UC41
  usecase "UC-42\nXác nhận giao dịch\n(eKYC + OTP Email)" as UC42
  usecase "UC-43\nNạp tiền VNPay\n& Rút tiền" as UC43
}

rectangle "Saving, Mortgage & Utilities (Dev C)" {
  usecase "UC-50\nTìm ATM/Chi nhánh\n(Maps + Routes)" as UC50
  usecase "UC-51\nChatbot AI\n(Gemini + DeepLink)" as UC51
  usecase "UC-52\nTiết kiệm & Tất toán\n(Saving)" as UC52
  usecase "UC-53\nKhoản vay\n(Mortgage)" as UC53
  usecase "UC-54\nHóa đơn, Nạp ĐT,\nCheckout, Liên NH" as UC54
}

C --> UC01 ; C --> UC02 ; C --> UC03 ; C --> UC04 ; C --> UC05
C --> UC10 ; C --> UC11 ; C --> UC12 ; C --> UC13
C --> UC20 ; C --> UC21 ; C --> UC22 ; C --> UC23
C --> UC40 ; C --> UC41 ; C --> UC42 ; C --> UC43
C --> UC50 ; C --> UC51 ; C --> UC52 ; C --> UC53 ; C --> UC54

O --> UC01 ; O --> UC03 ; O --> UC22
O --> UC30 ; O --> UC31 ; O --> UC32 ; O --> UC33 ; O --> UC34 ; O --> UC35

UC01 ..> FA : <<use>>
UC02 ..> FA : <<use>>
UC05 ..> FA : <<use>>
UC12 ..> FA : <<use>>
UC10 ..> FS : <<use>>
UC11 ..> FS : <<use>>
UC30 ..> FS : <<use>>
UC40 ..> FS : <<use>>
UC43 ..> VP : <<use>>
UC50 ..> GM : <<use>>
UC51 ..> AI : <<use>>

UC11 ..> UC32 : <<extend>>\nofficer reviews
UC42 ..> UC23 : <<include>>\nif amount >= 10M

@enduml
```

---

## 2. Class Diagram — Auth / User / Officer / KYC Package (Dev A)

> Render bằng PlantUML (paste vào https://www.plantuml.com/plantuml/uml/)

```plantuml
@startuml MobileBankingClassDiagram
skinparam classAttributeIconSize 0
skinparam classFontSize 12
skinparam groupInheritance 2

' ===================== MODELS =====================

package "common.model" {

  class User {
    + String uid
    + String role
    + String fullName
    + String cccd
    + String dob
    + String phone
    + String email
    + String address
    + String kycStatus
    + String status
    + String pinHash
    + boolean mustChangePassword
    + Date createdAt
  }

  abstract class Account {
    + String id
    + String ownerId
    + String type
    + long balance
    + String status
    + String accountNumber
    + String lastTxId
    + Date createdAt
  }

  class CheckingAccount {
    + long dailyLimit
  }

  class SavingAccount {
    + int termMonths
    + double annualRate
    + long minDeposit
    + Date maturityDate
  }

  class MortgageAccount {
    + long loanAmount
    + int termMonths
    + double annualRate
    + Date startDate
  }

  class ProfileRequest {
    + String id
    + String uid
    + Map<String,String> requestedChanges
    + String status
    + String reason
    + String reviewedBy
    + Date createdAt
    + Date reviewedAt
  }

  class TxRequest {
    + String id
    + String fromAccountId
    + String toAccountId
    + long amount
    + TxType type
    + String note
    + String createdBy
    + List<String> participants
    + Date createdAt
  }

  enum TxType {
    DEPOSIT_GATEWAY
    WITHDRAW
    TRANSFER_INTERNAL
    TRANSFER_EXTERNAL
    BILL
    TOPUP_PHONE
    CHECKOUT
    SAVING_DEPOSIT
    MORTGAGE_PAYMENT
    COUNTER_DEPOSIT
  }

  Account <|-- CheckingAccount
  Account <|-- SavingAccount
  Account <|-- MortgageAccount
  TxRequest --> TxType
}

' ===================== AUTH =====================

package "auth" {

  class AuthRepository {
    - FirebaseAuth auth
    - FirebaseFirestore db
    + login(email, password) : Task
    + register(email, password) : Task
    + resetPassword(email) : Task
    + logout() : void
    + getCurrentUser() : FirebaseUser
    + fetchRole(uid) : Task<String>
  }

  class AuthViewModel {
    - AuthRepository repo
    - MutableLiveData<FirebaseUser> currentUser
    - MutableLiveData<String> role
    + isLoggedIn() : boolean
    + login(email, pwd) : void
    + resetPassword(email) : void
    + fetchCurrentUserRole() : void
    + logout() : void
  }

  class LoginFragment {
    - AuthViewModel viewModel
    + onViewCreated()
    - doLogin()
    - routeByRole(role)
    - setLoading(boolean)
  }

  class RegisterFragment {
    - AuthViewModel viewModel
    + onViewCreated()
  }

  class ForgotPasswordFragment {
    - AuthViewModel viewModel
    + onViewCreated()
  }

  AuthViewModel --> AuthRepository
  LoginFragment --> AuthViewModel
  RegisterFragment --> AuthViewModel
  ForgotPasswordFragment --> AuthViewModel
}

' ===================== PROFILE =====================

package "profile" {

  class CustomerProfileFragment {
    - FirebaseFirestore db
    - FirebaseUser currentUser
    - String originalPhone
    - String originalEmail
    - String originalAddress
    + onViewCreated()
    - loadProfile()
    - submitChanges()
    - setLoading(boolean)
  }

  class ChangePasswordFragment {
    + onViewCreated()
    - changePassword()
    - isValidPassword(pwd) : boolean
  }

  class ChangePinFragment {
    - FirebaseFirestore db
    + onViewCreated()
    - changePin()
    - sha256(input) : String
  }
}

' ===================== OFFICER =====================

package "officer" {

  class OfficerKycHelper {
    - FirebaseFirestore db
    - boolean busy
    + createCustomerAccount(..., Callback) : void
    - writeProfileAndAccount(...) : void
    - buildProfile(...) : Map
    - newAccountNumber() : String
    - getSecondaryApp() : FirebaseApp
    - validate(...) : String
    interface Callback {
      + onSuccess(uid, accountId, number)
      + onError(message)
    }
  }

  class OfficerHomeFragment {
    + onViewCreated()
  }

  class CreateCustomerFragment {
    - OfficerKycHelper helper
    + onViewCreated()
    - doCreate()
  }

  class OpenAccountFragment {
    - OfficerKycHelper helper
    + onViewCreated()
    - openAccount()
  }

  class ProfileRequestsFragment {
    - FirebaseFirestore db
    - ProfileRequestAdapter adapter
    + onViewCreated()
    - loadRequests()
  }

  class ProfileRequestDetailFragment {
    - FirebaseFirestore db
    - String requestId
    - String customerUid
    + onViewCreated()
    - loadRequest()
    - approve(changes)
    - showRejectDialog()
    - reject(reason)
  }

  class ProfileRequestAdapter {
    - List<DocumentSnapshot> items
    - OnClickListener listener
    + submitList(docs) : void
    interface OnClickListener {
      + onClick(requestId)
    }
  }

  CreateCustomerFragment --> OfficerKycHelper
  OpenAccountFragment --> OfficerKycHelper
  ProfileRequestsFragment --> ProfileRequestAdapter
  OfficerHomeFragment --> CreateCustomerFragment : navigates
  OfficerHomeFragment --> OpenAccountFragment : navigates
  OfficerHomeFragment --> ProfileRequestsFragment : navigates
  ProfileRequestsFragment --> ProfileRequestDetailFragment : navigates
}

' ===================== KYC =====================

package "kyc" {

  class FaceEmbeddingHelper {
    + MODEL_NAME = "mlkit-contour-geometry-v2"
    + DEFAULT_THRESHOLD = 0.60
    + embed(Face) : float[]
    + average(List<float[]>) : float[]
    + similarity(float[], float[]) : double
    + readEmbedding(DocumentSnapshot) : float[]
    + readThreshold(DocumentSnapshot) : double
    + toBase64Jpeg(Bitmap) : String
  }

  class FaceCaptureController {
    + start() : void
    + reset() : void
    + shutdown() : void
  }

  class RealKycVerifier {
    + verify(Fragment, Callback<Boolean>) : void
  }

  class KycCccdFragment {
    + onViewCreated()
    - parseOcrResult(text)
    - verify()
  }

  class KycFaceEnrollFragment {
    + onViewCreated()
    + onCaptured(embedding, snapshot)
  }

  class KycFaceVerifyFragment {
    + onViewCreated()
    + onCaptured(embedding, snapshot)
  }

  class KycResultFragment {
    + onViewCreated()
  }

  RealKycVerifier ..|> KycVerifier
  KycFaceEnrollFragment --> FaceCaptureController
  KycFaceVerifyFragment --> FaceCaptureController
  FaceCaptureController --> FaceEmbeddingHelper
}

' ===================== CORE TRANSACTIONS, PAYMENT & OTP =====================

package "otp" {
  class EmailOtpService {
    + sendOtp(key, amount, email, Callback) : void
    + verifyOtp(key, code, Callback) : void
    + hasActiveSession(key) : boolean
  }
  EmailOtpService ..|> OtpService
}

package "transaction" {
  class TransactionRepository {
    + precheck(TxRequest, Result<Long>) : void
    + commit(TxRequest, Result<String>) : void
    + historyQuery(uid, from, to) : Query
    + lookupDirectory(accNo, Result) : void
  }
  class ConfirmTransactionFragment {
    - TransactionRepository repo
    - EmailOtpService otp
    - RealKycVerifier kycVerifier
    - startPipeline() : void
    - verifyFace() : void
    - sendOrReopenOtp() : void
    - commit() : void
  }
  ConfirmTransactionFragment --> TransactionRepository
  ConfirmTransactionFragment --> EmailOtpService
  ConfirmTransactionFragment --> RealKycVerifier
}

package "payment" {
  class AccountListFragment
  class CheckingDetailFragment
  class TransferFragment
  class WithdrawFragment
  class VnPayDepositFragment
  class VnPayHelper {
    + buildPaymentUrl(txnRef, amount, info) : String
    + isSuccess(Uri) : boolean
  }
  class TransactionHistoryFragment
  VnPayDepositFragment --> VnPayHelper
}

package "saving & mortgage" {
  class SavingCalculator {
    + monthlyProfit(principal, rate) : long
    + totalProfit(principal, rate, months) : long
    + schedule(principal, rate, months, openedAt) : List
  }
  class SavingViewModel
  class SavingListFragment
  class SavingDetailFragment
  class RateListFragment
  class OfficerRateFragment

  class MortgageCalculator {
    + installment(principal, rate, months, Frequency) : long
    + schedule(principal, rate, months, Frequency, start) : List
    + paidCount(schedule, outstanding) : int
  }
  class MortgageViewModel
  class MortgageListFragment
  class MortgageDetailFragment
}

package "utility, map & chatbot" {
  class BillPaymentFragment
  class PhoneTopupFragment
  class CheckoutFragment
  class InterbankTransferFragment
  class BranchMapFragment
  class ChatbotFragment
  class SeedData {
    + uploadAll(db, ResultCallback) : void
  }
}

' ===================== CONTRACTS =====================

package "common" {
  interface KycVerifier {
    + verify(Fragment, Callback<Boolean>) : void
  }
  interface OtpService {
    + sendOtp(key, amount, email, Callback) : void
    + verifyOtp(key, code, Callback) : void
  }
  class MoneyFormatter
  class MoneyTextWatcher
  class TxNavigator
  class DeepLinkRouter
  class ErrorStateView
  class BackNav
}

@enduml
```

---

## 3. ERD — Firestore Collections

```mermaid
erDiagram
    USERS {
        string uid PK
        string role "officer | customer"
        string fullName
        string cccd "locked after VERIFIED"
        string dob "locked after VERIFIED"
        string phone
        string email
        string address
        string kycStatus "PENDING | VERIFIED | REJECTED"
        string status "ACTIVE | LOCKED"
        string pinHash "SHA-256 hex, D3"
        boolean mustChangePassword
        timestamp createdAt
    }

    ACCOUNTS {
        string id PK
        string ownerId FK
        string type "CHECKING | SAVING | MORTGAGE"
        long balance "VND >= 0"
        string status "ACTIVE | LOCKED | CLOSED"
        string accountNumber "12 digits unique"
        string lastTxId "idempotency guard"
        long dailyLimit "CHECKING only"
        int termMonths "SAVING/MORTGAGE"
        double annualRate "SAVING/MORTGAGE"
        timestamp maturityDate "SAVING"
        long loanAmount "MORTGAGE"
        timestamp createdAt
    }

    ACCOUNT_DIRECTORY {
        string accountNumber PK "12 digits"
        string accountId FK
        string ownerId FK
        string ownerName
        string type
        string status
    }

    TRANSACTIONS {
        string id PK
        string fromAccountId FK
        string toAccountId FK
        long amount "VND > 0"
        string type "TxType enum"
        string note
        string createdBy FK
        array participants "UIDs for Rules"
        timestamp createdAt
    }

    KYC {
        string uid PK
        array embedding "9 normalized ML Kit FaceContours"
        string photoBase64 "JPEG <= 40KB Base64"
        string enrolledBy FK
        string modelName "mlkit-contour-geometry-v2"
        float threshold "0.60"
        timestamp enrolledAt
    }

    PROFILE_REQUESTS {
        string id PK
        string uid FK
        map requestedChanges "phone/email/address"
        string status "PENDING | APPROVED | REJECTED"
        string reason
        string reviewedBy FK
        timestamp createdAt
        timestamp reviewedAt
    }

    RATES {
        string id PK "saving_3m|6m|12m"
        string productName
        int termMonths
        double annualRate
        long minDeposit
        string status "ACTIVE | INACTIVE"
    }

    CONFIG {
        string id PK "limits"
        long highValueThreshold "10000000"
        long maxDailyWithdraw "50000000"
    }

    USERS ||--o{ ACCOUNTS : "owns"
    USERS ||--o{ PROFILE_REQUESTS : "submits"
    USERS ||--o| KYC : "has"
    USERS ||--o{ TRANSACTIONS : "participant"
    ACCOUNTS ||--o{ TRANSACTIONS : "source/dest"
    ACCOUNTS ||--|| ACCOUNT_DIRECTORY : "indexed by number"
```

---

## 4. Data Dictionary

### `users/{uid}`
| Field | Type | Ràng buộc | Ghi chú |
|-------|------|-----------|---------|
| uid | string | PK, NOT NULL | = Firebase Auth UID |
| role | string | officer \| customer | Phân quyền, không tự sửa được |
| cccd | string | 12 chữ số | Lock sau kycStatus=VERIFIED |
| kycStatus | string | PENDING\|VERIFIED\|REJECTED | default PENDING |
| pinHash | string | SHA-256 hex, nullable | Null nếu chưa set PIN |
| status | string | ACTIVE\|LOCKED | Officer set, default ACTIVE |
| mustChangePassword | boolean | — | Officer set true khi tạo TK |

### `accounts/{id}`
| Field | Type | Ràng buộc | Ghi chú |
|-------|------|-----------|---------|
| balance | long | ≥ 0, VND | Không dùng double/float |
| accountNumber | string | 12 chữ số, unique | Lookup qua accountDirectory |
| lastTxId | string | nullable | Idempotency: txId cuối cùng |
| type | string | CHECKING\|SAVING\|MORTGAGE | Quyết định fields bổ sung |

### `transactions/{id}`
| Field | Type | Ràng buộc | Ghi chú |
|-------|------|-----------|---------|
| amount | long | > 0, VND | Luôn dương |
| participants | array | [fromOwner, toOwner] | Dùng để Security Rules read |
| type | enum | TxType | 6 loại (xem TxType) |

### `kyc/{uid}`
| Field | Type | Ràng buộc | Ghi chú |
|-------|------|-----------|---------|
| embedding | array(float) | Normalized contours | ML Kit FaceContour geometry (`mlkit-contour-geometry-v2`) |
| photoBase64 | string | ≤ 40KB JPEG | Spark plan — không dùng Firebase Storage |
| threshold | float | default 0.60 | Độ tương đồng RMS cutoff cho verify |

---

## 5. Composite Indexes (cần tạo trên Firestore Console)

| Collection | Field 1 | Field 2 | Field 3 | Order | Dùng bởi |
|-----------|---------|---------|---------|-------|---------|
| `transactions` | `participants` ARRAY | `createdAt` DESC | — | Composite | Lịch sử giao dịch & hạn mức ngày |
| `profileRequests` | `status` ASC | `createdAt` DESC | — | Composite | Officer xem PENDING |
| `profileRequests` | `uid` ASC | `status` ASC | `createdAt` DESC | Composite | Customer xem yêu cầu của mình |
| `accounts` | `ownerId` ASC | `type` ASC | — | Composite | List tài khoản theo loại |

> **Tạo index**: Firestore Console → **Indexes** tab → **Composite** → Add index
