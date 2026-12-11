# Kịch bản thuyết trình Công nghệ Oracle VietRoute

Dùng cùng [báo cáo Word](Bao_cao_Oracle_VietRoute.docx) và [PowerPoint 22 slide](Thuyet_trinh_Oracle_VietRoute.pptx). Bản này ghi lời nói và nguồn theo đúng thứ tự slide; xem Chương 10 và Phụ lục C của Word để biết phần Oracle còn cần chạy bằng chứng. Ảnh giao diện tái sử dụng từ tư liệu source, không gán thành kết quả chạy Oracle mới.

## Slide 1 Cơ sở dữ liệu Oracle cho VietRoute

Công nghệ Oracle · Nhóm 10
Quản lý nhà xe và đặt chỗ xe khách

**Lời trình bày:** Mở đầu giới thiệu đề tài mở số 30. Điền thông tin giảng viên, lớp và sinh viên theo bìa Word. Đây là đề tài dùng source VietRoute, trọng tâm là mô hình dữ liệu và quản trị Oracle.

## Slide 2 Bài toán và các tác nhân

- Khách tìm chuyến và đặt chỗ theo chặng
- Điều hành quản lý tài nguyên, chuyến và đơn
- Tài xế xác nhận mốc đến và rời điểm
- Quản trị web và DBA có phạm vi riêng

**Lời trình bày:** Không đồng nhất quản trị web với SYSDBA. Ảnh minh họa lấy từ Tu_lieu_VietRoute_Nhom_10.zip, không là ảnh chạy Oracle mới.

## Slide 3 Nội dung chấm điểm của đề thi

- 0,5 điểm  Thực thể và quan hệ
- 2,5 điểm  Schema, ràng buộc và dữ liệu
- 1 điểm  Ít nhất 10 truy vấn SQL
- 5 điểm  Quản trị cơ sở dữ liệu Oracle
- 1 điểm  Ứng dụng web kết nối Oracle

**Lời trình bày:** Nguồn: PDF Đề Thi Oracle UTC 2026, trang 2–3. Nhấn mạnh quản trị Oracle chiếm một nửa điểm, cần demo/log riêng.

## Slide 4 Kiến trúc ứng dụng

- Spring MVC và Thymeleaf
- JWT, CSRF và quyền đọc từ DB
- Service điều phối transaction
- Repository kiểm scope và khóa dữ liệu

**Lời trình bày:** Source: RootConfig, WebConfig, SecurityConfig, EndpointAccess. JPA dùng CRUD và native query; batch JDBC cùng transaction. Ảnh kiến trúc là tư liệu source.

## Slide 5 Mô hình 22 bảng

- 8 bảng auth và quyền
- 1 catalog, 3 carrier
- 6 trip, 2 booking
- 1 journal, 1 migration history

**Lời trình bày:** Bộ migration src/main/resources/db/migration/oracle và DatabaseInitializer. Phụ lục Word có 340 cột với kiểu Oracle, PK/FK/nullability và ý nghĩa.

## Slide 6 Đặt chỗ theo từng đoạn

- PENDING chưa giữ chỗ
- CONFIRMED tăng chỗ ở mọi đoạn đi qua
- Chỗ còn của chặng lấy MIN
- Hủy hợp lệ trả chỗ trong transaction

**Lời trình bày:** Source BookingService, TripSegmentRepo. Ví dụ A–B–C capacity16: đơn A–B chỉ ảnh hưởng A–B; đơn A–C ảnh hưởng hai đoạn. SUM chỗ là sai.

## Slide 7 PDB user và tablespace mới

- CDB$ROOT quản trị container
- PDB_VIETROUTE chứa schema bài học
- VIETROUTE_TBS là tablespace mới
- VIETROUTE_APP sở hữu object và JDBC

```text
ALTER SESSION SET CONTAINER = PDB_VIETROUTE;
CREATE SMALLFILE TABLESPACE VIETROUTE_TBS
  DATAFILE '<PDB_DIR>/vr01.dbf' SIZE 100M;
CREATE USER VIETROUTE_APP ...;
```

**Lời trình bày:** Đáp ứng rubric user/tablespace mới. Chọn SMALLFILE để demo thêm datafile. SQL trên slide rút gọn; lệnh đầy đủ có trong báo cáo.

## Slide 8 Migration và kiểm dữ liệu

- 8 bước manifest riêng cho Oracle
- History và checksum do initializer quản lý
- Kiểm PK FK CHECK và object VALID
- COUNT thật từng bảng để xét ≥ 5 bản ghi

```text
SELECT table_name, tablespace_name
  FROM user_tables ORDER BY table_name;
SELECT object_name, object_type
  FROM user_objects WHERE status <> 'VALID';
```

**Lời trình bày:** Không dùng số bước PostgreSQL để đánh giá Oracle history. NUM_ROWS có thể cũ. Bảng challenge có thể rỗng, chưa tự đáp ứng 5 dòng; cần fixture hoặc thống nhất giảng viên.

## Slide 9 Truy vấn SQL và cách đối soát

- SELECT và JOIN theo khóa
- GROUP BY HAVING và subquery
- ROW_NUMBER và CONNECT BY
- JSON_VALUE và phân trang OFFSET/FETCH

```text
SELECT trip_id,
       MIN(capacity-reserved_seats) AS available
  FROM trip_segments
 WHERE trip_id = :id
   AND segment_order >= :pickup
   AND segment_order < :dropoff
 GROUP BY trip_id;
```

**Lời trình bày:** Chương4 có 15 câu, mục đích và cách đọc. Giá trị bind trong app, SQL*Plus có biến nhập. Oracle BOOLEAN dùng TRUE/FALSE.

## Slide 10 Instance và ba giai đoạn startup

- NOMOUNT  Tham số, SGA, process
- MOUNT  Đọc control file
- OPEN  Mở datafile và redo
- PDB phải được mở trước demo web

```text
SHUTDOWN IMMEDIATE
STARTUP NOMOUNT
ALTER DATABASE MOUNT;
ALTER DATABASE OPEN;
SHOW PDBS
```

**Lời trình bày:** Chỉ lab riêng, dừng web trước shutdown toàn CDB. NORMAL đợi session, TRANSACTIONAL đợi transaction, IMMEDIATE rollback dở, ABORT cần instance recovery.

## Slide 11 Read only và restricted session

- READ ONLY cho SELECT và chặn DML
- RESTRICTED giới hạn session mới
- Kiểm bằng user không có quyền bảo trì
- Kết thúc trả READ WRITE và tắt restricted

**Lời trình bày:** Session cũ không tự bị đuổi chỉ vì bật restricted. Kiểm bằng kết nối mới; chuẩn bị lệnh phục hồi trước buổi demo. Nguồn Oracle Administrator's Guide.

## Slide 12 Tablespace và datafile

- Quota user khác MAXSIZE của file
- SMALLFILE có thể thêm file
- AUTOEXTEND không thay dung lượng ổ đĩa
- MOVE DATAFILE cập nhật file và metadata

```text
ALTER DATABASE DATAFILE '<file>'
  AUTOEXTEND ON NEXT 10M MAXSIZE 500M;
ALTER DATABASE MOVE DATAFILE '<old>'
  TO '<new>';
```

**Lời trình bày:** Nguồn: https://docs.oracle.com/en/database/oracle/oracle-database/26/admin/managing-data-files-and-temp-files.html và managing-tablespaces.html. Không rename file qua Explorer riêng lẻ.

## Slide 13 Khôi phục datafile bằng RMAN

- Kiểm ARCHIVELOG và backup trước
- RESTORE lấy file từ backup
- RECOVER áp dụng redo
- ONLINE sau khi recover thành công

```text
RESTORE DATAFILE <FILE_ID>;
RECOVER DATAFILE <FILE_ID>;
SQL 'ALTER DATABASE DATAFILE <FILE_ID> ONLINE';
```

**Lời trình bày:** Nguồn https://docs.oracle.com/en/database/oracle/oracle-database/26/bradv/getting-started-rman.html. Chỉ lab có backup và archived logs đủ. NOARCHIVELOG không mặc định dùng cùng runbook; Data Pump không thay RMAN.

## Slide 14 User Oracle và tài khoản web

- VIETROUTE_APP  Kết nối và sở hữu schema
- VR_VIEWER  User thực hành chỉ đọc
- admin và custom01  Dòng trong auth_users
- ALTER USER không đổi mật khẩu web

**Lời trình bày:** User web xác thực BCrypt/JWT. Oracle role và role web là hai mô hình quyền khác nhau. Không dùng SYS/SYSTEM làm datasource.

## Slide 15 Đổi và reset mật khẩu database

- SQL*Plus PASSWORD tránh ghi mật khẩu rõ
- DBA chuyển đúng PDB rồi reset user
- Đồng bộ VIETROUTE_DB_PASSWORD
- Kết nối mới và restart pool để kiểm tra

```text
CONNECT / AS SYSDBA
ALTER SESSION SET CONTAINER = PDB_VIETROUTE;
PASSWORD VIETROUTE_APP
ALTER USER VIETROUTE_APP ACCOUNT UNLOCK;
```

**Lời trình bày:** Nguồn https://docs.oracle.com/en/database/oracle/oracle-database/26/dbseg/altering-user-accounts.html. Account expired khác locked. Reset SYS/SYSTEM tại root bằng quyền OSDBA thích hợp; không có quyền đó chỉ vì có source.

## Slide 16 Profile và quyền tối thiểu

- 5 lần sai và khóa 15 phút
- Password policy khác resource limit
- GRANT SELECT qua role chỉ đọc
- Không cấp DBA để tránh lỗi quyền

```text
CREATE PROFILE VR_PROFILE LIMIT
  FAILED_LOGIN_ATTEMPTS 5
  PASSWORD_LOCK_TIME 1/96
  PASSWORD_LIFE_TIME 60;
ALTER USER VR_VIEWER PROFILE VR_PROFILE;
```

**Lời trình bày:** 1/96 ngày =15 phút. Resource limits cần RESOURCE_LIMIT, password limits có cơ chế riêng. GRANT OPTION có phụ thuộc object, ADMIN OPTION khác khi revoke.

## Slide 17 Export và import schema

- DIRECTORY trỏ thư mục trên DB server
- expdp xuất schema và log
- impdp vào VR_RESTORE với REMAP_SCHEMA
- Đối chiếu object, count, FK và checksum

```text
expdp VIETROUTE_APP@//localhost:1521/PDB_VIETROUTE
  PARFILE=vietroute_export.par
impdp VR_RESTORE@//localhost:1521/PDB_VIETROUTE
  PARFILE=vietroute_import.par
```

**Lời trình bày:** Lệnh terminal đầy đủ dùng một dòng hoặc nối đúng shell, hỏi password. Nguồn https://docs.oracle.com/en/database/oracle/oracle-database/26/sutil/parameters-available-command-line-mode-import-oracle-data-pump.html. Không ghi credential trong parfile.

## Slide 18 Demo khách tìm và gửi yêu cầu

- Chọn ngày và cặp điểm còn nhận đặt
- Server tính giá và chỗ từ snapshot
- Tạo WEB PENDING có requestKey
- Ghi ID đơn và trip để đối chiếu DB

**Lời trình bày:** Ảnh giao diện tư liệu source, chưa là bằng chứng Oracle. Chạy Oracle lab thật cần cấu hình vendor/service và kiểm query trước sau.

## Slide 19 Demo điều hành xác nhận

- Scope đúng nhà xe
- Khóa trip booking segments
- State chỗ và event cùng transaction
- Thu hoàn ghi nhận riêng, chống lặp

**Lời trình bày:** Source BookingService. Kiểm CONFIRMED, reserved_seats tăng đúng đoạn và history xuất hiện. Không đủ chỗ hoặc lỗi history phải rollback; hủy chưa đồng nghĩa hoàn tiền.

## Slide 20 Tiến độ và báo cáo

- Tài xế chỉ xem assignment hiện hành
- START ARRIVE DEPART COMPLETE
- Giá trị đơn khác tiền đã thu
- Tiền ròng bằng thu trừ hoàn

**Lời trình bày:** ReportRepo gom dữ liệu theo ngày khởi hành Việt Nam và scope. DriverTripService xử lý tiến độ tuần tự. Ảnh là tư liệu source, không gán kết quả Oracle.

## Slide 21 Bằng chứng cần có trước bảo vệ

- Log môi trường, PDB, user và tablespace
- COUNT ≥ 5 từng bảng theo yêu cầu đề
- 15 câu SQL và kết quả
- Data Pump và recovery drill
- Luồng web Oracle với ID đối chiếu

**Lời trình bày:** OracleIntegrationTest tự skip nếu thiếu env; có file test không nghĩa đã chạy. Phiên soạn này không ghi vào DB. Phụ lục C Word ghi rõ phần chưa chạy.

## Slide 22 Kết quả và hướng hoàn thiện

- Mô hình dữ liệu gắn với nghiệp vụ thật của source
- Runbook quản trị Oracle đầy đủ để học và demo
- Báo cáo có từ điển 22 bảng và 30 câu vấn đáp
- Hoàn thiện ảnh và log Oracle thực tế trước khi nộp

**Lời trình bày:** Kết thúc nhấn vào giải thích và bằng chứng. Cần điền bìa và xác nhận đề mở với giảng viên. Không tuyên bố đã đạt ca Oracle chưa chạy.
