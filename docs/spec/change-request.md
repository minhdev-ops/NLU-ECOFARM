# TÀI LIỆU CHANGE REQUEST (CR)

| Mục | Nội dung |
|---|---|
| **Mã CR** | CR-001 |
| **Tên CR** | Quản lý giống, duyệt chủ farm, quản lý farm – nhà màng và quy trình hỗ trợ kỹ thuật khi nhà màng gặp bệnh |
| **Ngày tạo** | 15/12/2026 |
| **Người yêu cầu** | _(điền tên)_ |
| **Mức ưu tiên** | _(Cao / Trung bình / Thấp)_ |
| **Trạng thái** | Draft |
| **Phiên bản** | 0.1 |

---

## 1. Bối cảnh & mục tiêu

Hệ thống hiện đã có nghiệp vụ quản lý farm và nhà màng. Change Request này bổ sung và điều chỉnh để:

1. Cho phép **Admin** quản lý danh mục **giống** và **duyệt tài khoản chủ farm**.
2. Cho phép **Farmer (chủ farm)** tự tạo farm, mỗi farm gồm **nhiều nhà màng** (kế thừa nghiệp vụ cũ).
3. Bổ sung **quy trình hỗ trợ kỹ thuật**: khi nhà màng gặp bệnh/sự cố, chủ farm gửi yêu cầu, **kỹ sư** tiếp nhận, đưa hướng xử lý và **giao nhiệm vụ** cho công nhân hoặc chủ farm tự thực hiện.

## 2. Phạm vi

**Trong phạm vi**
- Chức năng Admin: thêm/sửa/ẩn giống; duyệt/từ chối chủ farm.
- Chức năng Farmer: tạo/quản lý farm, nhà màng; tạo yêu cầu hỗ trợ kỹ thuật; tự thực hiện nhiệm vụ.
- Chức năng Kỹ sư: tiếp nhận yêu cầu, tạo hướng xử lý, giao nhiệm vụ.
- Chức năng Công nhân: xem và cập nhật nhiệm vụ được giao.
- Thông báo (notification) cho các bước chính.

**Ngoài phạm vi** _(xác nhận lại)_
- Thanh toán / tính phí dịch vụ kỹ sư.
- Chẩn đoán bệnh tự động bằng AI/hình ảnh.

## 3. Các vai trò (Actors)

| Vai trò | Mô tả |
|---|---|
| **Admin** | Quản trị hệ thống: quản lý giống, duyệt chủ farm, (tuỳ chọn) quản lý tài khoản kỹ sư. |
| **Farmer (Chủ farm)** | Sau khi được duyệt, tạo và quản lý farm, nhà màng, nhân sự làm công, gửi yêu cầu hỗ trợ. |
| **Kỹ sư (Engineer)** | Chuyên gia kỹ thuật, tiếp nhận yêu cầu hỗ trợ, đề xuất hướng xử lý và giao việc. |
| **Công nhân (Worker)** | Người làm công của farm, nhận và thực hiện nhiệm vụ xử lý. |

## 4. Yêu cầu chức năng

### 4.1. Admin

#### FR-A01 – Quản lý giống
- Admin **thêm mới** giống với các thông tin: tên giống, mã giống, loại cây, mô tả, hình ảnh, đặc tính (thời gian sinh trưởng, điều kiện nhiệt độ/độ ẩm khuyến nghị…) _(điều chỉnh theo nghiệp vụ thực tế)_.
- Admin **sửa**, **ẩn/hiện** (không xoá cứng nếu giống đã được sử dụng).
- Tên/mã giống **không được trùng**.
- Farmer chỉ chọn được các giống đang **hoạt động** khi trồng trên nhà màng.

#### FR-A02 – Duyệt chủ farm
- Admin xem danh sách tài khoản chủ farm đăng ký ở trạng thái **Chờ duyệt**.
- Admin xem chi tiết hồ sơ (họ tên, SĐT, email, địa chỉ, thông tin farm dự kiến, giấy tờ nếu có).
- Admin thao tác **Duyệt** hoặc **Từ chối** (bắt buộc nhập lý do khi từ chối).
- Chủ farm chỉ được dùng các chức năng nghiệp vụ sau khi **Đã duyệt**.
- Gửi thông báo (email/SMS/in-app) kết quả duyệt cho chủ farm.

### 4.2. Farmer (Chủ farm)

#### FR-F01 – Tạo và quản lý farm
- Farmer đã được duyệt có thể **tạo farm** (tên, địa chỉ/vị trí, diện tích, mô tả…).
- Một farmer có thể có **nhiều farm** _(xác nhận)_.
- Farmer xem, sửa thông tin farm của mình.

#### FR-F02 – Quản lý nhà màng trong farm _(giữ nghiệp vụ cũ)_
- Một farm có **nhiều nhà màng**.
- Giữ nguyên toàn bộ nghiệp vụ nhà màng hiện tại (thêm/sửa nhà màng, gán giống, theo dõi vụ trồng…).
- Chỉ cập nhật liên kết dữ liệu để nhà màng thuộc farm do farmer tạo.

#### FR-F03 – Quản lý người làm công
- Farmer thêm/gán công nhân vào farm (và có thể gán theo nhà màng) _(xác nhận mức độ cần thiết trong CR này)_.

#### FR-F04 – Tạo yêu cầu hỗ trợ kỹ thuật
- Khi nhà màng gặp bệnh/vấn đề, farmer chọn **nhà màng** → **Tạo yêu cầu hỗ trợ**.
- Thông tin yêu cầu: nhà màng, tiêu đề, mô tả triệu chứng, mức độ khẩn cấp, **hình ảnh/video đính kèm**, ngày phát hiện.
- Farmer theo dõi trạng thái yêu cầu và có thể huỷ khi chưa được kỹ sư tiếp nhận.

### 4.3. Kỹ sư

#### FR-E01 – Tiếp nhận yêu cầu
- Kỹ sư xem danh sách yêu cầu hỗ trợ (được phân công hoặc trong hàng chờ chung) _(xác nhận cơ chế phân công)_.
- Kỹ sư **nhận xử lý** yêu cầu → trạng thái chuyển **Đang xử lý**.
- Kỹ sư có thể trao đổi/hỏi thêm thông tin từ farmer (bình luận/chat trong yêu cầu).

#### FR-E02 – Tạo hướng giải quyết
- Kỹ sư **vào tạo giúp hướng giải quyết** cho yêu cầu gồm: chẩn đoán/nguyên nhân, danh sách **các bước xử lý**, vật tư/thuốc cần dùng, lưu ý an toàn, thời hạn mong muốn.
- Mỗi bước xử lý có thể được chuyển thành **nhiệm vụ** (task) để giao.

#### FR-E03 – Giao nhiệm vụ
- Với mỗi nhiệm vụ trong hướng giải quyết, kỹ sư **chọn người thực hiện**:
  - **Công nhân** của farm, hoặc
  - **Chủ farm** (chủ farm tự làm).
- Kỹ sư đặt hạn hoàn thành, mức ưu tiên, ghi chú.
- Người được giao nhận thông báo.

> **Ghi chú:** Theo yêu cầu, việc giao nhiệm vụ có thể do kỹ sư giao; chủ farm cũng có thể **tự nhận làm** hoặc **giao lại cho công nhân**. Cần xác nhận quyền "giao lại" (xem mục 9).

### 4.4. Người thực hiện (Công nhân / Chủ farm)

#### FR-W01 – Thực hiện nhiệm vụ
- Xem danh sách nhiệm vụ được giao (kèm chi tiết bước, hình ảnh hướng dẫn).
- Cập nhật trạng thái: **Chưa làm → Đang làm → Hoàn thành**.
- Đính kèm ảnh/ghi chú kết quả khi hoàn thành.

#### FR-E04 – Theo dõi & đóng yêu cầu
- Khi tất cả nhiệm vụ hoàn thành, kỹ sư/farmer **xác nhận** và **đóng yêu cầu** (có thể đánh giá kết quả xử lý).
- Nếu chưa hết bệnh, có thể **mở lại** hoặc tạo hướng giải quyết bổ sung.

## 5. Luồng nghiệp vụ

### 5.1. Đăng ký và duyệt chủ farm

```
Farmer đăng ký → [Chờ duyệt] → Admin xem hồ sơ
                                 ├─ Duyệt    → [Đã duyệt]  → Farmer dùng hệ thống
                                 └─ Từ chối  → [Từ chối]   → Thông báo kèm lý do
```

### 5.2. Hỗ trợ kỹ thuật khi nhà màng gặp bệnh

```
Farmer tạo yêu cầu hỗ trợ (kèm ảnh/mô tả)
        ↓
[Mới tạo] → Kỹ sư tiếp nhận → [Đang xử lý]
        ↓
Kỹ sư tạo hướng giải quyết (các bước xử lý)
        ↓
Kỹ sư giao nhiệm vụ cho:
   ├─ Công nhân của farm
   └─ Chủ farm (tự làm)
        ↓
Người được giao thực hiện → cập nhật trạng thái + ảnh kết quả
        ↓
[Hoàn thành nhiệm vụ] → Xác nhận → [Đã đóng]
```

## 6. Trạng thái đề xuất

**Tài khoản chủ farm:** `Chờ duyệt` → `Đã duyệt` | `Từ chối` | `Khoá`

**Yêu cầu hỗ trợ:** `Mới tạo` → `Đã tiếp nhận` → `Đang xử lý` → `Chờ xác nhận` → `Đã đóng` (hoặc `Đã huỷ`)

**Nhiệm vụ:** `Chưa làm` → `Đang làm` → `Hoàn thành` (hoặc `Huỷ`)

## 7. Phân quyền (ma trận tóm tắt)

| Chức năng | Admin | Farmer | Kỹ sư | Công nhân |
|---|:---:|:---:|:---:|:---:|
| Thêm/sửa giống | ✅ | ❌ | ❌ | ❌ |
| Xem/chọn giống | ✅ | ✅ | ✅ | ✅ |
| Duyệt chủ farm | ✅ | ❌ | ❌ | ❌ |
| Tạo/sửa farm | ❌ | ✅ (của mình) | ❌ | ❌ |
| Quản lý nhà màng | ❌ | ✅ (của mình) | 👁️ xem | 👁️ xem |
| Tạo yêu cầu hỗ trợ | ❌ | ✅ | ❌ | ❌ |
| Tiếp nhận & tạo hướng giải quyết | ❌ | ❌ | ✅ | ❌ |
| Giao nhiệm vụ | ❌ | ✅ _(giao lại, xác nhận)_ | ✅ | ❌ |
| Thực hiện nhiệm vụ | ❌ | ✅ (nếu được giao) | ❌ | ✅ |

## 8. Đề xuất mô hình dữ liệu (tham khảo)

| Bảng / Thực thể | Trường chính |
|---|---|
| `Variety` (Giống) | id, code, name, type, description, image, status, created_by |
| `FarmerProfile` | id, user_id, approval_status, approved_by, approved_at, reject_reason |
| `Farm` | id, owner_id, name, address, area, status |
| `Greenhouse` (Nhà màng) | id, farm_id, name, area, variety_id, status _(giữ như cũ)_ |
| `FarmWorker` | id, farm_id, user_id, status |
| `SupportRequest` | id, greenhouse_id, farmer_id, engineer_id, title, description, severity, status, created_at, closed_at |
| `SupportAttachment` | id, request_id, file_url, type |
| `Solution` (Hướng giải quyết) | id, request_id, engineer_id, diagnosis, notes |
| `Task` (Nhiệm vụ) | id, solution_id, title, description, assignee_id, assignee_role, due_date, status, result_note |
| `TaskAttachment` | id, task_id, file_url |
| `Notification` | id, user_id, type, ref_id, is_read |

## 9. Câu hỏi cần làm rõ

1. "Giống" ở đây là giống cây trồng, gồm những thuộc tính nào? Có cần danh mục loại cây không?
2. Một farmer được tạo bao nhiêu farm? Có giới hạn không?
3. Kỹ sư được **phân công** cho từng yêu cầu hay **tự nhận** từ hàng chờ chung? Kỹ sư do Admin tạo tài khoản?
4. Chủ farm có quyền **giao lại** nhiệm vụ do kỹ sư giao cho công nhân không, hay chỉ kỹ sư giao?
5. Kỹ sư có được xem toàn bộ dữ liệu farm/nhà màng hay chỉ phần liên quan yêu cầu hỗ trợ?
6. Tài khoản công nhân do chủ farm tạo hay công nhân tự đăng ký?
7. Kênh thông báo: in-app, email, SMS, Zalo?
8. Dữ liệu farm/nhà màng hiện có sẽ **migrate** như thế nào (gán chủ farm cho dữ liệu cũ)?

## 10. Tiêu chí nghiệm thu (Acceptance Criteria)

- [ ] Admin thêm được giống mới; không thể thêm trùng tên/mã.
- [ ] Admin duyệt/từ chối được chủ farm; farmer chưa duyệt không truy cập được chức năng nghiệp vụ.
- [ ] Farmer đã duyệt tạo được farm và thêm nhiều nhà màng; nghiệp vụ nhà màng cũ hoạt động không đổi.
- [ ] Farmer tạo được yêu cầu hỗ trợ kèm ảnh cho một nhà màng cụ thể.
- [ ] Kỹ sư nhận được yêu cầu, tạo được hướng giải quyết gồm nhiều bước/nhiệm vụ.
- [ ] Kỹ sư giao được nhiệm vụ cho công nhân hoặc cho chủ farm; người nhận được thông báo.
- [ ] Người thực hiện cập nhật được trạng thái và kết quả; yêu cầu được đóng khi hoàn thành.
- [ ] Phân quyền đúng theo ma trận mục 7; mỗi farmer chỉ thấy dữ liệu của mình.
- [ ] Dữ liệu cũ vẫn truy cập được sau khi triển khai.

## 11. Ảnh hưởng & rủi ro

| Hạng mục | Ảnh hưởng / Rủi ro | Biện pháp |
|---|---|---|
| Dữ liệu hiện có | Farm/nhà màng cũ chưa có chủ sở hữu theo luồng mới | Script migrate, gán chủ farm mặc định |
| Phân quyền | Thêm 2 vai trò mới (Kỹ sư, Công nhân) | Rà soát RBAC, kiểm thử phân quyền |
| Upload ảnh/video | Dung lượng lưu trữ tăng | Giới hạn kích thước, nén ảnh |
| Người dùng cũ | Cần được duyệt lại? | Tự động đánh dấu "Đã duyệt" cho tài khoản cũ |

## 12. Ước lượng & kế hoạch _(điền sau)_

| Giai đoạn | Nội dung | Ước lượng |
|---|---|---|
| 1 | Admin: giống + duyệt chủ farm | _..._ |
| 2 | Farmer: farm + nhà màng (điều chỉnh) | _..._ |
| 3 | Yêu cầu hỗ trợ + hướng giải quyết + giao nhiệm vụ | _..._ |
| 4 | Thông báo, kiểm thử, migrate dữ liệu | _..._ |

## 13. Phê duyệt

| Vai trò | Họ tên | Chữ ký | Ngày |
|---|---|---|---|
| Người yêu cầu | | | |
| Business Analyst | | | |
| Tech Lead | | | |
| Product Owner | | | |
