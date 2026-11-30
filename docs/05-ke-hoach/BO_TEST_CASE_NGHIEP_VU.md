# Bộ Test Case Kiểm Thử Toàn Bộ Nghiệp Vụ VietRoute

Tài liệu tổng hợp bộ test case kiểm thử chức năng, phân quyền, toàn vẹn dữ liệu và giao diện cho **toàn bộ 7 phân hệ nghiệp vụ** của hệ thống VietRoute. Dùng làm căn cứ nghiệm thu đồ án, đối soát trước khi bảo vệ và bổ sung cho [bộ test case đợt DAILY01/BOOKINGCONTACT01](TEST_CASE_TAI_KHOAN_TONG_QUAN_LICH_CHUYEN.md).

> **Quy ước môi trường kiểm thử:**
> - Các ca **đọc công khai / kiểm giao diện không ghi dữ liệu** có thể đối chiếu trên [VietRoute Production (Render Singapore)](https://vietroute-web-sg.onrender.com/journeys?lang=vi).
> - Các ca **tạo/sửa/xác nhận/hủy/thu–hoàn/đổi quyền** bắt buộc chạy trên **PostgreSQL test/demo riêng** (không ghi dữ liệu thử lên production).
> - Quy ước kết quả: đối chiếu đúng HTTP status (`200`, `401`, `403`, `404`, `409`), thông báo lỗi theo locale `vi`/`en`, và dữ liệu thực tế trong DB/lịch sử giao dịch.

---

## Tổng hợp quy mô bộ Test Case

| STT | Phân hệ | Mã nhóm | Số lượng ca | Trọng tâm kiểm thử |
|---:|---|---|---:|---|
| 1 | Xác thực, Tài khoản & Phân quyền | `TC-AUTH` | 10 | Đăng nhập, `rememberMe`, khóa sai, đổi mật khẩu, RBAC, scope nhà xe |
| 2 | Danh mục chung, Cây hành chính & Bản đồ | `TC-CAT` | 6 | Tab nhóm, cây tỉnh/xã tải theo cha, tìm recursive, ghim tọa độ Leaflet |
| 3 | Nhà xe, Phương tiện & Tài xế | `TC-CAR` | 6 | Tra cứu công khai, CRUD nhà xe/xe/tài xế, kiểm trùng & phạm vi |
| 4 | Mẫu tuyến, Chuyến, Bản đồ lộ trình & Lịch lặp | `TC-TRP` | 9 | Offset giờ/giá, bản đồ lộ trình, `DRAFT`→`OPEN`, xung đột lịch, lịch 7 ngày |
| 5 | Tìm chuyến, Đặt chỗ, Thu/Hoàn & Liên hệ tài xế | `TC-BKG` | 12 | Tự tải 31 ngày, bản đồ `/journeys`, giữ chỗ theo chặng, `PAYMENT`/`REFUND`, `409` |
| 6 | Tài xế thực hiện tiến độ chuyến | `TC-DRV` | 5 | Danh sách chuyến giao, hành khách đón/trả, `START`→`ARRIVE`→`DEPART`→`COMPLETE` |
| 7 | Dashboard, Biểu đồ, Báo cáo, Swagger & Nhật ký | `TC-RPT` | 6 | Dashboard 4 vai trò, biểu đồ phân bố, đối soát tiền ròng, `/docs`, journal, mobile 390px |
| **Tổng** | **Toàn bộ hệ thống** | — | **54** | **Bao phủ 100% luồng nghiệp vụ & phân quyền chính** |

---

## 1. Xác thực, Tài khoản & Phân quyền (`TC-AUTH`)

| Mã TC | Tên ca kiểm thử | Điều kiện tiên quyết | Các bước thực hiện | Kết quả mong đợi |
|---|---|---|---|---|
| `TC-AUTH-01` | Đăng nhập thành công bằng username/password | Tài khoản active (`admin`, `operator01`, `driver01`, `custom01`) | 1. Mở `/login`<br>2. Nhập username & password đúng<br>3. Bấm **Đăng nhập** | Đăng nhập thành công, set JWT cookie HttpOnly, chuyển đúng trang theo vai trò (`Dashboard` / `Tìm chuyến`). |
| `TC-AUTH-02` | Tùy chọn **Ghi nhớ đăng nhập** (`rememberMe`) | Trên `/login` | 1. Nhập thông tin hợp lệ<br>2. Tick **Ghi nhớ đăng nhập**<br>3. Đăng nhập và kiểm tra cookie/phiên | `UserRequest.rememberMe = true`, `AuthCookies` & `JwtService` cấp cookie/token thời hạn kéo dài; bỏ tick dùng phiên ngắn hạn chuẩn. |
| `TC-AUTH-03` | Từ chối đăng nhập bằng email | Tài khoản có email liên hệ hợp lệ | 1. Mở `/login`<br>2. Nhập email vào ô username và mật khẩu đúng | Hệ thống từ chối đăng nhập (`401`), không fallback tra tài khoản theo email. |
| `TC-AUTH-04` | Khóa tài khoản khi nhập sai mật khẩu 5 lần | Tài khoản active trên DB test | 1. Nhập sai mật khẩu liên tiếp 5 lần<br>2. Lần thứ 6 nhập mật khẩu đúng | Sau 5 lần sai, tài khoản bị khóa 15 phút (`AccountChallenge`), lần 6 vẫn từ chối cho đến khi hết hạn khóa hoặc quản trị mở khóa. |
| `TC-AUTH-05` | Tạo tài khoản quản trị & bắt buộc đổi mật khẩu | Đăng nhập `admin` có grant `/operations/accounts` | 1. Tạo tài khoản mới (email tùy chọn, không bắt xác minh)<br>2. Đăng nhập bằng mật khẩu tạm<br>3. Đổi sang mật khẩu mới | Không yêu cầu xác minh email; đăng nhập lần đầu yêu cầu đổi mật khẩu, đổi xong mới mở được chức năng được cấp. |
| `TC-AUTH-06` | Nút Đăng nhập & điều hướng trên giao diện Mobile | Viewport `390x844`, chưa đăng nhập | 1. Mở `/` và `/journeys` trên màn hình 390 px<br>2. Kiểm tra thanh điều hướng dưới cùng và Menu | Nút **Đăng nhập** hiển thị rõ chữ + icon, chiều cao gọn, không tràn hoặc che nội dung; bấm vào chuyển đúng `/login`. |
| `TC-AUTH-07` | Kiểm soát quyền Endpoint (Menu vs URL trực tiếp) | `operator01` không có grant `/docs` và `/operations/accounts` | 1. Đăng nhập `operator01`<br>2. Gõ trực tiếp `/docs` và `/operations/accounts` trên thanh địa chỉ | `EndpointAccess` chặn truy cập, trả về `403 Forbidden`, không chỉ ẩn link trên menu. |
| `TC-AUTH-08` | Phân tách phạm vi dữ liệu (Scope nhà xe) | `operator01` (Thiên Hành) và `operator02` (An Phúc) | 1. `operator01` mở `/operations/trips` và `/operations/bookings`<br>2. Thử gọi API xem/sửa ID chuyến/đơn của An Phúc | Danh sách chỉ hiện dữ liệu Thiên Hành; truy cập ID thuộc An Phúc bị từ chối (`404`/`403`) từ tầng SQL/Repo. |
| `TC-AUTH-09` | Gán Role → Function → Menu/API đúng chuẩn | Đăng nhập `admin` mở `/operations/access` | 1. Chọn một Role và gán/bỏ một Function<br>2. Kiểm tra danh sách endpoint tại `/operations/access/resources`<br>3. Đăng nhập lại bằng tài khoản thuộc Role đó | Nhãn mã hiển thị rõ ràng; quyền mới hoặc bị thu hồi có hiệu lực ngay ở request tiếp theo, endpoint chưa gán mặc định bị chặn. |
| `TC-AUTH-10` | Đăng xuất và vô hiệu hóa phiên | Đã đăng nhập một tài khoản bất kỳ | 1. Mở menu tài khoản, bấm **Đăng xuất**<br>2. Bấm Back hoặc truy cập lại `/dashboard` | Cookie phiên bị xóa; truy cập lại trang yêu cầu quyền bị chuyển về `/login` (`401`). |

---

## 2. Danh mục chung, Cây hành chính & Bản đồ tọa độ (`TC-CAT`)

| Mã TC | Tên ca kiểm thử | Điều kiện tiên quyết | Các bước thực hiện | Kết quả mong đợi |
|---|---|---|---|---|
| `TC-CAT-01` | Chuyển tab danh mục dùng chung | Đăng nhập quyền quản trị `/operations/categories` | 1. Lần lượt chọn các tab: Loại xe, Nguồn đặt chỗ, Địa điểm, Tỉnh/thành & Xã/phường | Mỗi tab tải đúng dữ liệu theo `ref_type`, giữ giao diện bảng và thanh công cụ đồng nhất. |
| `TC-CAT-02` | Cây hành chính tải con trực tiếp theo cha | Tab Tỉnh/thành & Xã/phường | 1. Quan sát danh sách ban đầu (34 tỉnh/thành, không phân trang)<br>2. Bấm mũi tên mở một tỉnh (vd: Hà Nội) | Chỉ tải và xổ danh sách xã/phường thuộc tỉnh đó ngay bên dưới; thu gọn hoạt động mượt. |
| `TC-CAT-03` | Tìm kiếm cây hành chính không dấu & theo mã | Tab Tỉnh/thành & Xã/phường | 1. Nhập `26824` hoặc tên không dấu rồi bấm Tìm<br>2. Bấm Bỏ tìm kiếm | Truy vấn recursive trả đúng Phường Thủ Đức kèm tỉnh cha, tự mở cây và tô nổi kết quả; bỏ tìm kiếm trả về 34 nút gốc. |
| `TC-CAT-04` | Thêm địa điểm & chọn tọa độ trên bản đồ Leaflet | Tab Địa điểm | 1. Mở tỉnh → xã/phường, bấm `+` thêm địa điểm<br>2. Bấm **Chọn trên bản đồ**, tìm `Bến xe Gia Lâm, Hà Nội`<br>3. Chọn kết quả hoặc kéo ghim rồi lưu | Bản đồ phóng đúng vị trí, tự điền kinh độ/vĩ độ; lưu thành công địa điểm thuộc đúng xã/phường cha. |
| `TC-CAT-05` | Ghim tay tọa độ khi tra cứu địa chỉ lỗi/mất mạng | Modal chọn bản đồ đang mở | 1. Nhập truy vấn khi ngắt mạng tìm kiếm Photon<br>2. Bấm trực tiếp lên bản đồ để đặt ghim | Hiển thị thông báo không tra cứu được địa chỉ nhưng vẫn giữ bản nháp modal và cho phép ghim tọa độ thủ công để lưu. |
| `TC-CAT-06` | Ngừng sử dụng danh mục đã phát sinh dữ liệu | Một loại xe/địa điểm đang được tuyến sử dụng | 1. Bấm nút ngừng sử dụng (thùng rác màu đỏ)<br>2. Xác nhận | Mục chuyển trạng thái ngừng sử dụng (không chọn mới được), dữ liệu lịch sử của tuyến/chuyến cũ vẫn được bảo toàn. |

---

## 3. Nhà xe, Phương tiện & Tài xế (`TC-CAR`)

| Mã TC | Tên ca kiểm thử | Điều kiện tiên quyết | Các bước thực hiện | Kết quả mong đợi |
|---|---|---|---|---|
| `TC-CAR-01` | Tra cứu nhà xe công khai | Chưa đăng nhập | 1. Mở `/carriers`<br>2. Tìm theo tên/mã/SĐT (vd: `Duy Long`) và bấm **Xem chi tiết** | Hiển thị danh sách nhà xe đang hoạt động, số điện thoại liên hệ và mô tả công khai; không lộ dữ liệu nội bộ. |
| `TC-CAR-02` | Tạo mới & cập nhật nhà xe | Quyền quản trị `/operations/carriers` | 1. Bấm **Thêm mới**, nhập mã, tên, SĐT, mô tả<br>2. Lưu và sửa lại mô tả | Lưu thành công, mã nhà xe không trùng; nút Lưu khóa tạm khi đang gửi, lỗi validation hiện đúng trường. |
| `TC-CAR-03` | Thêm xe & kiểm soát trùng biển số | Quyền `/operations/vehicles`, đã có nhà xe & loại xe | 1. Chọn nhà xe, nhập mã xe, biển số, loại xe, sức chứa thực tế<br>2. Thử nhập biển số trùng với xe đã có | Xe hợp lệ lưu thành công; biển số trùng hoặc sức chứa âm/bằng 0 bị từ chối với thông báo lỗi rõ ràng. |
| `TC-CAR-04` | Tạo hồ sơ tài xế & gắn tài khoản đăng nhập | Quyền `/operations/drivers` và `/operations/accounts` | 1. Tạo hồ sơ tài xế (mã, tên, SĐT)<br>2. Gắn với tài khoản user có role `DRIVER` và scope nhà xe | Tài xế đăng nhập được vào `/driver/trips` và chỉ thấy các chuyến được phân công cho hồ sơ của mình. |
| `TC-CAR-05` | Tài xế chưa gắn account hoặc sai scope | Hồ sơ tài xế chưa liên kết user hoặc chưa gán scope | 1. Đăng nhập tài khoản chưa gắn đúng hồ sơ/scope<br>2. Mở `/driver/trips` | Không thấy chuyến của tài xế khác; hệ thống báo trống hoặc từ chối truy cập theo đúng phân quyền. |
| `TC-CAR-06` | Cô lập tài nguyên giữa hai nhà xe | `operator01` (Thiên Hành) | 1. Mở `/operations/vehicles` và `/operations/drivers` | Chỉ xem và thao tác được xe/tài xế thuộc Thiên Hành; không chọn được xe của An Phúc để gán vào chuyến Thiên Hành. |

---

## 4. Mẫu tuyến, Chuyến, Bản đồ lộ trình & Lịch hằng ngày (`TC-TRP`)

| Mã TC | Tên ca kiểm thử | Điều kiện tiên quyết | Các bước thực hiện | Kết quả mong đợi |
|---|---|---|---|---|
| `TC-TRP-01` | Tạo mẫu tuyến một chiều & danh sách điểm dừng | Quyền `/operations/routes` | 1. Tạo tuyến mới (mã, tên, mô tả)<br>2. Thêm 3 điểm dừng A → B → C với thứ tự, offset phút đến/rời, giá cộng dồn (`0`, `100.000`, `220.000`) và cờ đón/trả | Lưu thành công; giá chặng A→C tự tính là `220.000 đ`, B→C là `120.000 đ`; kiểm tra offset điểm sau không nhỏ hơn điểm trước. |
| `TC-TRP-02` | Xem **Bản đồ lộ trình** trên màn Mẫu tuyến | Tuyến đã có các điểm dừng có tọa độ | 1. Mở chi tiết/bản đồ lộ trình tại `/operations/routes` | Bản đồ Leaflet vẽ đúng thứ tự các điểm dừng A → B → C, hiển thị popup tên điểm và mốc thời gian tương đối. |
| `TC-TRP-03` | Tạo chuyến nháp (`DRAFT`) & snapshot | Quyền `/operations/trips`, có tuyến, xe, tài xế hợp lệ | 1. Chọn nhà xe, tuyến, ngày/giờ khởi hành (giờ VN), xe, tài xế<br>2. Lưu ở trạng thái `DRAFT`<br>3. Sửa lại mẫu tuyến gốc rồi mở chi tiết chuyến vừa tạo | Chuyến tạo snapshot riêng cho các điểm, giờ, giá, xe, tài xế; sửa mẫu tuyến gốc không làm sai lệch snapshot chuyến đã tạo. |
| `TC-TRP-04` | Xem **Bản đồ lộ trình** trên màn Điều hành chuyến | Chuyến đã có snapshot điểm dừng | 1. Mở chi tiết chuyến tại `/operations/trips` | Bản đồ Leaflet hiển thị đầy đủ lộ trình, các điểm đón/trả và thông tin chuyến khớp snapshot. |
| `TC-TRP-05` | Chống trùng lịch xe hoặc tài xế | Đã có chuyến `OPEN` khung 08:00–12:00 dùng xe X, tài xế Y | 1. Tạo chuyến mới khung 09:00–13:00 cùng xe X hoặc cùng tài xế Y | Hệ thống từ chối lưu/mở bán và báo xung đột lịch xe/tài xế. |
| `TC-TRP-06` | Mở bán chuyến (`DRAFT` → `OPEN`) | Chuyến `DRAFT` đủ xe, tài xế, giờ tương lai | 1. Bấm **Mở bán** trên chuyến `DRAFT`<br>2. Tìm chuyến trên `/journeys` | Chuyến chuyển `OPEN`, sinh `trip_segments` đủ sức chứa và bắt đầu xuất hiện trong kết quả tìm kiếm công khai. |
| `TC-TRP-07` | Bật lịch chạy hằng ngày & chống lịch chồng | Chuyến nguồn `OPEN` | 1. Bấm **Bật lịch chạy hằng ngày**<br>2. Thử bật thêm lịch khác trùng xe/tài xế cùng khung giờ | Sinh các chuyến hằng ngày độc lập theo cửa sổ ngày; lịch trùng xe/tài xế bị từ chối báo xung đột. |
| `TC-TRP-08` | Hủy một chuyến con & tắt lịch nguồn | Tuyến đang bật lịch hằng ngày | 1. Hủy một chuyến con ngày X<br>2. Tắt lịch nguồn<br>3. Tìm lại ngày X và ngày tương lai mới | Chuyến ngày X đã hủy không xuất hiện lại; tắt lịch không sinh thêm ngày mới nhưng giữ nguyên các chuyến đã công bố trước đó. |
| `TC-TRP-09` | Sửa phân công xe/tài xế trên chuyến `OPEN` | Chuyến `OPEN` chưa hoàn tất | 1. Cập nhật xe hoặc tài xế thay thế hợp lệ trên chi tiết chuyến | Lưu thành công nếu xe/tài xế mới không trùng lịch và đủ chỗ cho các đơn đã `CONFIRMED`. |

---

## 5. Tìm chuyến công khai, Đặt chỗ, Thu/Hoàn & Liên hệ tài xế (`TC-BKG`)

| Mã TC | Tên ca kiểm thử | Điều kiện tiên quyết | Các bước thực hiện | Kết quả mong đợi |
|---|---|---|---|---|
| `TC-BKG-01` | Tự tải danh sách 31 ngày & nút Hướng dẫn mobile | Chưa đăng nhập hoặc đã đăng nhập | 1. Mở `/journeys` trên desktop và mobile `390px`<br>2. Không chọn tuyến/ngày, chuyển trang | Danh sách tự tải các chặng còn nhận đặt trong 31 ngày; phân trang giữ bộ lọc; mobile hiển thị đầy đủ nút **Hướng dẫn sử dụng**. |
| `TC-BKG-02` | Lọc chuyến theo tuyến, xã/phường, địa điểm, giờ & nhà xe | Dữ liệu mẫu 7 nhà xe | 1. Chọn Hà Nội → Hải Phòng, ngày mai, khung `09:00–10:00`, nhà xe Duy Long<br>2. Đổi khung `10:00–11:00` hoặc đảo chiều | Khung `09:00–10:00` trả lượt Duy Long `09:30`; khung `10:00–11:00` trả rỗng; đảo chiều Hải Phòng → Hà Nội trả lượt `05:00`, `12:00`. |
| `TC-BKG-03` | Xem **Bản đồ lộ trình** trên `/journeys` | Kết quả tìm chuyến hiển thị | 1. Bấm xem chi tiết/bản đồ của một chặng trên `/journeys` | Mở bản đồ Leaflet hiển thị lộ trình tuyến, đánh dấu điểm đón và điểm trả cùng thông tin giá/chỗ còn. |
| `TC-BKG-04` | Khách đặt chỗ `WEB PENDING` & giới hạn 1 đơn active | Đăng nhập `custom01` (không còn đơn WEB `PENDING`/`CONFIRMED`) | 1. Mở báo giá (quote), kiểm tổng tiền, nhập tên/SĐT, bấm đặt 2 chỗ<br>2. Thử đặt thêm một đơn WEB thứ 2 | Đơn 1 tạo thành công trạng thái `PENDING` (chưa trừ chỗ trên `trip_segments`); đơn thứ 2 bị chặn theo quy tắc mỗi khách tối đa 1 đơn WEB active. |
| `TC-BKG-05` | Điều hành xác nhận đơn (`CONFIRMED`) & giữ chỗ theo chặng | Đơn `PENDING` trên chặng A→B của chuyến A→B→C (còn 10 chỗ) | 1. Đăng nhập điều hành đúng scope<br>2. Bấm **Xác nhận** đơn 2 chỗ | Đơn chuyển `CONFIRMED`; đoạn A→B giảm còn 8 chỗ, đoạn B→C vẫn giữ 10 chỗ (khách khác vẫn đặt được B→C). |
| `TC-BKG-06` | Điều hành từ chối đơn (`REJECTED`) & tạo đơn `PHONE` | Điều hành đúng scope | 1. Từ chối một đơn `PENDING` kèm lý do<br>2. Bấm **Thêm mới** tạo đơn nguồn `PHONE` | Đơn bị từ chối chuyển `REJECTED`, không trừ chỗ; đơn `PHONE` tạo thành công và cần xác nhận theo quy trình. |
| `TC-BKG-07` | Ghi nhận thu tiền (`PAYMENT`) nhiều đợt | Đơn `CONFIRMED` tổng giá trị `300.000 đ` | 1. Ghi thu đợt 1 `100.000 đ`<br>2. Ghi thu đợt 2 `200.000 đ`<br>3. Thử ghi thêm `50.000 đ` | Sau đợt 2, `Đã thu = 300.000 đ`, lịch sử có 2 sự kiện `PAYMENT`; đợt 3 bị chặn vì vượt tổng giá trị đơn. |
| `TC-BKG-08` | Hủy đơn & hoàn chỗ | Đơn `CONFIRMED` 2 chỗ chưa tới điểm rời | 1. Khách hoặc điều hành bấm **Hủy**, nhập lý do<br>2. Kiểm tra tồn chỗ chuyến | Đơn chuyển `CANCELLED`, 2 chỗ được hoàn trả lại cho đúng các đoạn của chuyến. |
| `TC-BKG-09` | Ghi nhận hoàn tiền (`REFUND`) | Đơn đã hủy có `Đã thu = 300.000 đ` | 1. Ghi hoàn `200.000 đ`<br>2. Thử ghi hoàn thêm `150.000 đ` | Lần 1 thành công (`Đã hoàn = 200.000 đ`, còn cần hoàn `100.000 đ`); lần 2 bị chặn vì tổng hoàn không được vượt tổng đã thu. |
| `TC-BKG-10` | Hiển thị **Liên hệ tài xế** cho chủ đơn | Đơn `CONFIRMED` trên chuyến `OPEN`/`IN_PROGRESS` | 1. Chủ đơn mở chi tiết tại `/my-bookings`<br>2. Kiểm tra khi đơn còn `PENDING` hoặc đã `COMPLETED` | Khi `CONFIRMED` & chuyến `OPEN`/`IN_PROGRESS`: hiện tên, SĐT tài xế, biển số và nút `tel:`; `PENDING`/`CANCELLED`/`COMPLETED` không trả liên hệ tài xế. |
| `TC-BKG-11` | Bảo mật liên hệ tài xế (ngoài chủ đơn & danh sách công khai) | Đơn `CONFIRMED` của `custom01` | 1. Khách khác gọi API chi tiết đơn đó<br>2. Kiểm tra API danh sách đơn và `/journeys` | Khách khác nhận `404`; danh sách và tìm kiếm công khai không trả trường liên hệ tài xế. |
| `TC-BKG-12` | Chống xung đột đồng thời (`409 Conflict` & khóa giữ chỗ) | 2 điều hành cùng mở một đơn `PENDING`, hoặc nhiều khách đặt cùng lúc chỗ cuối cùng | 1. Điều hành A xác nhận đơn; điều hành B giữ form cũ bấm Từ chối<br>2. Chạy 2 request xác nhận tranh chỗ cuối cùng | Điều hành B nhận `409` yêu cầu tải lại; chỉ một request giữ được chỗ cuối, request còn lại rollback sạch không âm chỗ. |

---

## 6. Tài xế thực hiện tiến độ chuyến (`TC-DRV`)

| Mã TC | Tên ca kiểm thử | Điều kiện tiên quyết | Các bước thực hiện | Kết quả mong đợi |
|---|---|---|---|---|
| `TC-DRV-01` | Xem danh sách chuyến được phân công | Đăng nhập `driver01` | 1. Mở `/driver/trips`<br>2. Lọc theo ngày và trạng thái | Chỉ hiển thị các chuyến phân công cho `driver01`; không thấy chuyến của tài xế khác. |
| `TC-DRV-02` | Xem danh sách hành khách đón/trả | Chuyến có đơn `CONFIRMED` và `PENDING` | 1. Mở chi tiết chuyến tại `/driver/trips`<br>2. Kiểm tra danh sách hành khách tại từng điểm | Hiển thị đúng khách cần đón/trả và thông tin liên hệ theo quyền được cấp. |
| `TC-DRV-03` | Thực hiện tuần tự tiến độ `START` → `COMPLETE` | Chuyến `OPEN` đến cửa sổ giờ xuất phát (trong vòng 30 phút) | 1. Bấm **Xuất phát (`START`)**<br>2. Tại từng điểm: bấm **Đến điểm (`ARRIVE`)** → **Rời điểm (`DEPART`)**<br>3. Điểm cuối: bấm **Đến điểm** → **Hoàn thành (`COMPLETE`)** | Chuyến chuyển `OPEN` → `IN_PROGRESS` → `COMPLETED`; mốc `ARRIVE` điểm trả hoàn tất các đơn `CONFIRMED` phù hợp; lịch sử ghi nhận đủ mốc server. |
| `TC-DRV-04` | Chặn thao tác sai thứ tự hoặc quá sớm | Chuyến `OPEN` còn cách giờ chạy hơn 30 phút | 1. Thử bấm `START` quá sớm hoặc gọi trực tiếp API `COMPLETE` khi chưa `START` | Server từ chối chuyển trạng thái, trả thông báo lỗi nghiệp vụ rõ ràng, không nhảy cóc trạng thái. |
| `TC-DRV-05` | Ảnh hưởng của mốc rời điểm tới tìm chuyến công khai | Chuyến 3 điểm A → B → C đang `IN_PROGRESS` | 1. Tài xế xác nhận `DEPART` tại điểm A<br>2. Khách mở `/journeys` tìm chặng A → C và B → C | Chặng A → C không còn nhận đặt (đã rời điểm đón A); chặng B → C vẫn nhận đặt nếu chưa rời điểm B và còn chỗ. |

---

## 7. Dashboard, Biểu đồ, Báo cáo, Swagger & Nhật ký API (`TC-RPT`)

| Mã TC | Tên ca kiểm thử | Điều kiện tiên quyết | Các bước thực hiện | Kết quả mong đợi |
|---|---|---|---|---|
| `TC-RPT-01` | Dashboard & **Biểu đồ phân bố** theo 4 vai trò | Lần lượt `admin`, `operator01`, `driver01`, `custom01` | 1. Đăng nhập từng tài khoản, mở `/dashboard` (tiếng Việt & tiếng Anh) | Thẻ số liệu, lối tắt và biểu đồ phân bố hiển thị đúng dữ liệu theo vai trò/scope; không lỗi console JS. |
| `TC-RPT-02` | Báo cáo doanh thu, **Biểu đồ** & đối soát tiền ròng | Tài khoản có quyền `/operations/reports` | 1. Chọn khoảng ngày (theo giờ VN) và nhà xe, bấm **Xem báo cáo**<br>2. Đối chiếu `Tổng giá trị`, `Đã thu`, `Đã hoàn`, `Tiền ròng`, `Lượt chỗ` | `Tiền ròng = Đã thu - Đã hoàn`; biểu đồ phân bố khớp số liệu bảng; đổi bộ lọc chưa bấm Xem không tự ghi đè số cũ. |
| `TC-RPT-03` | Tài liệu API Swagger `/docs` | `admin` (có grant) và `operator01` (không có grant) | 1. `admin` mở `/docs`, kiểm tra các nhóm API & schema<br>2. `operator01` mở `/docs` | `admin` xem đầy đủ mô tả endpoint và `@Schema`; `operator01` nhận `403`. |
| `TC-RPT-04` | Nhật ký API (`/operations/api-journal`) & che dữ liệu nhạy cảm | Tài khoản có quyền `/operations/api-journal` | 1. Lọc theo endpoint/status/traceId<br>2. Mở chi tiết một bản ghi đăng nhập/API<br>3. Bấm **Copy cURL / Postman** | Hiển thị `traceId`, status, thời gian xử lý, `request_user_id` đã xác minh; không lộ password/cookie/JWT thật, export cURL/Postman dùng placeholder an toàn. |
| `TC-RPT-05` | Chi tiết lỗi validation (`ApiExceptionMapper`) | Gửi form/API thiếu trường bắt buộc hoặc sai định dạng | 1. Gửi request sai định dạng (vd: SĐT/email/số chỗ âm) | Trả mã lỗi HTTP chuẩn, có `traceId`, `messageKey` và danh sách lỗi chi tiết theo từng trường đúng ngôn ngữ `vi`/`en`. |
| `TC-RPT-06` | Giao diện Responsive `390px` & điều hướng bàn phím | Kiểm tra trên Desktop (`1280px`) và Mobile (`390px`) | 1. Mở các trang chính (`/`, `/journeys`, `/dashboard`, `/admin`, `/operations/bookings`) ở `390px`<br>2. Dùng `Tab` qua các nút và `Esc` đóng modal | Không cuộn ngang toàn trang; nút trong modal thẳng một hàng căn phải; focus vòng sáng rõ ràng; `Esc` đóng đúng modal. |

---

## Tài liệu liên quan

- [Hướng dẫn sử dụng VietRoute từ A–Z](../01-bat-dau/HUONG_DAN_SU_DUNG.md)
- [Bộ ảnh chức năng minh họa](ANH_CHUC_NANG.md)
- [Kịch bản demo và hỏi–đáp bảo vệ](DEMO_VA_HOI_DAP.md)
- [Trạng thái nghiệm thu hệ thống](TIEN_DO_VA_KE_HOACH_NHOM.md)
