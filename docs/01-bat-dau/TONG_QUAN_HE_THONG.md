# Tổng quan VietRoute

Đọc trong khoảng 10 phút trước khi vào [phần thành viên](../05-ke-hoach/PHAN_CONG.md) và [demo, hỏi–đáp](../05-ke-hoach/DEMO_VA_HOI_DAP.md). Mốc phát hành thật và phần đang chờ nằm tại [tiến độ](../05-ke-hoach/TIEN_DO_VA_KE_HOACH_NHOM.md).

## Bài toán và phạm vi

VietRoute là web quản lý nhà xe và đặt chỗ xe khách theo **chặng**. Điều hành chuẩn bị tuyến/chuyến, tiếp nhận yêu cầu đặt chỗ và ghi tiền thực thu/hoàn; tài xế xác nhận mốc đến/rời điểm; khách tìm chuyến và xem đơn của mình; quản trị cấp tài khoản/quyền. Chưa đánh số ghế cố định.

```mermaid
flowchart LR
    C[Danh mục và địa điểm] --> A[Nhà xe, xe, tài xế]
    A --> R[Tuyến và điểm dừng]
    R --> T[Chuyến và snapshot]
    T --> S[Khách tìm chặng]
    S --> P[Đơn PENDING]
    P --> B[Điều hành xác nhận, giữ chỗ]
    B --> M[Ghi thu hoặc hoàn]
    B --> D[Tài xế xác nhận tiến độ]
    M --> Q[Báo cáo theo phạm vi]
    D --> Q
```

Không có GPS/app mobile, email/reset mật khẩu qua thư, upload/avatar/logo, job/Redis/metrics hoặc cổng thanh toán. Địa điểm có tọa độ tĩnh và link Maps; đó không phải vị trí xe hoặc ETA trực tiếp. Dữ liệu nền do dự án giả lập, không phải lịch vận tải thương mại đã được xác minh.

## Công nghệ và trách nhiệm

| Thành phần | Dùng trong dự án |
|---|---|
| Java | Target17, phát triển bằng JDK21; Maven Wrapper, WAR/Tomcat10.1 |
| Spring MVC6 và Thymeleaf | Controller/page và REST, render HTML tại server; không Spring Boot |
| Spring Security, Nimbus JWT, BCrypt | Xác thực và bảo vệ request; grant endpoint lấy từ DB |
| Spring Data JPA/Hibernate | CRUD/entity và query native; quy ước chuyển tra cứu/khóa sang JPA, không tự tạo schema hoặc OSIV |
| JDBC | CustomRepo ghi batch cùng transaction JPA; migration, schema và nhật ký API là hạ tầng JDBC |
| PostgreSQL | DB đang chạy; 8 SQL nền và bước Category, array/JSONB/advisory lock/pg_trgm |
| Oracle26ai | Có driver/profile chuẩn bị, runtime còn bị chặn; chưa chuyển SQL hoặc kiểm nghiệp vụ thật |
| Bootstrap/CSS/JavaScript | UI tab/modal, validation và paging server; Node chỉ phục vụ phát triển/CI |

Phiên bản chính xác đọc [pom.xml](../../pom.xml) và [package.json](../../package.json); không duy trì bảng version thứ hai dễ lỗi thời.

## Bản đồ source và dữ liệu

| Khối | File Java | Bảng | Trách nhiệm |
|---|---:|---:|---|
| auth | 46 | 8 | User/role/function/menu/API, scope, lifecycle và history |
| business/catalog | 11 | 1 | Danh mục chung, cây tỉnh/xã và điểm đón trả |
| business/carrier | 24 | 3 | Nhà xe, xe, hồ sơ tài xế |
| business/trip | 56 | 6 | Tuyến/chuyến, lịch hằng ngày, snapshot, chặng, tiến độ và tìm chuyến |
| business/booking | 19 | 2 | Đơn và sự kiện trạng thái/thu–hoàn |
| business/report | 10 | 0 | Báo cáo và dashboard đọc dữ liệu nghiệp vụ |
| business/bootstrap | 7 | 0 | Khởi tạo nền có cờ bật rõ ràng |
| common | 58 | 1 | Nền MVC/DB, response/lỗi và api_request_journal |
| History migration | — | 1 | vietroute_schema_history |

Source có 231 file Java trong ba khối chính, gồm14 interface projection được chấp thuận bổ sung và 22 bảng sau migration Category, gồm history. Xem tên bảng và quan hệ tại [schema](../02-phat-trien/SCHEMA_VA_PHAN_QUYEN.md). Số file là mốc source, không phải bằng chứng một thành viên đã viết toàn bộ khối được phân công.

## Một request đi qua đâu

```mermaid
flowchart LR
    U[Browser] --> F[Trace, journal, body guard]
    F --> J[CSRF và JWT]
    J --> E[EndpointAccess đọc grant DB]
    E --> C[Controller và Request validation]
    C --> S[Service và transaction]
    S --> R[Repo: scope, owner, khóa, SQL/JPA]
    R --> DB[(PostgreSQL)]
    DB --> O[DTO và envelope hoặc lỗi có traceId]
    O --> U
```

Menu giúp điều hướng; backend kiểm lại endpoint và SQL kiểm dữ liệu được thấy. Mỗi request private không phải chỉ một SELECT: có các lần đọc account/grant và kiểm nghiệp vụ. Không quảng bá số query hoặc tải thực tế chưa đo.

## Từ luồng chung đến phần mỗi người

| Người học | Mở phần của mình |
|---|---|
| hieuv526034 | [Dev nền, DB/deploy và báo cáo/dashboard](../05-ke-hoach/PHAN_CONG.md#hieuv526034) |
| BangPhamIT | [Dev catalog/carrier/trip/booking và UI](../05-ke-hoach/PHAN_CONG.md#bangphamit) |
| anhhoang104 | [Báo cáo Word, sơ đồ và tổng hợp bản nộp](../05-ke-hoach/PHAN_CONG.md#anhhoang104) |
| hiencoi250404-design | [Test thủ công, ảnh chức năng và báo cáo Word](../05-ke-hoach/PHAN_CONG.md#hiencoi250404-design) |

Hai dev chịu source và test của thay đổi mình viết; Anh chủ trì báo cáo Word/sơ đồ, Hien test thủ công/chụp ảnh chức năng; cả hai cùng hoàn thiện bản nộp. Test tự động do hai dev phụ trách. Học luồng trước/sau phần mình để bàn giao được bằng ID, trạng thái, testcase và bằng chứng. Phân công mới từ02/11/2026 không thay tác giả code đã có; đóng góp thực đối chiếu commit/PR.

## Sử dụng danh mục chung

Một menu mở workspace với các tab nhóm. Tỉnh/thành và xã/phường dùng bảng cây, mở cha mới tải con. Địa điểm có đường dẫn tỉnh → xã/phường → điểm đón trả. Tìm mã/tên có dấu hoặc không dấu lấy cả tổ tiên và mở đường dẫn đến kết quả. Loại xe có số chỗ trong props; tọa độ địa điểm chọn bằng ghim bản đồ.

## Tổng hợp Use Case toàn hệ thống

| Mã UC | Tác nhân | Tên Use Case | Đường dẫn chính |
|---|---|---|---|
| UC-01 | Khách vãng lai | Xem trang chủ, đổi ngôn ngữ (`vi`/`en`), mở menu điều hướng nhanh | `/` |
| UC-02 | Khách vãng lai | Tra cứu danh sách và SĐT liên hệ các nhà xe đang hoạt động | `/carriers` |
| UC-03 | Khách vãng lai / Khách | Tìm chuyến theo tuyến/địa điểm/ngày/giờ/nhà xe và xem bản đồ lộ trình | `/journeys` |
| UC-04 | Mọi người dùng | Đăng nhập `username`/`password`, tùy chọn Ghi nhớ đăng nhập (`rememberMe`) | `/login` |
| UC-05 | Mọi người dùng | Đổi mật khẩu (bắt buộc/chủ động) và xem hồ sơ tài khoản | `/account` |
| UC-06 | Đã đăng nhập | Xem Dashboard cá nhân và biểu đồ phân bố theo vai trò | `/dashboard` |
| UC-07 | Đã đăng nhập | Đăng xuất và vô hiệu hóa phiên hiện tại (`tokenVersion`) | `/login` |
| UC-08 | Khách hàng | Xem báo giá chặng và gửi yêu cầu đặt chỗ `WEB PENDING` | `/journeys` |
| UC-09 | Khách hàng | Theo dõi đơn của tôi, lịch sử thu/hoàn và liên hệ tài xế (`tel:`) | `/my-bookings` |
| UC-10 | Khách hàng | Hủy đơn đặt chỗ của chính mình khi đủ điều kiện | `/my-bookings` |
| UC-11 | Điều hành | Quản lý phương tiện (xe, biển số, sức chứa) trong scope nhà xe | `/operations/vehicles` |
| UC-12 | Điều hành | Quản lý hồ sơ tài xế trong scope nhà xe | `/operations/drivers` |
| UC-13 | Điều hành | Tạo/sửa mẫu tuyến, điểm dừng (offset/giá) và xem bản đồ lộ trình | `/operations/routes` |
| UC-14 | Điều hành | Tạo chuyến (`DRAFT`), mở bán (`OPEN`), đổi phân công, xem bản đồ & hủy chuyến | `/operations/trips` |
| UC-15 | Điều hành | Bật/tắt lịch chạy hằng ngày 7 ngày cho chuyến nguồn cố định | `/operations/trips` |
| UC-16 | Điều hành | Tìm kiếm, lọc và xem chi tiết đơn đặt chỗ trong scope nhà xe | `/operations/bookings` |
| UC-17 | Điều hành | Xác nhận giữ chỗ (`CONFIRMED`), từ chối, tạo đơn `PHONE` và hủy đơn | `/operations/bookings` |
| UC-18 | Điều hành | Ghi nhận thu tiền (`PAYMENT`) và hoàn tiền (`REFUND`) thủ công | `/operations/bookings` |
| UC-19 | Điều hành / Quản trị | Xem báo cáo doanh thu, lượt chỗ và biểu đồ phân bố theo ngày VN | `/operations/reports` |
| UC-20 | Tài xế | Xem danh sách chuyến được phân công và thông tin xe/lộ trình | `/driver/trips` |
| UC-21 | Tài xế | Xem danh sách hành khách đón/trả theo điểm dừng | `/driver/trips` |
| UC-22 | Tài xế | Xác nhận tiến độ chuyến tuần tự `START` → `ARRIVE` → `DEPART` → `COMPLETE` | `/driver/trips` |
| UC-23 | Quản trị | Quản lý tài khoản, trạng thái, mở khóa và đặt lại mật khẩu tạm | `/operations/accounts` |
| UC-24 | Quản trị | Quản lý Role, Function, tài nguyên Menu/API và phạm vi nhà xe (Scope) | `/operations/access` |
| UC-25 | Quản trị | Quản trị danh mục chung, cây tỉnh/xã và ghim tọa độ địa điểm trên bản đồ | `/operations/categories` |
| UC-26 | Quản trị | Quản trị danh sách nhà xe | `/operations/carriers` |
| UC-27 | Quản trị | Tra cứu tài liệu API Swagger (theo grant quản trị) | `/docs` |
| UC-28 | Quản trị | Tra cứu Nhật ký API đã lọc, xem `traceId` và xuất cURL/Postman | `/operations/api-journal` |

Chi tiết kịch bản kiểm thử tương ứng xem tại [Bộ test case nghiệp vụ](../05-ke-hoach/BO_TEST_CASE_NGHIEP_VU.md).
