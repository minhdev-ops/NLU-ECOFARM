# Tài liệu giải thích toàn bộ Enums (`nlu.eco.farm.enums`)

Tài liệu này giải thích chi tiết tất cả **30 enum** (và toàn bộ hằng số/biến bên trong) thuộc package `nlu.eco.farm.enums` của hệ thống **EcoFarm Backend**.

---

## Mục lục

1. [Quản lý Lô sản xuất (Batch) & Nhà kính (Greenhouse)](#1-quản-lý-lô-sản-xuất-batch--nhà-kính-greenhouse)
   - [BatchStatus](#11-batchstatus)
   - [BatchEvent](#12-batchevent)
   - [GreenhouseStatus](#13-greenhousestatus)
2. [Nhật ký Canh tác (Cultivation Event) & Công việc (Task)](#2-nhật-ký-canh-tác-cultivation-event--công-việc-task)
   - [EventType](#21-eventtype)
   - [EventChainStatus](#22-eventchainstatus)
   - [ChainAction](#23-chainaction)
   - [EventReviewStatus](#24-eventreviewstatus)
   - [ReviewAction](#25-reviewaction)
   - [AmendReason](#26-amendreason)
   - [TaskStatus](#27-taskstatus)
   - [TaskAction](#28-taskaction)
3. [Kiểm soát Chất lượng (QC)](#3-kiểm-soát-chất-lượng-qc)
   - [QcRecordStatus](#31-qcrecordstatus)
   - [QcEvent](#32-qcevent)
4. [Blockchain, Sổ cái (Ledger) & Outbox](#4-blockchain-sổ-cái-ledger--outbox)
   - [AnchorStatus](#41-anchorstatus)
   - [AnchorEvent](#42-anchorevent)
   - [LedgerRecordStatus](#43-ledgerrecordstatus)
   - [OutboxTarget](#44-outboxtarget)
5. [Mã QR, Chữ ký số & Xác thực Truy xuất nguồn gốc](#5-mã-qr-chữ-ký-số--xác-thực-truy-xuất-nguồn-gốc)
   - [QrCodeStatus](#51-qrcodestatus)
   - [QrCodeEvent](#52-qrcodeevent)
   - [AuthenticityStatus](#53-authenticitystatus)
   - [SignatureStatus](#54-signaturestatus)
   - [VerificationStatus](#55-verificationstatus)
   - [VerifyResultStatus](#56-verifyresultstatus)
6. [Vận chuyển (Shipment)](#6-vận-chuyển-shipment)
   - [ShipmentStatus](#61-shipmentstatus)
   - [ShipmentEvent](#62-shipmentevent)
7. [Tài khoản, Phân quyền, Xác thực & Tệp tin](#7-tài-khoản-phân-quyền-xác-thực--tệp-tin)
   - [RoleEnum](#71-roleenum)
   - [TokenType](#72-tokentype)
   - [ResetPasswordKey](#73-resetpasswordkey)
   - [AllowedMimeType](#74-allowedmimetype)
8. [Mã lỗi hệ thống (ErrorCode)](#8-mã-lỗi-hệ-thống-errorcode)

---

## 1. Quản lý Lô sản xuất (Batch) & Nhà kính (Greenhouse)

### 1.1. `BatchStatus`

**File:** `src/main/java/nlu/eco/farm/enums/BatchStatus.java`  
**Mục đích:** Biểu diễn vòng đời trạng thái của một lô sản xuất (`Batch`), gồm **15 giai đoạn từ khởi tạo đến thu hoạch** và **6 trạng thái xử lý sau thu hoạch** (từ chối, ghi nhận blockchain, kích hoạt bán, vận chuyển, thu hồi).

**Thuộc tính nội bộ:**
- `locked` (`boolean`): Đánh dấu dữ liệu của lô đã bị khóa hay chưa (`true` từ giai đoạn `ANCHORING` trở đi — không cho phép chỉnh sửa hay phân công thêm nhân công).
- `TRANSITIONS` (`Map<BatchStatus, Map<BatchEvent, BatchStatus>>`): Máy trạng thái (state machine) định nghĩa các bước chuyển trạng thái hợp lệ thông qua `fire(BatchEvent)` và `canFire(BatchEvent)`.

#### Các giai đoạn canh tác (`locked = false`)

| Hằng số | Tên tiếng Việt | Giải thích |
|---|---|---|
| `DRAFT` | Lô nháp | Lô vừa được khởi tạo bản nháp, chưa bắt đầu gieo hạt. |
| `SEEDED` | Gieo hạt | Lô đã được gieo hạt, bắt đầu vụ trồng. |
| `TWO_LEAVES` | Ra hai lá | Cây con phát triển đạt giai đoạn 2 lá. |
| `SIX_LEAVES` | Ra 6 lá | Cây phát triển đạt giai đoạn 6 lá. |
| `VINE_TRAINING` | Quấn dây | Tiến hành leo giàn, quấn dây định hướng thân cây. |
| `TOPPING` | Bấm ngọn | Bấm ngọn cây để tập trung dinh dưỡng phát triển hoa/trái. |
| `FLOWER_SELECTION` | Tuyển bông | Chọn lọc những bông hoa đạt chuẩn để chuẩn bị thụ phấn. |
| `POLLINATED` | Thụ phấn | Đã thực hiện thụ phấn cho hoa. |
| `FRUIT_SELECTION` | Tuyển trái | Chọn lọc trái đạt chất lượng tốt nhất để giữ lại nuôi. |
| `FRUIT_GROWING` | Nuôi trái | Giai đoạn chăm sóc, cung cấp dinh dưỡng nuôi trái lớn. |
| `NETTING` | Lên lưới | Trái bắt đầu tạo vân lưới trên vỏ (đặc trưng dưa lưới). |
| `SWEETENING` | Tạo ngọt | Giai đoạn điều chỉnh nước/dinh dưỡng để tăng độ ngọt (Brix). |
| `QUARANTINE` | Cách ly | Thời gian cách ly ngừng phân bón/thuốc trước khi thu hoạch để đảm bảo an toàn thực phẩm. |
| `SAMPLE_TESTING` | Lấy mẫu test | Lấy mẫu đo kiểm tra chất lượng (độ Brix, trọng lượng, tồn dư...) trước khi thu hoạch. |
| `HARVESTED` | Thu hoạch | Lô đã hoàn tất thu hoạch, sẵn sàng chuyển sang bước ghi nhận lên blockchain (anchoring). |

#### Các trạng thái sau thu hoạch / kết thúc

| Hằng số | `locked` | Giải thích |
|---|---|---|
| `REJECTED` | `false` | Lô bị loại bỏ/hủy trong quá trình canh tác hoặc sau thu hoạch (trạng thái kết thúc). |
| `ANCHORING` | `true` | Đang đóng gói dữ liệu Merkle root và gửi giao dịch neo (anchor) lên blockchain. |
| `ANCHOR_FAILED` | `true` | Quá trình neo dữ liệu lên blockchain thất bại, có thể thử lại (`RETRY_ANCHORING`). |
| `ACTIVE` | `true` | Đã neo blockchain thành công; lô được kích hoạt, có thể tạo/in mã QR và xuất kho vận chuyển. |
| `SHIPPED` | `true` | Lô hàng đã được xuất đi vận chuyển đến điểm tiêu thụ. |
| `RECALLED` | `true` | Lô hàng đã bị thu hồi khẩn cấp sau khi kích hoạt hoặc xuất hàng (trạng thái kết thúc). |

#### Luồng chuyển trạng thái chính (`TRANSITIONS`)

```text
DRAFT --(SEED)--> SEEDED --(REACH_TWO_LEAVES)--> TWO_LEAVES --(REACH_SIX_LEAVES)--> SIX_LEAVES
  --(TRAIN_VINE)--> VINE_TRAINING --(TOP_VINE)--> TOPPING --(SELECT_FLOWER)--> FLOWER_SELECTION
  --(POLLINATE)--> POLLINATED --(SELECT_FRUIT)--> FRUIT_SELECTION --(GROW_FRUIT)--> FRUIT_GROWING
  --(START_NETTING)--> NETTING --(START_SWEETENING)--> SWEETENING --(START_QUARANTINE)--> QUARANTINE
  --(START_SAMPLE_TESTING)--> SAMPLE_TESTING --(HARVEST)--> HARVESTED
  --(START_ANCHORING)--> ANCHORING --(ANCHOR_CONFIRMED)--> ACTIVE --(SHIP)--> SHIPPED

Các nhánh phụ:
- Từ SEEDED .. HARVESTED --(REJECT)--> REJECTED
- ANCHORING --(ANCHOR_FAILED)--> ANCHOR_FAILED --(RETRY_ANCHORING)--> ANCHORING
- SHIPPED --(CANCEL_SHIPMENT)--> ACTIVE
- ACTIVE / SHIPPED --(RECALL)--> RECALLED
```

---

### 1.2. `BatchEvent`

**File:** `src/main/java/nlu/eco/farm/enums/BatchEvent.java`  
**Mục đích:** Tập các sự kiện kích hoạt chuyển đổi trạng thái cho `BatchStatus`.

| Hằng số | Chuyển đổi trạng thái | Giải thích |
|---|---|---|
| `SEED` | `DRAFT` → `SEEDED` | Bắt đầu gieo hạt cho lô nháp. |
| `REACH_TWO_LEAVES` | `SEEDED` → `TWO_LEAVES` | Xác nhận cây đạt giai đoạn ra 2 lá. |
| `REACH_SIX_LEAVES` | `TWO_LEAVES` → `SIX_LEAVES` | Xác nhận cây đạt giai đoạn ra 6 lá. |
| `TRAIN_VINE` | `SIX_LEAVES` → `VINE_TRAINING` | Chuyển sang giai đoạn quấn dây leo giàn. |
| `TOP_VINE` | `VINE_TRAINING` → `TOPPING` | Chuyển sang giai đoạn bấm ngọn. |
| `SELECT_FLOWER` | `TOPPING` → `FLOWER_SELECTION` | Chuyển sang giai đoạn tuyển bông. |
| `POLLINATE` | `FLOWER_SELECTION` → `POLLINATED` | Xác nhận hoàn tất thụ phấn. |
| `SELECT_FRUIT` | `POLLINATED` → `FRUIT_SELECTION` | Chuyển sang giai đoạn tuyển trái. |
| `GROW_FRUIT` | `FRUIT_SELECTION` → `FRUIT_GROWING` | Chuyển sang giai đoạn nuôi trái. |
| `START_NETTING` | `FRUIT_GROWING` → `NETTING` | Chuyển sang giai đoạn lên lưới. |
| `START_SWEETENING` | `NETTING` → `SWEETENING` | Chuyển sang giai đoạn tạo ngọt. |
| `START_QUARANTINE` | `SWEETENING` → `QUARANTINE` | Chuyển sang giai đoạn cách ly trước thu hoạch. |
| `START_SAMPLE_TESTING` | `QUARANTINE` → `SAMPLE_TESTING` | Chuyển sang giai đoạn lấy mẫu kiểm định chất lượng. |
| `HARVEST` | `SAMPLE_TESTING` → `HARVESTED` | Xác nhận hoàn tất thu hoạch lô. |
| `REJECT` | `SEEDED`..`HARVESTED` → `REJECTED` | Từ chối / hủy bỏ lô do không đạt yêu cầu hoặc hỏng vụ. |
| `START_ANCHORING` | `HARVESTED` → `ANCHORING` | Bắt đầu khóa dữ liệu và neo lên blockchain. |
| `ANCHOR_CONFIRMED` | `ANCHORING` → `ACTIVE` | Blockchain đã xác nhận giao dịch neo, kích hoạt lô. |
| `ANCHOR_FAILED` | `ANCHORING` → `ANCHOR_FAILED` | Giao dịch neo blockchain thất bại. |
| `RETRY_ANCHORING` | `ANCHOR_FAILED` → `ANCHORING` | Thực hiện gửi lại giao dịch neo blockchain. |
| `SHIP` | `ACTIVE` → `SHIPPED` | Xuất lô hàng đi vận chuyển. |
| `CANCEL_SHIPMENT` | `SHIPPED` → `ACTIVE` | Hủy chuyến vận chuyển, đưa lô về lại trạng thái đang hoạt động. |
| `RECALL` | `ACTIVE` / `SHIPPED` → `RECALLED` | Thu hồi lô sản phẩm khỏi thị trường. |

---

### 1.3. `GreenhouseStatus`

**File:** `src/main/java/nlu/eco/farm/enums/GreenhouseStatus.java`  
**Mục đích:** Trạng thái hoạt động của nhà kính (`Greenhouse`). Hỗ trợ parse an toàn qua `fromString(String)`.

| Hằng số | Giải thích |
|---|---|
| `ACTIVE` | Nhà kính đang hoạt động bình thường, có thể tạo lô canh tác mới. |
| `INACTIVE` | Nhà kính tạm ngưng hoạt động / không sử dụng. |
| `MAINTENANCE` | Nhà kính đang trong quá trình bảo trì, sửa chữa hoặc khử trùng. |

---

## 2. Nhật ký Canh tác (Cultivation Event) & Công việc (Task)

### 2.1. `EventType`

**File:** `src/main/java/nlu/eco/farm/enums/EventType.java`  
**Mục đích:** Phân loại các loại sự kiện canh tác (`CultivationEvent`) và loại công việc được giao (`BatchTask`).

| Hằng số | Giải thích |
|---|---|
| `SOWING` | Sự kiện gieo hạt / xuống giống. |
| `POLLINATION` | Sự kiện thụ phấn cho cây trồng. |
| `FERTILIZE_IRRIGATE` | Sự kiện bón phân kết hợp tưới nước. |
| `POLLINATION_ISOLATION` | Sự kiện ghi nhận mốc cách ly sau thụ phấn / kiểm soát cách ly an toàn. |
| `BRIX_MEASUREMENT` | Sự kiện đo độ ngọt (chỉ số Brix) của trái. |
| `HARVEST` | Sự kiện thu hoạch sản phẩm. |
| `NOTE` | Ghi chú chung về tình trạng lô hoặc cây trồng. |
| `PRUNE_SHOOTS` | Sự kiện tỉa nhánh / bấm chồi / cắt tỉa cành lá. |
| `IRRIGATE` | Sự kiện tưới nước thuần túy. |
| `TASK_ASSIGNED` | Sự kiện hệ thống ghi nhận một công việc vừa được giao cho nhân công. |
| `EVENT_APPROVED` | Sự kiện ghi nhận một nhật ký canh tác đã được người duyệt phê duyệt. |
| `EVENT_REJECTED` | Sự kiện ghi nhận một nhật ký canh tác bị người duyệt từ chối. |
| `QC` | Sự kiện kiểm soát chất lượng (Quality Control). |

---

### 2.2. `EventChainStatus`

**File:** `src/main/java/nlu/eco/farm/enums/EventChainStatus.java`  
**Mục đích:** Trạng thái đồng bộ lên chuỗi / sổ cái (chain) của một `CultivationEvent`.

| Hằng số | Chuyển đổi hợp lệ | Giải thích |
|---|---|---|
| `PENDING` | `CONFIRM` → `CONFIRMED`, `SUPERSEDE` → `SUPERSEDED` | Sự kiện vừa được ghi nhận, đang chờ xác nhận trên chuỗi. |
| `CONFIRMED` | `SUPERSEDE` → `SUPERSEDED` | Sự kiện đã được xác nhận hợp lệ trên chuỗi dữ liệu. |
| `SUPERSEDED` | *(kết thúc)* | Sự kiện đã bị thay thế bởi một bản ghi đính chính (amendment) mới hơn. |

---

### 2.3. `ChainAction`

**File:** `src/main/java/nlu/eco/farm/enums/ChainAction.java`  
**Mục đích:** Hành động chuyển đổi trạng thái cho `EventChainStatus`.

| Hằng số | Giải thích |
|---|---|
| `CONFIRM` | Xác nhận sự kiện trên chuỗi (`PENDING` → `CONFIRMED`). |
| `SUPERSEDE` | Đánh dấu sự kiện đã bị thay thế bởi bản ghi đính chính (`PENDING`/`CONFIRMED` → `SUPERSEDED`). |

---

### 2.4. `EventReviewStatus`

**File:** `src/main/java/nlu/eco/farm/enums/EventReviewStatus.java`  
**Mục đích:** Trạng thái kiểm duyệt nội bộ của một `CultivationEvent` do kỹ sư/quản trị viên thực hiện.

| Hằng số | Chuyển đổi hợp lệ | Giải thích |
|---|---|---|
| `UNREVIEWED` | `APPROVE` → `APPROVED`, `REJECT` → `REJECTED` | Sự kiện mới ghi nhận, chưa được duyệt. |
| `APPROVED` | *(kết thúc)* | Sự kiện đã được phê duyệt. |
| `REJECTED` | *(kết thúc)* | Sự kiện bị từ chối (kèm `rejectReason`). |

---

### 2.5. `ReviewAction`

**File:** `src/main/java/nlu/eco/farm/enums/ReviewAction.java`  
**Mục đích:** Hành động kiểm duyệt cho `EventReviewStatus`. Có thuộc tính `code` và hàm `fromCode(String)` để ánh xạ từ chuỗi đầu vào.

| Hằng số | `code` | Giải thích |
|---|---|---|
| `APPROVE` | `"APPROVED"` | Phê duyệt sự kiện canh tác. |
| `REJECT` | `"REJECTED"` | Từ chối sự kiện canh tác. |

---

### 2.6. `AmendReason`

**File:** `src/main/java/jakarta/ecofarm_backend/common/enums/AmendReason.java`  
**Mục đích:** Lý do đính chính (sửa đổi bổ sung) một `CultivationEvent` đã ghi nhận trước đó hoặc kết quả hoàn thành công việc `BatchTask` (vì dữ liệu nhật ký mang tính bất biến nên chỉ tạo bản ghi mới thay thế bản ghi cũ).

| Hằng số | Giải thích |
|---|---|
| `TASK_COMPLETED` | Xác nhận hoàn thành công việc và cập nhật dữ liệu nghiệm thu chuẩn. |
| `TASK_NOT_COMPLETED` | Công việc chưa hoàn thành thực tế; mở lại công việc về `ASSIGNED` để công nhân làm lại. |
| `POOR_QUALITY` | Công việc thực hiện thiếu chất lượng / không đạt yêu cầu; mở lại công việc về `ASSIGNED`. |
| `WRONG_QUANTITY` | Nhập sai số lượng (liều lượng phân, nước, số trái...). |
| `WRONG_BED` | Chọn sai luống trồng / khu vực canh tác. |
| `WRONG_TIME` | Ghi nhận sai thời điểm xảy ra sự kiện. |
| `OTHER` | Lý do khác (mô tả chi tiết trong `notes`). |

---

### 2.7. `TaskStatus`

**File:** `src/main/java/nlu/eco/farm/enums/TaskStatus.java`  
**Mục đích:** Trạng thái của công việc được giao trong lô (`BatchTask`).

| Hằng số | Chuyển đổi hợp lệ | Giải thích |
|---|---|---|
| `ASSIGNED` | `COMPLETE` → `COMPLETED`, `CANCEL` → `CANCELLED` | Công việc đã được giao cho nhân công và đang chờ thực hiện. |
| `COMPLETED` | *(kết thúc)* | Công việc đã hoàn thành (liên kết với `completionEvent`). |
| `CANCELLED` | *(kết thúc)* | Công việc đã bị hủy bỏ. |

---

### 2.8. `TaskAction`

**File:** `src/main/java/nlu/eco/farm/enums/TaskAction.java`  
**Mục đích:** Hành động chuyển đổi trạng thái cho `TaskStatus`.

| Hằng số | Giải thích |
|---|---|
| `COMPLETE` | Đánh dấu hoàn thành công việc (`ASSIGNED` → `COMPLETED`). |
| `CANCEL` | Hủy bỏ công việc (`ASSIGNED` → `CANCELLED`). |

---

## 3. Kiểm soát Chất lượng (QC)

### 3.1. `QcRecordStatus`

**File:** `src/main/java/nlu/eco/farm/enums/QcRecordStatus.java`  
**Mục đích:** Trạng thái của một phiếu kiểm tra chất lượng (`QcRecord` — chứa thông tin đo 5 mẫu Brix, trọng lượng, thời gian cách ly...).

| Hằng số | Chuyển đổi hợp lệ | Giải thích |
|---|---|---|
| `PENDING_REVIEW` | `APPROVE` → `QC_PASSED`, `REJECT` → `REJECTED` | Phiếu QC đã được tạo và đang chờ quản trị viên/người có thẩm quyền xem xét duyệt. |
| `QC_PASSED` | *(kết thúc)* | Phiếu QC đạt chuẩn và đã được phê duyệt. |
| `REJECTED` | *(kết thúc)* | Phiếu QC bị người duyệt từ chối. |
| `FAILED` | *(kết thúc)* | Phiếu QC không đạt tiêu chuẩn kỹ thuật (ví dụ Brix thấp, chưa đủ ngày cách ly...). |
| `SUPERSEDED` | *(kết thúc)* | Phiếu QC cũ đã bị thay thế bởi lần kiểm tra mới hơn. |

---

### 3.2. `QcEvent`

**File:** `src/main/java/nlu/eco/farm/enums/QcEvent.java`  
**Mục đích:** Sự kiện chuyển đổi trạng thái cho `QcRecordStatus`.

| Hằng số | Giải thích |
|---|---|
| `APPROVE` | Phê duyệt phiếu kiểm tra chất lượng (`PENDING_REVIEW` → `QC_PASSED`). |
| `REJECT` | Từ chối phiếu kiểm tra chất lượng (`PENDING_REVIEW` → `REJECTED`). |

---

## 4. Blockchain, Sổ cái (Ledger) & Outbox

### 4.1. `AnchorStatus`

**File:** `src/main/java/nlu/eco/farm/enums/AnchorStatus.java`  
**Mục đích:** Trạng thái giao dịch neo (`Anchor`) Merkle root của một lô lên blockchain. Hỗ trợ `fromString(String)`, `toBatchEvent()` và `toBatchStatus()` để đồng bộ trạng thái về `BatchStatus`.

| Hằng số | Chuyển đổi hợp lệ | Ánh xạ sang `BatchEvent` | Giải thích |
|---|---|---|---|
| `PENDING` | `SUBMIT` → `SUBMITTED`, `FAIL` → `FAILED` | `null` | Giao dịch neo đã được tạo, đang chờ gửi lên mạng blockchain. |
| `SUBMITTED` | `CONFIRM` → `CONFIRMED`, `FAIL` → `FAILED` | `null` | Giao dịch đã gửi lên blockchain (`txHash` đã có), đang chờ xác nhận block. |
| `CONFIRMED` | *(kết thúc)* | `ANCHOR_CONFIRMED` | Giao dịch đã được xác nhận thành công trên blockchain. |
| `FAILED` | `RETRY` → `PENDING` | `ANCHOR_FAILED` | Giao dịch neo thất bại, có thể thử gửi lại (`RETRY`). |

---

### 4.2. `AnchorEvent`

**File:** `src/main/java/nlu/eco/farm/enums/AnchorEvent.java`  
**Mục đích:** Sự kiện chuyển đổi trạng thái cho `AnchorStatus`.

| Hằng số | Giải thích |
|---|---|
| `SUBMIT` | Gửi giao dịch neo lên blockchain (`PENDING` → `SUBMITTED`). |
| `CONFIRM` | Blockchain xác nhận giao dịch thành công (`SUBMITTED` → `CONFIRMED`). |
| `FAIL` | Giao dịch neo gặp lỗi (`PENDING`/`SUBMITTED` → `FAILED`). |
| `RETRY` | Đưa giao dịch lỗi về hàng chờ để gửi lại (`FAILED` → `PENDING`). |

---

### 4.3. `LedgerRecordStatus`

**File:** `src/main/java/nlu/eco/farm/enums/LedgerRecordStatus.java`  
**Mục đích:** Trạng thái của bản ghi sổ cái (`LedgerRecord`) lưu lịch sử ghi nhận sự kiện canh tác lên blockchain.

| Hằng số | Giải thích |
|---|---|
| `CONFIRMED` | Bản ghi sổ cái đã được xác nhận on-chain (có `txHash`, `blockNumber`, `confirmedAt`). |

---

### 4.4. `OutboxTarget`

**File:** `src/main/java/nlu/eco/farm/enums/OutboxTarget.java`  
**Mục đích:** Xác định mạng blockchain đích mà sự kiện trong bảng `OutboxEvent` (mẫu Outbox Pattern) sẽ được đẩy lên.

| Hằng số | Giải thích |
|---|---|
| `PRIVATE` | Chỉ đồng bộ sự kiện lên mạng blockchain riêng tư (private chain / nội bộ). |
| `PUBLIC` | Chỉ đồng bộ sự kiện lên mạng blockchain công khai (public chain). |
| `BOTH` | Đồng bộ sự kiện lên cả hai mạng blockchain riêng tư và công khai (giá trị mặc định). |

---

## 5. Mã QR, Chữ ký số & Xác thực Truy xuất nguồn gốc

### 5.1. `QrCodeStatus`

**File:** `src/main/java/nlu/eco/farm/enums/QrCodeStatus.java`  
**Mục đích:** Trạng thái vòng đời của từng tem mã QR (`QrCode`) gắn trên đơn vị sản phẩm.

| Hằng số | Chuyển đổi hợp lệ | Giải thích |
|---|---|---|
| `GENERATED` | `PRINT` → `PRINTED` | Mã QR đã được sinh ra trên hệ thống nhưng chưa in tem. |
| `PRINTED` | `SUPERSEDE` → `SUPERSEDED` | Mã QR đã được in ra để dán lên sản phẩm. |
| `SUPERSEDED` | *(kết thúc)* | Mã QR cũ đã bị vô hiệu hóa / thay thế (ví dụ khi in lại tem mới). |

---

### 5.2. `QrCodeEvent`

**File:** `src/main/java/nlu/eco/farm/enums/QrCodeEvent.java`  
**Mục đích:** Sự kiện chuyển đổi trạng thái cho `QrCodeStatus`.

| Hằng số | Giải thích |
|---|---|
| `PRINT` | Ghi nhận mã QR đã được in (`GENERATED` → `PRINTED`). |
| `SUPERSEDE` | Đánh dấu mã QR đã bị thay thế (`PRINTED` → `SUPERSEDED`). |

---

### 5.3. `AuthenticityStatus`

**File:** `src/main/java/nlu/eco/farm/enums/AuthenticityStatus.java`  
**Mục đích:** Cho biết dữ liệu/tem QR có được bảo vệ bằng chữ ký số mật mã hay không.

| Hằng số | Giải thích |
|---|---|
| `SIGNED` | Tem QR / dữ liệu đã được ký số hợp lệ bằng khóa bí mật của hệ thống. |
| `LEGACY_UNSIGNED` | Tem QR / dữ liệu thuộc định dạng cũ (legacy) chưa có chữ ký số. |

---

### 5.4. `SignatureStatus`

**File:** `src/main/java/nlu/eco/farm/enums/SignatureStatus.java`  
**Mục đích:** Kết quả kiểm tra chữ ký số trên payload của mã QR khi người dùng quét kiểm tra.

| Hằng số | Giải thích |
|---|---|
| `VALID` | Chữ ký số hợp lệ, dữ liệu toàn vẹn và đúng nguồn phát hành. |
| `INVALID` | Chữ ký số không khớp — dữ liệu có dấu hiệu bị giả mạo hoặc sửa đổi. |
| `LEGACY_UNSIGNED` | Mã QR thuộc phiên bản cũ không đính kèm chữ ký số. |
| `UNKNOWN_KEY` | Không tìm thấy khóa công khai tương ứng với `signingKid` dùng để ký mã QR. |

---

### 5.5. `VerificationStatus`

**File:** `src/main/java/nlu/eco/farm/enums/VerificationStatus.java`  
**Mục đích:** Trạng thái xác minh on-chain tóm tắt hiển thị cho người tiêu dùng, chuyển đổi từ `AnchorStatus` thông qua `fromAnchorStatus(AnchorStatus)`.

| Hằng số | Ánh xạ từ `AnchorStatus` | Giải thích |
|---|---|---|
| `UNVERIFIED` | `null`, `FAILED` | Dữ liệu chưa được xác minh trên blockchain hoặc quá trình neo bị lỗi. |
| `PENDING` | `PENDING`, `SUBMITTED` | Dữ liệu đang chờ blockchain xác nhận. |
| `VERIFIED` | `CONFIRMED` | Dữ liệu đã được xác minh thành công trên blockchain. |

---

### 5.6. `VerifyResultStatus`

**File:** `src/main/java/nlu/eco/farm/enums/VerifyResultStatus.java`  
**Mục đích:** Kết quả tổng thể trả về khi người dùng hoặc hệ thống quét mã QR để xác thực nguồn gốc sản phẩm.

| Hằng số | Giải thích |
|---|---|
| `MATCH` | Dữ liệu truy xuất hoàn toàn khớp với bản ghi đã neo trên blockchain và chữ ký hợp lệ. |
| `MISMATCH` | Dữ liệu hiện tại không khớp với hash/Merkle root trên blockchain (nghi ngờ bị chỉnh sửa). |
| `UNAVAILABLE` | Không thể kết nối dịch vụ blockchain hoặc dữ liệu xác thực tạm thời không khả dụng. |
| `PENDING` | Giao dịch neo dữ liệu vẫn đang trong hàng chờ, chưa hoàn tất xác nhận. |
| `RECALLED` | Sản phẩm thuộc lô đã bị thu hồi — cảnh báo người tiêu dùng không sử dụng. |
| `STALE` | Dữ liệu kiểm chứng đã cũ so với trạng thái mới nhất của lô hoặc snapshot. |
| `SIGNATURE_INVALID` | Chữ ký số trên mã QR không hợp lệ. |
| `UNKNOWN_KEY` | Khóa ký (`signingKid`) không được hệ thống nhận diện. |
| `EXPIRED` | Mã QR, chứng chỉ hoặc phiên xác thực đã hết hạn. |

---

## 6. Vận chuyển (Shipment)

### 6.1. `ShipmentStatus`

**File:** `src/main/java/nlu/eco/farm/enums/ShipmentStatus.java`  
**Mục đích:** Trạng thái của một chuyến vận chuyển lô hàng (`Shipment`). Hỗ trợ parse mặc định về `PENDING` qua `fromString(String)`.

| Hằng số | Chuyển đổi hợp lệ | Giải thích |
|---|---|---|
| `PENDING` | `DISPATCH` → `SHIPPED`, `CANCEL` → `CANCELLED` | Phiếu vận chuyển vừa tạo, đang chuẩn bị xuất kho. |
| `SHIPPED` | `RECEIVE` → `DELIVERED`, `CANCEL` → `CANCELLED` | Hàng đã rời kho và đang trên đường vận chuyển. |
| `DELIVERED` | *(kết thúc)* | Hàng đã được giao và xác nhận nhận hàng tại điểm đến. |
| `CANCELLED` | *(kết thúc)* | Chuyến vận chuyển đã bị hủy. |

---

### 6.2. `ShipmentEvent`

**File:** `src/main/java/nlu/eco/farm/enums/ShipmentEvent.java`  
**Mục đích:** Sự kiện chuyển đổi trạng thái cho `ShipmentStatus`.

| Hằng số | Giải thích |
|---|---|
| `DISPATCH` | Xuất kho, bắt đầu giao hàng (`PENDING` → `SHIPPED`). |
| `RECEIVE` | Xác nhận bên nhận đã nhận đủ hàng (`SHIPPED` → `DELIVERED`). |
| `CANCEL` | Hủy chuyến vận chuyển (`PENDING`/`SHIPPED` → `CANCELLED`). |

---

## 7. Tài khoản, Phân quyền, Xác thực & Tệp tin

### 7.1. `RoleEnum`

**File:** `src/main/java/nlu/eco/farm/enums/RoleEnum.java`  
**Mục đích:** Danh sách các vai trò người dùng (`Role`) trong hệ thống phân quyền RBAC.

| Hằng số | Giải thích |
|---|---|
| `USER` | Người dùng cơ bản / khách hàng hệ thống. |
| `ADMIN` | Quản trị viên toàn hệ thống (quản lý người dùng, phê duyệt QC, kích hoạt/thu hồi lô...). |
| `ENGINEER` | Kỹ sư nông nghiệp (lập kế hoạch canh tác, giao việc, kiểm duyệt sự kiện canh tác). |
| `FARMER` | Nông dân / nhân công trực tiếp canh tác và ghi nhận nhật ký tại nhà kính. |
| `QUALITY_CONTROL` | Nhân viên kiểm soát chất lượng (QC), thực hiện lấy mẫu và lập phiếu kiểm định. |
| `PACKER` | Nhân viên đóng gói sản phẩm, quản lý kiện hàng (`PackageEntity`) và in/dán mã QR. |

---

### 7.2. `TokenType`

**File:** `src/main/java/nlu/eco/farm/enums/TokenType.java`  
**Mục đích:** Phân loại các loại JWT/token và định nghĩa mẫu khóa lưu cache (`cacheKeyTemplate`).

| Hằng số | `cacheKeyTemplate` | Giải thích |
|---|---|---|
| `FORGOT_PASSWORD` | `"FORGOT_PASSWORD_TOKEN_%s"` | Token tạm thời dùng cho luồng xác thực đặt lại mật khẩu. |
| `ACCESS_TOKEN` | `"ACCESS_TOKEN_%s"` | Token truy cập ngắn hạn dùng để xác thực các request API. |
| `REFRESH_TOKEN` | `"REFRESH_TOKEN_%s"` | Token dài hạn dùng để cấp lại `ACCESS_TOKEN` mới khi hết hạn. |

---

### 7.3. `ResetPasswordKey`

**File:** `src/main/java/nlu/eco/farm/enums/ResetPasswordKey.java`  
**Mục đích:** Mẫu khóa cache (`content`) phục vụ tính năng gửi và chống spam mã OTP quên mật khẩu.

| Hằng số | `content` | Giải thích |
|---|---|---|
| `OTP_KEY` | `"RESET_PASSWORD_%s"` | Khóa lưu mã OTP đặt lại mật khẩu tương ứng với tài khoản/email. |
| `TIMEOUT_RETRY_KEY` | `"TIMEOUT_RETRY_%s"` | Khóa lưu thời gian chờ giữa các lần gửi lại OTP nhằm tránh spam. |

---

### 7.4. `AllowedMimeType`

**File:** `src/main/java/nlu/eco/farm/enums/AllowedMimeType.java`  
**Mục đích:** Danh sách các định dạng tệp đính kèm được phép tải lên (ảnh minh chứng canh tác, chứng chỉ nhà kính...). Mỗi hằng số đều cài đặt phương thức `matchesMagic(byte[])` để kiểm tra chữ ký byte đầu tệp (magic bytes) chống giả mạo đuôi file, cùng hàm tra cứu `fromMimeType(String)`.

| Hằng số | `mimeType` | Magic Bytes kiểm tra | Giải thích |
|---|---|---|---|
| `JPEG` | `"image/jpeg"` | `FF D8 FF` | Ảnh định dạng JPEG/JPG. |
| `PNG` | `"image/png"` | `89 50 4E 47 0D 0A 1A 0A` | Ảnh định dạng PNG. |
| `WEBP` | `"image/webp"` | `RIFF....WEBP` | Ảnh định dạng WebP. |
| `PDF` | `"application/pdf"` | `%PDF` | Tài liệu định dạng PDF (thường dùng cho chứng chỉ). |

---

## 8. Mã lỗi hệ thống (`ErrorCode`)

**File:** `src/main/java/nlu/eco/farm/enums/ErrorCode.java`  
**Mục đích:** Quy chuẩn toàn bộ mã lỗi nghiệp vụ và hệ thống trả về trong API response. Mỗi hằng số gồm `code` (`Integer`) và `message` (`String`).

### Nhóm 1000 — Xác thực, Tài khoản, Phân quyền & Danh mục (Catalog)

| Hằng số | `code` | `message` | Giải thích |
|---|---|---|---|
| `USER_NOT_FOUND` | `1000` | User not found | Không tìm thấy tài khoản người dùng. |
| `JWT_INVALID` | `1002` | Invalid or expired session token | Token phiên đăng nhập không hợp lệ hoặc đã hết hạn. |
| `PASSWORD_OR_EMAIL_INVALID` | `1003` | Email or password is incorrect | Sai email hoặc mật khẩu đăng nhập. |
| `REQUIRE_ACTIVE_USER` | `1004` | The account must be activated before signing in | Tài khoản chưa được kích hoạt nên không thể đăng nhập. |
| `PASSWORD_NOT_MATCH` | `1005` | Password confirmation does not match | Mật khẩu xác nhận không trùng khớp. |
| `EMAIL_ALREADY_EXISTS` | `1006` | This email is already used by another account | Email đã được đăng ký bởi tài khoản khác. |
| `ROLE_NOT_FOUND` | `1007` | Role not found | Không tìm thấy vai trò trong hệ thống. |
| `PERMISSION_DENIED` | `1008` | You are not allowed to perform this action | Người dùng không có quyền thực hiện thao tác này. |
| `CODE_EXISTS` | `1009` | Catalog code already exists | Mã danh mục (nhà kính/giống cây...) đã tồn tại. |
| `CATALOG_CODE_LOCKED` | `1010` | Cannot change the code while a batch references it | Không thể sửa mã danh mục vì đang có lô sản xuất tham chiếu tới. |
| `VERSION_CONFLICT` | `1011` | The data was changed by someone else. Reload and try again | Xung đột phiên bản dữ liệu (optimistic locking), cần tải lại. |
| `INVALID_DATE` | `1012` | Invalid effective date | Ngày hiệu lực không hợp lệ (ví dụ ngày bắt đầu lớn hơn ngày kết thúc). |
| `GREENHOUSE_NOT_FOUND` | `1013` | Greenhouse not found | Không tìm thấy nhà kính. |
| `CERT_NO_EXISTS` | `1014` | Certificate number already exists | Số chứng chỉ đã tồn tại trong hệ thống. |
| `CATALOG_DELETE_LOCKED` | `1015` | Cannot delete because other data references this record | Không thể xóa bản ghi danh mục vì còn dữ liệu khác đang tham chiếu. |
| `CERTIFICATE_NOT_FOUND` | `1016` | Certificate not found | Không tìm thấy chứng chỉ. |

### Nhóm 2000 — Lô sản xuất (Batch), QR, Đóng gói, QC, Vận chuyển & Thu hồi

| Hằng số | `code` | `message` | Giải thích |
|---|---|---|---|
| `BATCH_NOT_FOUND` | `2001` | Batch not found | Không tìm thấy lô sản xuất. |
| `ACTIVATION_PRECONDITION_FAILED` | `2002` | Batch is not eligible for activation | Lô chưa đáp ứng đủ điều kiện để kích hoạt. |
| `BATCH_NOT_ACTIVE` | `2003` | Batch must be ACTIVE to print QR codes | Lô phải ở trạng thái `ACTIVE` mới được phép in mã QR. |
| `QR_NOT_FOUND` | `2004` | QR code not found | Không tìm thấy mã QR. |
| `QR_ALREADY_GENERATED` | `2005` | QR codes were already generated for this batch; use reprint=true | Lô đã sinh mã QR trước đó; cần truyền `reprint=true` để in lại. |
| `EXTRA_QR_REASON_REQUIRED` | `2006` | A reason is required when generating extra QR codes | Bắt buộc nhập lý do khi tạo bổ sung thêm mã QR. |
| `INVALID_SERIAL_RANGE` | `2007` | Invalid serial range | Khoảng số serial mã QR không hợp lệ. |
| `PACKAGE_NOT_FOUND` | `2008` | Package not found for this batch | Không tìm thấy thông tin đóng gói cho lô này. |
| `OPTIMISTIC_LOCK_CONFLICT` | `2009` | Batch version conflict | Xung đột phiên bản khi cập nhật đồng thời cùng một lô. |
| `BATCH_LOCKED` | `2010` | Batch data is locked; workers cannot be assigned | Dữ liệu lô đã khóa (`locked = true`), không thể phân công thêm nhân công. |
| `BATCH_NOT_ASSIGNED` | `2011` | You are not assigned to this batch | Bạn không được phân công vào lô này. |
| `VARIETY_NOT_FOUND` | `2012` | Variety not found | Không tìm thấy giống cây trồng. |
| `INVALID_WORKER` | `2013` | Invalid worker | Thông tin nhân công không hợp lệ. |
| `QC_SAMPLE_COUNT_INVALID` | `2014` | Brix and weight must contain exactly 5 samples | Dữ liệu đo QC phải gồm chính xác 5 mẫu Brix và 5 mẫu trọng lượng. |
| `QC_SAMPLE_VALUE_INVALID` | `2015` | Brix or weight sample value is invalid | Giá trị mẫu đo độ Brix hoặc trọng lượng không hợp lệ. |
| `QC_ISOLATION_NOT_MET` | `2016` | Isolation period has not elapsed; cannot pass quality control | Chưa đủ số ngày cách ly tối thiểu nên không thể đạt QC. |
| `QC_MAX_ATTEMPTS_EXCEEDED` | `2017` | The batch exceeded the maximum of 3 quality checks and was cancelled | Lô vượt quá tối đa 3 lần kiểm tra QC không đạt và đã bị hủy. |
| `QC_BATCH_STATUS_INVALID` | `2018` | The batch status does not allow a quality check | Trạng thái hiện tại của lô không cho phép thực hiện QC. |
| `QC_RECORD_NOT_FOUND` | `2019` | Quality check record not found | Không tìm thấy phiếu kiểm tra chất lượng. |
| `QC_ADMIN_NOTE_REQUIRED` | `2020` | An admin note is required when approving a quality check | Quản trị viên bắt buộc nhập ghi chú khi duyệt phiếu QC. |
| `QC_ALREADY_SUPERSEDED` | `2021` | This quality check was already superseded or processed | Phiếu QC này đã bị thay thế hoặc đã được xử lý trước đó. |
| `INVALID_STATUS_FILTER` | `2022` | Invalid batch status | Bộ lọc trạng thái lô truyền lên không hợp lệ. |
| `QR_SIGNING_NOT_READY` | `2023` | Cannot sign QR codes: signing key, Merkle snapshot, batch or label data is missing | Chưa đủ điều kiện ký số mã QR (thiếu khóa ký, Merkle snapshot, dữ liệu lô hoặc nhãn). |
| `QR_COUNT_MISMATCH` | `2024` | QR code count does not match the declared unit count of the batch | Số lượng mã QR không khớp với số đơn vị sản phẩm khai báo của lô. |
| `SHIPMENT_NOT_FOUND` | `2025` | Shipment not found | Không tìm thấy thông tin vận chuyển. |
| `SHIPMENT_STATUS_INVALID` | `2026` | Shipment status does not allow this action | Trạng thái chuyến vận chuyển hiện tại không cho phép thực hiện thao tác này. |
| `BATCH_NOT_SHIPPABLE` | `2027` | Batch status does not allow shipping | Trạng thái lô hiện tại không cho phép xuất đi vận chuyển. |
| `PRE_HARVEST_QC_REQUIRED` | `2028` | The batch has not passed the pre-harvest quality check | Lô chưa vượt qua kiểm tra chất lượng trước thu hoạch. |
| `BATCH_NOT_RECALLABLE` | `2029` | Batch status does not allow a recall | Trạng thái lô hiện tại không cho phép thực hiện thu hồi. |

### Nhóm 3000 — Neo dữ liệu Blockchain (Anchor)

| Hằng số | `code` | `message` | Giải thích |
|---|---|---|---|
| `ANCHOR_NOT_FOUND` | `3001` | Anchor not found | Không tìm thấy bản ghi neo blockchain. |
| `ANCHOR_NOT_RETRYABLE` | `3002` | Anchor is not in the FAILED state; it cannot be retried | Bản ghi neo không ở trạng thái `FAILED` nên không thể thử lại. |

### Nhóm 4000 — Sự kiện Canh tác, Công việc, Blockchain & Tệp đính kèm

| Hằng số | `code` | `message` | Giải thích |
|---|---|---|---|
| `EVENT_NOT_FOUND` | `4001` | Cultivation event not found | Không tìm thấy sự kiện canh tác. |
| `EVENT_SCHEMA_INVALID` | `4002` | Event data is invalid | Dữ liệu payload của sự kiện không đúng cấu trúc yêu cầu. |
| `EVENT_ORDER_INVALID` | `4003` | Event order is invalid | Thứ tự thời gian / trình tự sự kiện canh tác không hợp lệ. |
| `EVENT_ALREADY_REVIEWED` | `4004` | The event was already reviewed | Sự kiện canh tác này đã được kiểm duyệt trước đó. |
| `EVENT_ALREADY_SUPERSEDED` | `4005` | The event was already amended | Sự kiện canh tác này đã được đính chính / thay thế rồi. |
| `WORKER_INVALID_ROLE` | `4006` | Worker role is invalid | Vai trò của nhân công không phù hợp với thao tác/công việc. |
| `WORKER_NOT_ASSIGNED` | `4007` | Worker is not assigned to this batch | Nhân công chưa được phân công vào lô này. |
| `EVENT_APPROVER_NOT_ASSIGNED` | `4008` | You are not the assigned approver | Bạn không phải là người được chỉ định phê duyệt sự kiện này. |
| `TASK_NOT_FOUND` | `4009` | Task not found | Không tìm thấy công việc được giao. |
| `TASK_ALREADY_COMPLETED` | `4010` | Task is already completed or cancelled | Công việc đã hoàn thành hoặc đã bị hủy trước đó. |
| `ANCHOR_FAILED` | `4011` | Failed to anchor data on the blockchain | Gửi/xác nhận dữ liệu lên blockchain thất bại. |
| `FILE_EMPTY` | `4012` | File cannot be empty | Tệp tải lên bị rỗng (0 byte). |
| `FILE_TOO_LARGE` | `4013` | File exceeds the maximum allowed size | Dung lượng tệp vượt quá giới hạn cho phép. |
| `FILE_TYPE_NOT_ALLOWED` | `4014` | File type is not supported | Định dạng tệp không nằm trong danh sách `AllowedMimeType`. |
| `FILE_CONTENT_MISMATCH` | `4015` | File content does not match the declared MIME type | Nội dung thực tế (magic bytes) của tệp không khớp với MIME type khai báo. |
| `ATTACHMENT_NOT_FOUND` | `4016` | Attachment not found | Không tìm thấy tệp đính kèm. |

### Nhóm 5000, 6000 & 429 — Hệ thống, Nhật ký kiểm toán (Audit) & Giới hạn tốc độ

| Hằng số | `code` | `message` | Giải thích |
|---|---|---|---|
| `INTERNAL_SERVER_ERROR` | `5000` | Internal server error | Lỗi nội bộ không mong muốn trên máy chủ. |
| `FILE_READ_ERROR` | `5001` | Failed to read file content | Lỗi xảy ra khi đọc nội dung tệp. |
| `SYSTEM_HASH_ERROR` | `5002` | SHA-256 algorithm is not available on this system | Hệ thống không hỗ trợ hoặc không khởi tạo được thuật toán băm SHA-256. |
| `AUDIT_LOG_NOT_FOUND` | `6001` | Audit log record not found | Không tìm thấy bản ghi nhật ký kiểm toán (`AuditLog`). |
| `RATE_LIMITED` | `429` | Too many requests | Vượt quá giới hạn số lượng request cho phép trong khoảng thời gian quy định. |
