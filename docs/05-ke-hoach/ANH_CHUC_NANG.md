# Bộ Ảnh Chức Năng Minh Họa VietRoute

Tài liệu tổng hợp ảnh chụp giao diện thực tế mới nhất phục vụ báo cáo đồ án, thuyết trình và đối chiếu nghiệm thu. Toàn bộ 46 ảnh chi tiết các màn hình quản trị/tài xế/điều hành trước đó và 12 sơ đồ kiến trúc/UML (SVG + PNG) được lưu trữ kèm theo trong [tư liệu gốc](bao-cao/Tu_lieu_VietRoute_Nhom_10.zip).

## 1. Trang chủ & Điều hướng (Desktop & Mobile)

### Trang chủ Desktop & Menu điều hướng nhanh
![Trang chủ Desktop và Menu điều hướng nhanh](anh-chuc-nang/01-trang-chu-desktop.png)

### Trang chủ Mobile (390 px) & Thanh điều hướng dưới cùng có nút Đăng nhập
![Trang chủ Mobile với thanh điều hướng dưới cùng](anh-chuc-nang/02-trang-chu-mobile.png)

## 2. Đăng nhập hệ thống

![Màn hình Đăng nhập Desktop](anh-chuc-nang/03-dang-nhap-desktop.png)

## 3. Tìm chuyến, Chi tiết hành trình & Tra cứu nhà xe

### Tìm chuyến trên Mobile (có nút Hướng dẫn sử dụng & bộ lọc tỉnh/xã/điểm)
![Tìm chuyến trên Mobile](anh-chuc-nang/04-tim-chuyen-mobile.png)

### Kết quả tìm chuyến & phân trang trên Mobile
![Kết quả tìm chuyến trên Mobile](anh-chuc-nang/05-ket-qua-tim-chuyen-mobile.png)

### Chi tiết hành trình (`Thông tin chuyến` & `Điểm dừng` kèm bản đồ lộ trình Leaflet)
![Tìm chuyến Desktop](anh-chuc-nang/09-tim-chuyen-desktop.png)

![Kết quả tìm chuyến Desktop](anh-chuc-nang/10-ket-qua-tim-chuyen-desktop.png)

![Bản đồ lộ trình Leaflet trên tab Điểm dừng](anh-chuc-nang/11-ban-do-lo-trinh-tim-chuyen.png)

![Chi tiết hành trình](anh-chuc-nang/06-chi-tiet-hanh-trinh.png)

![Danh sách điểm dừng của hành trình](anh-chuc-nang/07-diem-dung-hanh-trinh.png)

### Tra cứu nhà xe công khai (`/carriers`)
![Tra cứu nhà xe công khai](anh-chuc-nang/08-tra-cuu-nha-xe.png)

---

## Ghi chú tư liệu bổ sung

- Bộ sơ đồ kiến trúc, use case, ERD, sequence, state và deployment (`so-do/01..12.svg/.png`) cùng 46 ảnh màn hình nghiệp vụ (`man-hinh/01..46.png`, bao gồm Dashboard, Tài khoản, Phân quyền, Danh mục cây/bản đồ, Nhà xe, Xe, Tài xế, Tuyến, Chuyến, Đơn đặt chỗ, Thu/Hoàn, Tài xế, Báo cáo, Nhật ký API và Swagger) nằm trong [Tu_lieu_VietRoute_Nhom_10.zip](bao-cao/Tu_lieu_VietRoute_Nhom_10.zip).
- Sau khi hoàn tất lượt deploy bản `e034880` lên Render Singapore và chụp bổ sung ảnh các màn hình đăng nhập (`rememberMe`, bản đồ lộ trình `/journeys`, `/operations/routes`, `/operations/trips`, biểu đồ `/dashboard`, `/operations/reports`), có thể thay thế/bổ sung trực tiếp vào thư mục `anh-chuc-nang/`.
