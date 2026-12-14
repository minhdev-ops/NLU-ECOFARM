# Packaging V2 — Fruit & Shared QR Code Update

Tài liệu tổng hợp thay đổi nghiệp vụ đóng gói & mã QR phiên bản V2 (không chỉnh sửa hay làm ảnh hưởng các API V1 hiện có).

---

## 1. Tổng quan nghiệp vụ mới

```
Batch (1) ──► PackageEntity (unitCount = N) ──► QrCode (1 mã QR chung) ◄── Fruit (N dòng, serial_no = 1..N)
```

- Khi kích hoạt lô qua API V2 (`POST /api/v2/batches/{batchId}/activate`), trong **cùng một transaction**:
  1. Lưu `PackageEntity` với `unitCount` (số lượng trái), dựng `MerkleSnapshot`, chuyển trạng thái lô sang `ANCHORING`, tạo `Anchor` và `OutboxEvent`.
  2. Tạo **01 bản ghi `QrCode` chung** (chuỗi 24 ký tự Base62, trạng thái `GENERATED`) gắn với `PackageEntity`.
  3. Sinh **đúng `unitCount` bản ghi trong bảng `fruits`** với `serial_no` tăng dần từ `1` đến `unitCount`, cùng trỏ về `qr_code_id` chung đó.
  4. Ghi nhận thêm `qrCodeId`, `qrCode`, `fruitCount` vào `AuditLog` (`BATCH_ACTIVATE`).
- Toàn bộ API V1 (`PackagingResource`, bao gồm `POST /api/v1/batches/{batchId}/activate`, `POST /api/v1/batches/{batchId}/qr/extra`, v.v.) được giữ nguyên để đảm bảo tương thích ngược.

---

## 2. Thay đổi Database & Entity

### Liquibase Migration
- **File mới:** `src/main/resources/db/changes/002-create-fruits-table.sql`
- **Đã đăng ký tại:** `src/main/resources/db/changelog/db.changelog-master.xml`

```sql
CREATE TABLE "fruits" (
    "id"         BIGSERIAL PRIMARY KEY,
    "version"    BIGINT  NOT NULL DEFAULT 0,
    "is_active"  BOOLEAN NOT NULL DEFAULT TRUE,
    "created_at" BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,
    "updated_at" BIGINT  NOT NULL DEFAULT (EXTRACT(EPOCH FROM CURRENT_TIMESTAMP) * 1000)::BIGINT,

    "qr_code_id" BIGINT  NOT NULL,
    "serial_no"  INTEGER NOT NULL,
    CONSTRAINT "uk_fruits_qr_code_serial" UNIQUE ("qr_code_id", "serial_no")
);

CREATE INDEX "idx_fruits_qr_code_id" ON "fruits" ("qr_code_id");
```

### Entities
- **Tạo mới:** `src/main/java/jakarta/ecofarm_backend/infrastructure/persistence/entity/Fruit.java`
  - Kế thừa `BaseEntity` (`id`, `version`, `is_active`, `created_at`, `updated_at`).
  - Quan hệ `@ManyToOne(fetch = FetchType.LAZY, optional = false)` tới `QrCode` (`qr_code_id`).
  - Trường `serialNo` (`serial_no`, `NOT NULL`), unique theo `(qr_code_id, serial_no)`.
- **Cập nhật:** `src/main/java/jakarta/ecofarm_backend/infrastructure/persistence/entity/QrCode.java`
  - Thêm `@OneToMany(mappedBy = "qrCode", fetch = FetchType.LAZY)` danh sách `fruits`.

---

## 3. Repository & Service

- **Tạo mới:**
  - `src/main/java/jakarta/ecofarm_backend/infrastructure/persistence/repository/FruitRepository.java`
  - `src/main/java/jakarta/ecofarm_backend/infrastructure/persistence/repository/impl/FruitRepositoryImpl.java`
    - `persistAll(List<Fruit>)` hỗ trợ batch flush mỗi `500` dòng và chỉ detach từng `Fruit` vừa flush để tối ưu bộ nhớ khi `unitCount` lớn mà không làm detached các entity khác trong transaction.
    - Hỗ trợ truy vấn `findByQrCodeIdOrderBySerialNoAsc`, `findPageByQrCodeId`, `countByQrCodeId`.
  - `src/main/java/jakarta/ecofarm_backend/infrastructure/service/FruitService.java`
  - `src/main/java/jakarta/ecofarm_backend/infrastructure/service/impl/FruitServiceImpl.java`
    - `generateForQrCode(QrCode qrCode, int unitCount)`: sinh tuần tự `serialNo = 1..unitCount` và lưu xuống DB.
- **Cập nhật:**
  - `src/main/java/jakarta/ecofarm_backend/infrastructure/service/PackagingService.java`
  - `src/main/java/jakarta/ecofarm_backend/infrastructure/service/impl/PackagingServiceImpl.java`
    - Bổ sung `activateBatchV2(...)` (`@Transactional`): gọi `activateBatch(...)` + tạo 1 `QrCode` chung + gọi `fruitService.generateForQrCode(sharedQr, unitCount)`.
    - Bổ sung `listQrLabelsV2(Long batchId)`: chỉ đọc (không tự ghi DB), trả về danh sách `QrLabelView` theo từng `Fruit` (`serial = 1..unitCount`) gắn với cùng mã `QrCode` chung.

---

## 4. API V2 (Facade & Resource)

- **Cập nhật:**
  - `src/main/java/jakarta/ecofarm_backend/modules/packaging/facade/PackagingFacade.java`
  - `src/main/java/jakarta/ecofarm_backend/modules/packaging/facade/impl/PackagingFacadeImpl.java`
    - Gắn `@Transactional` cho `activateBatchV2(...)` và gọi `packagingService.activateBatchV2(...)`.
    - Bổ sung `listQrLabelsV2(Long batchId)`.
  - `src/main/java/jakarta/ecofarm_backend/modules/packaging/PackagingV2Resource.java`

### Danh sách Endpoint V2

| Method | Path | Roles | Mô tả |
| :--- | :--- | :--- | :--- |
| `POST` | `/api/v2/batches/{batchId}/activate` | `PACKER`, `ENGINEER`, `ADMIN` | Kích hoạt lô, lưu `PackageEntity(unitCount)`, tạo 1 `QrCode` chung và sinh đúng `unitCount` dòng `Fruit` (`serial_no = 1..unitCount`). Trả HTTP `202 Accepted`. |
| `GET` | `/api/v2/batches/{batchId}/qr/codes` | `PACKER`, `ENGINEER`, `ADMIN`, `QUALITY_CONTROL`, `USER` | Trả danh sách `QrLabelResponse` theo bảng `fruits` (`serial = 1..unitCount`) cùng chia sẻ 1 `qrCode` và `traceUrl`. |

---

## 5. Kiểm tra biên dịch & Unit Test

- **Test mới:** `src/test/java/jakarta/ecofarm_backend/infrastructure/service/impl/PackagingV2FruitTest.java`
  - `fruitServiceGeneratesExactUnitCountWithSequentialSerialNo`: kiểm tra sinh đúng số lượng `unitCount` và `serialNo` tuần tự `1..N`, cùng trỏ về 1 `QrCode`.
  - `activateBatchV2CreatesOneSharedQrCodeAndExactUnitCountFruits`: kiểm tra luồng activate V2 chỉ tạo đúng 1 `QrCode` chung (`GENERATED`), sinh đúng `unitCount` dòng `Fruit`, và ghi nhận `fruitCount` + `qrCode` vào audit detail.
  - `listQrLabelsV2ReturnsOneLabelPerFruitSharingCommonQrCode`: kiểm tra `listQrLabelsV2` trả đủ `unitCount` nhãn với `serial = 1..unitCount` và cùng `qrCode` / `traceUrl`.
- **Kết quả kiểm tra:**
  - Biên dịch toàn bộ **406 file main** + **38 file test**: **Thành công (0 lỗi)**.
  - Chạy bộ unit test module packaging (`PackagingV2FruitTest`, `PackagingServiceImplTest`, `PackagingFacadeImplTest`, `PackagingFacadeQrCountTest`, `QrLabelPreviewTest`): **24/24 tests passed**.

---

## 6. Lưu ý triển khai

- Chạy Liquibase migration (`002-create-fruits-table.sql`) trước khi khởi động WildFly vì `persistence.xml` đang bật `hibernate.hbm2ddl.auto=validate`.
- API `POST /api/v1/batches/{batchId}/qr/extra` vẫn được giữ nguyên (có thể chủ động disable ở tầng cấu hình/router khi không còn sử dụng).
