# Quy trình 7 bước tạo nhà xe mới và mở bán chuyến trên VietRoute

Tài liệu này hướng dẫn đúng **thứ tự 7 bước bắt buộc** (theo khóa ngoại và kiểm soát quyền phạm vi của hệ thống) để đưa một nhà xe mới hoàn chỉnh vào vận hành và hiển thị ngay trên trang tìm chuyến công khai (`/journeys`).

> **Ví dụ thực tế minh họa trong tài liệu:** **Nhà xe Hải Âu** (`HAIAU`, tham khảo lộ trình công khai tuyến Cao tốc 5B Hà Nội ↔ Hải Phòng với 5 điểm dừng thực tế: Bến xe Gia Lâm → Cầu vượt Vĩnh Tuy/Cầu Chui → Trạm dừng nghỉ Km52 Cao tốc 5B (Gia Lộc) → Văn phòng 602 Phạm Văn Đồng (Dương Kinh) → Bến xe Vĩnh Niệm). Bạn có thể thay thông tin này bằng bất kỳ nhà xe nào khác khi nhân bản.

---

## Tổng quan thứ tự 7 bước (bắt buộc làm đúng thứ tự)

```text
Bước 1: Tạo các Điểm đón/trả (LOCATION) trong Danh mục (gắn đúng Tỉnh → Xã/Phường + tọa độ GPS)
   ↓
Bước 2: Tạo Nhà xe (Carrier) — hệ thống tự sinh phạm vi dữ liệu CARRIER_<CODE>
   ↓
Bước 3: Tạo Xe (Vehicle) thuộc Nhà xe (chọn loại xe SEAT / SLEEPER / LIMOUSINE + biển số + số chỗ)
   ↓
Bước 4: Tạo Hồ sơ Tài xế (Driver) → Cấp tài khoản DRIVER → Tài xế đổi mật khẩu lần đầu → Kích hoạt hồ sơ
   ↓
Bước 5: Tạo Mẫu tuyến nhiều điểm dừng (Route + Route Stops: phút đến/rời, giá cộng dồn, đón/trả)
   ↓
Bước 6: Tạo Chuyến (Trip) → Mở bán (OPEN) → Bật lịch chạy hằng ngày (dailyService = true)
   ↓
Bước 7: Kiểm tra công khai tại trang Tìm chuyến (/journeys) & Tra cứu nhà xe (/carriers)
```

---

## Chi tiết từng bước (UI & API tương ứng)

### Bước 1 — Tạo các Điểm đón/trả (`LOCATION`) trong Danh mục

- **Màn hình UI:** Quản trị → **Danh mục** (`/admin/categories`) → chọn tab **Địa điểm (`LOCATION`)** → bấm **Thêm mới**.
- **API:** `POST /api/v1/admin/categories`
- **Lưu ý bắt buộc:**
  - `parentId` phải là **ID của một Xã/Phường (`WARD`) đang hoạt động** thuộc đúng **Tỉnh/Thành (`PROVINCE`)** (tra trước qua `GET /api/v1/categories?refType=PROVINCE` và `GET /api/v1/categories?refType=WARD&parentId=<provinceId>`).
  - `code`: chữ HOA + số/gạch dưới, 2–64 ký tự, duy nhất trong `LOCATION` (ví dụ `HAGIALAM`, `HAVINHTUY`, `HAGIALOC`, `HACAURAO2`, `HAVINHNIEM`).
  - `props`: bắt buộc đủ 4 trường theo schema của nhóm `LOCATION`: `nameEn`, `address`, `latitude`, `longitude` (để hiển thị đúng bản đồ Leaflet trên trang chi tiết chuyến).

Ví dụ payload mẫu cho 1 điểm dừng:

```json
{
  "type": "VALUE",
  "refType": "LOCATION",
  "code": "HAGIALAM",
  "name": "Bến xe Gia Lâm (Hải Âu)",
  "description": "Điểm đón trả đầu tuyến Hà Nội — Cao tốc 5B",
  "parentId": 1234,
  "active": true,
  "sortOrder": 101,
  "props": {
    "nameEn": "Gia Lam Bus Station (Hai Au)",
    "address": "Số 9 Ngô Gia Khảm, Bồ Đề, Hà Nội",
    "latitude": 21.0487,
    "longitude": 105.8788
  }
}
```

---

### Bước 2 — Tạo Nhà xe (`Carrier`)

- **Màn hình UI:** Quản trị → **Nhà xe** (`/admin/carriers`) → bấm **Thêm mới**.
- **API:** `POST /api/v1/admin/carriers`
- **Lưu ý:**
  - `code`: chữ HOA/số 3–40 ký tự, bắt đầu bằng chữ cái (ví dụ `HAIAU`). Hệ thống tự tạo phạm vi dữ liệu `CARRIER_HAIAU`.
  - `phone`: đúng định dạng số điện thoại (`0...` hoặc `+84...`, 8–15 chữ số).

```json
{
  "code": "HAIAU",
  "name": "Nhà xe Hải Âu",
  "phone": "02253717717",
  "description": "Tuyến chất lượng cao Hà Nội — Cao tốc 5B — Hải Phòng nhiều điểm đón trả (tham khảo lộ trình công khai).",
  "active": true
}
```

---

### Bước 3 — Tạo Xe (`Vehicle`)

- **Màn hình UI:** Quản trị → **Đội xe** (`/admin/fleet`) → tab **Xe** → bấm **Thêm mới**.
- **API:** `POST /api/v1/admin/vehicles`
- **Lưu ý:**
  - Lấy `vehicleTypeId` từ danh mục `VEHICLE_TYPE` (`SEAT`, `SLEEPER`, `LIMOUSINE`).
  - `plateNumber`: chữ HOA, số, dấu `-` hoặc `.` (ví dụ `15B-028.68`), không trùng biển số (DB chuẩn hóa bỏ dấu `-`/`.` để chống trùng).
  - Nên tạo **ít nhất 2 xe** nếu muốn mở nhiều khung giờ chạy song song hoặc 2 chiều liên tiếp không bị kiểm tra trùng lịch xe.

```json
{
  "carrierId": 10,
  "code": "HAIAU01",
  "plateNumber": "15B-028.68",
  "vehicleTypeId": 1,
  "capacity": 45,
  "active": true
}
```

---

### Bước 4 — Tạo Hồ sơ Tài xế (`Driver`) & Cấp tài khoản đăng nhập `DRIVER`

Đây là bước rất hay bị thiếu nếu mới dùng hệ thống: **một tài xế chỉ được phân công vào chuyến khi thỏa đủ 3 điều kiện**: (1) có tài khoản `DRIVER` thuộc đúng phạm vi nhà xe, (2) đã đổi mật khẩu tạm lần đầu (`mustChangePassword = false`), và (3) hồ sơ `carrier_drivers.active = true`.

1. **Tạo hồ sơ tài xế:** `POST /api/v1/admin/drivers`
   ```json
   {
     "carrierId": 10,
     "code": "TXHAIAU01",
     "name": "Nguyễn Văn Hải",
     "phone": "0912301501",
     "active": true
   }
   ```
2. **Cấp tài khoản đăng nhập `DRIVER` gắn phạm vi nhà xe:** `POST /api/v1/admin/drivers/{driverId}/account`
   - Hệ thống tự tạo tài khoản + gán vai trò `DRIVER` ở cả global và phạm vi `CARRIER_<CODE>` + liên kết `user_id` nguyên tử. Lúc này tài khoản ở trạng thái bắt đổi mật khẩu lần đầu và hồ sơ tài xế tự tạm khóa (`active = false`).
   ```json
   {
     "username": "txhaiau01",
     "displayName": "Nguyễn Văn Hải",
     "email": "txhaiau01@vietroute.vn",
     "password": "<MAT_KHAU_TAM_DU_DO_PHUC_TAP>",
     "version": 0
   }
   ```
3. **Tài xế đăng nhập lần đầu và đổi mật khẩu:**
   - Đăng nhập bằng `txhaiau01` tại `/login` (hoặc `POST /api/v1/auth/login`), sau đó đổi mật khẩu (`POST /api/v1/auth/change-password`) sang mật khẩu chính thức.
4. **Kích hoạt lại hồ sơ tài xế:** `PUT /api/v1/admin/drivers/{driverId}` với `active = true` và `version` mới nhất.

---

### Bước 5 — Tạo Mẫu tuyến nhiều điểm dừng (`Route` + `Route Stops`)

- **Màn hình UI:** Quản trị → **Tuyến đường** (`/admin/routes`) → bấm **Thêm mới**.
- **API:** `POST /api/v1/admin/routes`
- **Quy tắc quan trọng của mảng `stops` (2–32 điểm):**
  - Điểm đầu (`stopOrder = 1`): `arrivalOffsetMinutes = 0`, `departureOffsetMinutes = 0`, `cumulativeFare = 0`, `pickupAllowed = true`, `dropoffAllowed = false`.
  - Các điểm giữa: `arrivalOffsetMinutes <= departureOffsetMinutes` tăng dần, `cumulativeFare` không giảm theo thứ tự; bật `pickupAllowed = true` và/hoặc `dropoffAllowed = true` tùy điểm đón trả thực tế.
  - Điểm cuối: `pickupAllowed = false`, `dropoffAllowed = true`, `cumulativeFare` là giá trọn tuyến.
  - Không lặp cùng một `locationId` trong cùng 1 tuyến.

Ví dụ tuyến **Hà Nội → Cao tốc 5B → Hải Phòng (5 điểm dừng, 105 phút, 130.000đ)**:

| Thứ tự | Điểm dừng | Phút đến | Phút rời | Giá cộng dồn (VND) | Đón | Trả |
|---:|---|---:|---:|---:|:---:|:---:|
| 1 | Bến xe Gia Lâm (Hà Nội) | 0 | 0 | 0 | Có | Không |
| 2 | Gầm cầu vượt Vĩnh Tuy / Cầu Chui (Hà Nội) | 15 | 20 | 0 | Có | Không |
| 3 | Trạm dừng nghỉ Km52 Cao tốc 5B (Gia Lộc) | 55 | 65 | 70.000 | Có | Có |
| 4 | Văn phòng 602 Phạm Văn Đồng (Dương Kinh, Hải Phòng) | 85 | 90 | 120.000 | Không | Có |
| 5 | Bến xe Vĩnh Niệm (Lê Chân, Hải Phòng) | 105 | 105 | 130.000 | Không | Có |

> Làm tương tự 1 tuyến chiều ngược (`HAIAUHPHN`: Bến xe Vĩnh Niệm → 602 Phạm Văn Đồng → Trạm dừng Km52 → Vĩnh Tuy/Cầu Chui → Bến xe Gia Lâm) để khách tìm được cả 2 chiều.

---

### Bước 6 — Tạo Chuyến (`Trip`), Mở bán (`OPEN`) & Bật lịch hằng ngày (`dailyService`)

- **Màn hình UI:** Quản trị → **Chuyến xe** (`/admin/trips`).
- **Thứ tự 3 thao tác:**
  1. **Tạo chuyến (`DRAFT`):** `POST /api/v1/admin/trips` với `code`, `routeId`, `vehicleId`, `driverId`, `departureAt` (ISO-8601 UTC, sau thời điểm hiện tại), `capacity` (≤ số chỗ xe).
  2. **Mở bán (`OPEN`):** `PUT /api/v1/admin/trips/{id}/state` với `{ "status": "OPEN", "note": "Công bố mở bán tuyến Hà Nội - Hải Phòng", "version": 0 }`.
  3. **Bật lịch chạy hằng ngày:** `PUT /api/v1/admin/trips/{id}/schedule` với `{ "dailyService": true, "version": 1 }`.
     - Khi bật `dailyService = true` trên chuyến nguồn đã `OPEN`, hệ thống tự sinh chuyến mở bán cho các ngày kế tiếp khi người dùng tìm chuyến (không cần tạo tay từng ngày).

---

### Bước 7 — Kiểm tra ngay trên trang công khai

1. Mở **`/journeys?lang=vi`** (Tìm chuyến): chọn điểm đi **Hà Nội**, điểm đến **Hải Phòng** (hoặc ngược lại) → kiểm tra nhà xe mới xuất hiện cùng số chỗ còn trống, giá vé theo đúng chặng đón–trả.
2. Bấm vào 1 chuyến → kiểm tra tab **Thông tin chuyến** (biển số, loại xe, giờ chạy, tồn chỗ) và tab **Điểm dừng** (bản đồ Leaflet + đầy đủ các điểm đón/trả và giá chặng).
3. Mở **`/carriers?lang=vi`** (Tra cứu nhà xe) → kiểm tra nhà xe mới hiển thị đủ tên, số điện thoại, mô tả.
