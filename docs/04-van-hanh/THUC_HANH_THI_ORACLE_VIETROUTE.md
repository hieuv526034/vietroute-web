# Hướng dẫn Thực hành & Ôn thi Oracle 26ai trên Chính Bài Web VietRoute

Tài liệu này tổng hợp toàn bộ kiến thức **3 buổi thực hành môn Hệ quản trị CSDL Oracle** (Quản lý Instance & Tablespace, Quản trị Người dùng/Quyền/Role, Clone/Tạo PDB & DML) nhưng áp dụng **trực tiếp trên bài web VietRoute**, mức độ vừa phải, lệnh ngắn gọn, có giải thích bản chất để bạn **tự dựng được từ đầu, chạy được web, làm được bài thi thực hành (INSERT/UPDATE/DELETE/QUERY/Phân quyền) và trả lời trôi chảy khi thầy hỏi vấn đáp**.

> **Lưu ý nhanh về công cụ:** Các lệnh SQL*Plus như `SHOW PDBS`, `SHOW CON_NAME`, `SHOW USER`, `CONNECT ...`, `DESC ...` không cần dấu `;`; riêng `CONNECT` không thêm `;`. `ALTER SESSION` là câu lệnh SQL, giống `SELECT`, `CREATE`, `GRANT`, `INSERT`, `UPDATE`, `DELETE`, `COMMIT`, `ROLLBACK`, nên phải kết thúc bằng `;` khi nhập tại SQL*Plus.

> **Trước khi chạy source:** Ở Oracle, tạo user bằng `CREATE USER` đồng thời thiết lập schema cùng tên. App **không tự tạo PDB, tablespace hoặc user/schema Oracle**. Quản trị phải làm Bước 1–2 trước; sau đó bật `VIETROUTE_DB_INIT_ENABLED=true` để app tạo history, bảng và các object theo migration trong schema đã chuẩn bị. Chỉ đổi `db.vendor=oracle` rồi bấm Run chưa đủ. `CREATE SCHEMA` của Oracle không tạo một namespace/user mới như PostgreSQL; xem [Oracle CREATE SCHEMA](https://docs.oracle.com/en/database/oracle/oracle-database/26/sqlrf/CREATE-SCHEMA.html).

---

> **Tên dùng thống nhất:** `PDB_VIETROUTE` là PDB; `VIETROUTE_TBS` là tablespace; `VIETROUTE_APP` là user/schema sở hữu bảng và dùng kết nối JDBC. `VR_ADMIN` là tài khoản riêng, không phải tên schema ứng dụng theo cấu hình này. Tạo `VIETROUTE_APP` là tạo user/schema mới, không đổi tên hoặc chuyển bảng từ `VR_ADMIN`. Nếu `VIETROUTE_TBS` đã có thì kiểm tra và dùng lại, bỏ qua lệnh tạo tablespace ở Bước 2.

🔴 **Ưu tiên ôn thi:** các tiêu đề đỏ đánh dấu phần lớn và mục trọng tâm: tạo user/tablespace, mật khẩu, khởi động, datafile, hai CMD kiểm quyền và xóa user/tablespace. Nếu trình xem Markdown không hỗ trợ màu HTML, tên mục và nội dung vẫn giữ nguyên.

**CÁCH NHẬP LỆNH:** Khối có nhãn **NHẬP Ở CMD WINDOWS** gõ trong Command Prompt. Khối **NHẬP Ở SQL*PLUS** gõ sau khi đã mở SQL*Plus, dùng đúng user ghi trên nhãn. Chỉ sao chép nội dung bên trong khối, không gõ nhãn, dấu nhắc `SQL>` hoặc dấu hàng rào Markdown. Với câu SQL nhiều dòng, nhập đến dấu `;` rồi Enter; các lệnh `CONNECT`, `SHOW`, `PASSWORD`, `SET` không thêm `;`. Các dòng `-- ...` là giải thích, không bắt buộc gõ.

Nếu CMD chưa mở SQL*Plus, có thể gõ `sqlplus /nolog` rồi dùng lệnh `CONNECT` trong bài. Mật khẩu nhập khi SQL*Plus hỏi. Trong bài CRUD/ROLLBACK, giữ nguyên session, không CONNECT lại giữa chừng vì có thể ảnh hưởng giao dịch.

Bản để mở bằng Word: [Ôn tập thực hành Oracle VietRoute](On_tap_Oracle_VietRoute_Lenh_can_nhap.docx). Phần auth của bạn ở mục 4.6, các tiêu đề được đánh đỏ.

## <span style="color: #dc2626;">Phần 0. Giải thích bản chất để hiểu & trả lời vấn đáp</span>

Trước khi gõ lệnh, bạn cần nắm rõ **bản đồ kiến trúc** để thầy hỏi thay tên, đổi chỗ hay tạo cái mới thì đều trả lời được ngay:

```text
Oracle Server (1 máy / 1 dịch vụ Windows OracleServiceFREE)
└── CDB: FREE (Container Database - CSDL mẹ, chứa Instance/RAM/ControlFile/RedoLog/SPFILE chung)
    ├── CDB$ROOT        (Container gốc: nơi quản trị toàn hệ thống, tạo PDB, tạo Common User C##...)
    ├── PDB$SEED        (Container mẫu chỉ đọc READ ONLY: dùng để đẻ ra PDB mới "trống tinh")
    ├── FREEPDB1        (Pluggable Database mặc định có sẵn khi cài Oracle 26ai Free)
    ├── PDB_VIETROUTE   (PDB mới do bạn tự tạo từ PDB$SEED hoặc Clone để chạy riêng đồ án VietRoute)
    └── PDB_CLONE       (PDB nhân bản từ FREEPDB1 để thực hành phá/test mà không hỏng dữ liệu gốc)
```

### Giải đáp 6 câu hỏi dễ bị thầy vặn nhất

1. **`CDB$ROOT` là gì?**
   - Là container gốc (như "tổng hành dinh") của kiến trúc Multitenant (CDB/PDB).
   - Chứa metadata hệ thống, file tham số `SPFILE`, Control File, Online Redo Log và các **Common User** (bắt đầu bằng `C##`).
   - **Không tạo bảng nghiệp vụ** (như `carriers`, `bookings`...) trong `CDB$ROOT`. Mọi thao tác quản trị PDB (`CREATE PLUGGABLE DATABASE`, `STARTUP`, `SHUTDOWN`) phải đứng ở `CDB$ROOT`.

2. **`FREEPDB1` là gì?**
   - Là **Pluggable Database (PDB) mặc định** được Oracle 26ai Free tạo sẵn ngay sau khi cài đặt.
   - Mỗi PDB hoạt động như một CSDL độc lập: có **tablespace riêng** (`SYSTEM`, `SYSAUX`, `UNDO`, `TEMP`, `USERS`), có **Local User** riêng (không cần `C##`), có **Service Name** riêng để ứng dụng kết nối qua cổng `1521` (ví dụ `localhost:1521/FREEPDB1`).

3. **`PDB$SEED` là gì?**
   - Là PDB khuôn mẫu **chỉ đọc (`READ ONLY`)** luôn có sẵn trong CDB.
   - Bạn không đăng nhập để làm việc bình thường trong `PDB$SEED`, mà chỉ dùng nó làm khuôn mẫu để chạy lệnh `CREATE PLUGGABLE DATABASE ...` tạo ra một PDB mới sạch sẽ từ đầu.

4. **Thay `FREEPDB1` bằng tên khác (ví dụ `PDB_VIETROUTE` hoặc `PDB_THI`) thì sao?**
   - **Hoàn toàn được và chạy bình thường**, không ảnh hưởng gì tới logic code VietRoute!
   - Vì trong kiến trúc PDB, `FREEPDB1` chỉ là **tên Service Name của PDB**. Nếu bạn tạo PDB mới tên `PDB_VIETROUTE`, bạn chỉ cần:
     1. Đảm bảo PDB đó đã mở (`OPEN READ WRITE`) và `SAVE STATE`.
     2. Đổi phần cuối JDBC URL trong file `.env` (hoặc `src/main/resources/database/oracle.properties`) từ:
        `VIETROUTE_DB_URL=jdbc:oracle:thin:@//localhost:1521/FREEPDB1`
        thành:
        `VIETROUTE_DB_URL=jdbc:oracle:thin:@//localhost:1521/PDB_VIETROUTE`
     3. Tạo user `VIETROUTE_APP` (hoặc tên khác miễn `VIETROUTE_DB_USER` = `VIETROUTE_DB_SCHEMA` viết HOA trùng tên user) trong PDB mới đó và chạy app để app tự sinh 22 bảng.

5. **Tạo một PDB khác (`PDB_CLONE` hoặc `PDB_NEW`) có làm hỏng `FREEPDB1` không?**
   - **Không bao giờ ảnh hưởng!** Các PDB cô lập hoàn toàn dữ liệu, user, tablespace với nhau.
   - **Khác nhau giữa 2 cách tạo PDB:**
     - **Clone từ `FREEPDB1` (`FROM FREEPDB1`)**: nhân bản y nguyên toàn bộ user, mật khẩu, bảng, dữ liệu hiện có của `FREEPDB1` sang `PDB_CLONE`. (Lưu ý: bản Oracle Free chạy `NOARCHIVELOG` nên phải chuyển `FREEPDB1` sang `READ ONLY` rồi mới clone được, clone xong mở lại `READ WRITE`).
     - **Tạo mới từ `PDB$SEED`**: tạo ra một PDB "trống tinh", chỉ có thành phần hệ thống và 1 tài khoản `ADMIN USER` do mình chỉ định — dùng khi muốn dựng môi trường mới sạch từ đầu cho VietRoute hoặc bài thi.

6. **Vì sao `Local User` không cần `C##`, còn `Common User` bắt buộc phải có `C##`?**
   - **Local User** (như `VIETROUTE_APP`, `vr_dev`, `hr`): tạo bên trong 1 PDB cụ thể (`ALTER SESSION SET CONTAINER = FREEPDB1`), chỉ tồn tại và đăng nhập được vào đúng PDB đó → không cần tiền tố `C##`.
   - **Common User** (như `c##qt01`): tạo ở `CDB$ROOT`, có thể dùng chung trên nhiều PDB (`CONTAINER = ALL`) → Oracle bắt buộc đặt tiền tố `C##` để phân biệt với Local User, nếu thiếu sẽ báo lỗi **`ORA-65096`**. Ngược lại, đứng trong PDB mà tạo user có `C##` sẽ báo **`ORA-65094`**.

---

## <span style="color: #dc2626;">Phần 1. Dựng môi trường VietRoute trên Oracle từ đầu (A → Z)</span>

Bạn có thể chọn **1 trong 2 cách**:
- **Cách A (Khuyên dùng khi đi thi / muốn tách sạch khỏi `FREEPDB1`)**: Tạo PDB riêng tên `PDB_VIETROUTE` từ `PDB$SEED`, tạo tablespace riêng, tạo user `VIETROUTE_APP`, rồi chạy web để app tự tạo 22 bảng.
- **Cách B (Dùng nhanh trên máy nhà)**: Dùng luôn `FREEPDB1` có sẵn, tạo user `VIETROUTE_APP` trong `FREEPDB1`.

Dưới đây làm theo **Cách A** (nếu dùng Cách B thì bỏ qua Bước 1 và thay `PDB_VIETROUTE` bằng `FREEPDB1`).

### Bước 1. Kết nối `SYSDBA` tại `CDB$ROOT` và tạo PDB riêng `PDB_VIETROUTE`

Mở Command Prompt (Administrator) hoặc PowerShell:

**NHẬP Ở CMD WINDOWS — mở kết nối theo user trong lệnh**

```bat
sqlplus / as sysdba
```

Kiểm tra mình đang ở `CDB$ROOT` và xem đường dẫn datafile mẫu của `PDB$SEED`:

**NHẬP Ở SQL*PLUS — SYS AS SYSDBA — CDB$ROOT**

```sql
SET LINESIZE 200 PAGESIZE 50
SHOW CON_NAME
SHOW PDBS

COL name FORMAT A90
SELECT name FROM v$datafile
 WHERE con_id = (SELECT con_id FROM v$pdbs WHERE name = 'PDB$SEED');
```

> Ghi lại thư mục chứa `pdbseed` vừa hiện ra (ví dụ trên Windows: `C:\APP\...\ORADATA\FREE\PDBSEED\`, trên Linux: `/opt/oracle/oradata/FREE/pdbseed/`).

Tạo PDB mới `PDB_VIETROUTE` từ `PDB$SEED`, mở lên và lưu trạng thái tự mở khi khởi động lại Oracle:

**NHẬP Ở SQL*PLUS — SYS AS SYSDBA — CDB$ROOT**

```sql
-- Nếu máy có bật OMF (db_create_file_dest có giá trị) thì không cần FILE_NAME_CONVERT.
-- Nếu chưa bật OMF, thay đúng đường dẫn pdbseed của máy bạn vào dưới đây:
CREATE PLUGGABLE DATABASE PDB_VIETROUTE
  ADMIN USER pdb_admin IDENTIFIED BY "PdbAdmin#2026"
  ROLES = (DBA)
  FILE_NAME_CONVERT = ('C:\app\oracle\oradata\FREE\pdbseed\',
                       'C:\app\oracle\oradata\FREE\PDB_VIETROUTE\');

ALTER PLUGGABLE DATABASE PDB_VIETROUTE OPEN READ WRITE;
ALTER PLUGGABLE DATABASE PDB_VIETROUTE SAVE STATE;
SHOW PDBS
```

> **Kết quả mong đợi:** thấy dòng `PDB_VIETROUTE` ở trạng thái `READ WRITE`.

**`PDB_ADMIN` tạo ra để làm gì?** Dòng `ADMIN USER pdb_admin` tạo user quản trị **local bên trong `PDB_VIETROUTE`**. Oracle cấp role `PDB_DBA`; ví dụ có thêm `ROLES = (DBA)` để quản trị trong PDB này. Tài liệu đang dùng `SYSDBA` xuyên suốt các bước quản trị nên trước đây chưa có bước đăng nhập `PDB_ADMIN`, chứ tài khoản này không phải user thừa.

| User | Dùng khi nào? |
|---|---|
| `SYS` kết nối `AS SYSDBA` | Tạo/mở PDB, quản trị CDB và reset tài khoản khi cần |
| `PDB_ADMIN` | Quản trị user, quyền và tablespace trong `PDB_VIETROUTE` |
| `VIETROUTE_APP` | Sở hữu bảng và kết nối JDBC của web |

**Đăng nhập thử `PDB_ADMIN`** sau khi PDB đã mở; SQL*Plus hỏi mật khẩu đã đặt lúc tạo PDB:

**NHẬP Ở SQL*PLUS — đăng nhập/chuyển sang PDB_ADMIN — PDB_VIETROUTE**

```sql
CONNECT PDB_ADMIN@//localhost:1521/PDB_VIETROUTE
SHOW USER
SHOW CON_NAME
SELECT * FROM session_roles;
SELECT username, account_status FROM dba_users WHERE username = 'VIETROUTE_APP';
```

Kết quả phải là user `PDB_ADMIN`, container `PDB_VIETROUTE`; truy vấn user ứng dụng chưa có dòng nếu bạn chưa làm Bước 2. Có thể dùng phiên này làm các lệnh tạo tablespace/user và cấp quyền ở Bước 2–3. Nếu làm theo luồng `SYSDBA` cũ thì kết nối lại `CONNECT / AS SYSDBA`, chuyển vào `PDB_VIETROUTE` rồi tiếp tục. `PDB_ADMIN` không tự có quyền `SYSDBA` hoặc quyền quản trị mọi PDB; không dùng nó làm tài khoản JDBC của web. Nguồn: [Oracle ADMIN USER khi tạo PDB](https://docs.oracle.com/en/database/oracle/oracle-database/26/sqlrf/CREATE-PLUGGABLE-DATABASE.html).

### <span style="color: #dc2626;">Bước 2. Tạo Tablespace riêng và User ứng dụng `VIETROUTE_APP`</span>

**Chọn cách làm trước khi gõ:** nếu PDB đã có thì không tạo lại Bước 1. Nếu muốn giữ dữ liệu, dùng lại `VIETROUTE_TBS` và chỉ tạo `VIETROUTE_APP` khi chưa có. Nếu muốn làm lại toàn bộ bài học từ đầu, đọc mục **Dọn toàn bộ schema ứng dụng và tablespace để gõ lại** ở cuối tài liệu trước; xóa xong mới quay về bước này. Các ký hiệu `<...>` là chỗ bạn phải thay bằng giá trị riêng, không gõ nguyên dấu ngoặc.

Chuyển session vào đúng PDB vừa tạo (hoặc `FREEPDB1`), kiểm tra đường dẫn thư mục datafile để tạo tablespace riêng cho app:

**NHẬP Ở SQL*PLUS — quản trị SYSDBA — đúng PDB ghi trong bài**

```sql
ALTER SESSION SET CONTAINER = PDB_VIETROUTE;
SHOW CON_NAME

SELECT file_name FROM dba_data_files;
SELECT tablespace_name, status, contents
  FROM dba_tablespaces WHERE tablespace_name = 'VIETROUTE_TBS';
SELECT username, account_status, default_tablespace
  FROM dba_users WHERE username IN ('VIETROUTE_APP', 'VR_ADMIN');
```

Nếu chưa có `VIETROUTE_TBS`, tạo tablespace (50MB, tự mở rộng mỗi lần 10MB, tối đa 500MB — giống cấu trúc bài thi `STUDENT_TBS`). Nếu đã có thì bỏ qua khối `CREATE TABLESPACE`, không tạo thêm datafile cùng tên. Đường dẫn dưới đây nằm trên máy chủ Oracle; dùng thư mục thực tế từ kết quả truy vấn, không chép đường dẫn của máy khác:

**NHẬP Ở SQL*PLUS — quản trị SYSDBA — đúng PDB ghi trong bài**

```sql
-- Thay <thu_muc_pdb> bằng thư mục chứa file của PDB_VIETROUTE vừa xem ở trên
CREATE TABLESPACE vietroute_tbs
  DATAFILE '<thu_muc_pdb>/vietroute_tbs01.dbf' SIZE 50M
  AUTOEXTEND ON NEXT 10M MAXSIZE 500M;
```

**Phân biệt tên để không nhầm:**

| Tên trong bài | Là gì? | Khi xóa dùng lệnh nào? |
|---|---|---|
| `VIETROUTE_APP` | User/schema sở hữu bảng | `DROP USER VIETROUTE_APP CASCADE;` |
| `VIETROUTE_TBS` | Tablespace chứa dữ liệu | `DROP TABLESPACE VIETROUTE_TBS INCLUDING CONTENTS AND DATAFILES;` |
| `vietroute_tbs01.dbf` | Tên **file vật lý mẫu** được tạo bởi dòng `DATAFILE` ở trên | Xóa cùng tablespace bằng `AND DATAFILES` |

`01` chỉ là số thứ tự trong tên file mẫu, **không phải tablespace mới tên `VIETROUTE_TBS01`**. Tên file không bắt buộc giống tên tablespace. Khi kiểm/xóa, lấy đường dẫn thật bằng `SELECT tablespace_name, file_name FROM dba_data_files;`, không tự đoán tên file và không gõ `DROP TABLESPACE vietroute_tbs01;`. Các lệnh xóa trong bảng chỉ để phân biệt; làm đủ các bước ở Phần 5 trước khi chạy.

Tạo user `VIETROUTE_APP` (đây chính là schema chứa toàn bộ 22 bảng của web VietRoute) và cấp **đúng bộ quyền tối thiểu để chạy web + tự chạy migration**:

Thực hiện bằng quản trị trong đúng PDB ở trên. `CREATE USER vietroute_app` không dùng dấu ngoặc kép nên Oracle lưu tên là `VIETROUTE_APP`. User tạo trong `FREEPDB1` không tự xuất hiện trong `PDB_VIETROUTE`, kể cả tên giống nhau. Nếu user đã tồn tại thì kiểm tra trạng thái/quyền thay vì chạy `DROP USER` để làm lại.

**NHẬP Ở SQL*PLUS — quản trị SYSDBA — đúng PDB ghi trong bài**

```sql
CREATE USER vietroute_app IDENTIFIED BY "<mat_khau_app>"
  DEFAULT TABLESPACE vietroute_tbs
  TEMPORARY TABLESPACE temp
  QUOTA UNLIMITED ON vietroute_tbs;

-- Bộ quyền hệ thống cần để Spring MVC + DatabaseInitializer tạo bảng, view, sequence, hàm và trigger
GRANT CREATE SESSION,
      CREATE TABLE,
      CREATE VIEW,
      CREATE SEQUENCE,
      CREATE PROCEDURE,
      CREATE TRIGGER
  TO vietroute_app;
```

> **Giải thích vì sao cần từng quyền đó (thầy hỏi là trả lời được ngay):**
> - `CREATE SESSION`: cho phép app/user đăng nhập vào Oracle (thiếu quyền này báo `ORA-01045`).
> - `CREATE TABLE`, `CREATE SEQUENCE`, `CREATE VIEW`: để migration của VietRoute tạo 22 bảng và sequence `carrier_scope_ids`.
> - `CREATE PROCEDURE`, `CREATE TRIGGER`: để tạo hàm `category_props_valid` và compound trigger `category_guard` kiểm tra dữ liệu JSON của bảng `category`.
> - `QUOTA UNLIMITED ON vietroute_tbs` (hoặc `QUOTA 100M ON ...`): cho phép user ghi dữ liệu vào tablespace (thiếu quota báo `ORA-01950`).

**Kiểm tra bắt buộc trước khi Run** bằng session quản trị đang ở `PDB_VIETROUTE`:

**NHẬP Ở SQL*PLUS — quản trị SYSDBA — đúng PDB ghi trong bài**

```sql
SHOW CON_NAME
SELECT username, account_status, default_tablespace
  FROM dba_users WHERE username = 'VIETROUTE_APP';
SELECT grantee, privilege FROM dba_sys_privs
 WHERE grantee = 'VIETROUTE_APP' ORDER BY privilege;
SELECT username, tablespace_name, bytes, max_bytes
  FROM dba_ts_quotas WHERE username = 'VIETROUTE_APP';
```

Phải thấy user `VIETROUTE_APP`, trạng thái có thể đăng nhập, default tablespace và quota đúng. Nếu truy vấn user không có dòng thì schema ứng dụng chưa được tạo ở PDB này; không chờ app tự tạo giúp.

Tiếp theo kiểm kết nối mới bằng chính user ứng dụng. SQL*Plus sẽ hỏi mật khẩu; nhập giá trị đã đặt ở `CREATE USER`, không thêm mật khẩu vào câu lệnh hoặc ảnh chụp:

**NHẬP Ở SQL*PLUS — đăng nhập/chuyển sang VIETROUTE_APP — PDB_VIETROUTE**

```sql
CONNECT VIETROUTE_APP@//localhost:1521/PDB_VIETROUTE
SHOW USER
SHOW CON_NAME
SELECT USER, SYS_CONTEXT('USERENV', 'CURRENT_SCHEMA') AS current_schema
  FROM dual;
SELECT COUNT(*) AS table_count_before_init FROM user_tables;
```

Schema mới có `table_count_before_init = 0` là bình thường: user/schema đã có, còn bảng sẽ do app tạo ở Bước 4. Nếu chưa đăng nhập được tại bước này, sửa user/password/service/quyền trước, không chạy lại web liên tục. Khi cần làm Bước 3 bằng quản trị, kết nối lại `CONNECT / AS SYSDBA` và `ALTER SESSION SET CONTAINER = PDB_VIETROUTE;`.

### Bước 3. Tạo thêm User & Role thực hành (để test phân quyền mà không làm hỏng App)

Tạo thêm 2 user thực hành gắn vào bảng của VietRoute:
- `vr_dev`: nhân viên kỹ thuật được xem và thêm/sửa dữ liệu trên một số bảng VietRoute.
- `vr_viewer`: nhân viên chỉ được xem dữ liệu.

**NHẬP Ở SQL*PLUS — quản trị SYSDBA — đúng PDB ghi trong bài**

```sql
-- Vẫn đang ở [PDB_VIETROUTE] với quyền SYSDBA
CREATE USER vr_dev IDENTIFIED BY "VrDev#2026"
  DEFAULT TABLESPACE vietroute_tbs
  TEMPORARY TABLESPACE temp
  QUOTA 5M ON vietroute_tbs;

CREATE USER vr_viewer IDENTIFIED BY "VrView#2026"
  DEFAULT TABLESPACE vietroute_tbs
  TEMPORARY TABLESPACE temp;

GRANT CREATE SESSION, CREATE TABLE TO vr_dev;
GRANT CREATE SESSION TO vr_viewer;
```

### Bước 4. Chạy Source Web VietRoute để tự sinh 22 bảng & dữ liệu mẫu

1. Chuẩn bị file **`.env.oracle.local`** tại gốc repo bằng cách sao chép [.env.oracle.example](../../.env.oracle.example). File local chứa mật khẩu phải nằm ngoài Git; kiểm `git check-ignore .env.oracle.local` trước khi điền. Giữ `.env` PostgreSQL hiện có để chuyển lại khi cần. App không tự chọn `.env.oracle.example` hay `.env.oracle.local`; phải trỏ launcher tới file ở mục 3.
2. Mở `.env.oracle.local` sửa đủ năm giá trị DB dưới đây cho khớp PDB và user đã kiểm ở Bước 2. Không cần sửa `database.properties` để chuyển DB local:
   **ĐIỀN VÀO FILE CẤU HÌNH — không gõ ở CMD hoặc SQL*Plus**

   ```properties
   VIETROUTE_DB_VENDOR=oracle
   VIETROUTE_DB_URL=jdbc:oracle:thin:@//localhost:1521/PDB_VIETROUTE
   VIETROUTE_DB_USER=VIETROUTE_APP
   VIETROUTE_DB_PASSWORD=<mat_khau_app>
   VIETROUTE_DB_SCHEMA=VIETROUTE_APP
   ```
   Trên schema học mới, kiểm tra đủ bốn cờ sau. `DB_INIT` mặc định là `false` trong `AppSettings`, không được bật chỉ bằng `db.vendor=oracle`:

   **ĐIỀN VÀO FILE CẤU HÌNH — không gõ ở CMD hoặc SQL*Plus**

   ```properties
   VIETROUTE_DB_INIT_ENABLED=true
   VIETROUTE_ACCESS_SYNC_ENABLED=true
   VIETROUTE_DEFAULT_ACCOUNTS_ENABLED=true
   VIETROUTE_BUSINESS_INIT_ENABLED=true
   ```

   Giữ các cấu hình auth/bootstrap cần thiết theo mẫu local, đặc biệt mật khẩu bootstrap đáp ứng policy; không đưa giá trị thật vào log hoặc tài liệu. Với schema đã có dữ liệu thì đối chiếu history và quy trình vận hành trước khi bật init, không reset để thử build.
3. Trong IntelliJ bật Maven profile **local**, tắt **production** rồi Reload Maven. Chọn cấu hình **VietRoute Local**; main class là `vn.vietroute.dev.VietRouteApplication`, working directory là gốc repo. Trong **Run → Edit Configurations → VM options**, đổi phần đường dẫn hiện có thành `-DVIETROUTE_LOCAL_ENV_FILE="$PROJECT_DIR$/.env.oracle.local"`, giữ các VM option khác. Nếu đã có biến môi trường `VIETROUTE_LOCAL_ENV_FILE`, sửa nó về cùng file vì launcher ưu tiên biến môi trường hơn system property. Không điền mật khẩu vào `.run/*.xml`.

   Luồng chọn cấu hình: launcher chọn file local → mỗi giá trị lấy từ **OS/IDE trước**, **file local sau**, cuối cùng **properties mặc định**. Kiểm cả biến `VIETROUTE_DB_*` trong Edit Configurations và môi trường hệ điều hành; sửa/bỏ biến cũ trỏ sang PostgreSQL hoặc `VR_ADMIN`. Với Oracle, `VIETROUTE_DB_USER` và `VIETROUTE_DB_SCHEMA` cùng là `VIETROUTE_APP`, URL trỏ `PDB_VIETROUTE`. File local được chọn không ghi đè biến OS/IDE.

   Bấm **Run** (▶), kiểm dòng `Nguồn DB local`/`event=database_configuration` để biết nguồn cấu hình rồi đợi:
   `VietRoute đã chạy: http://localhost:8080/login?lang=vi`
4. Quay lại SQL*Plus kiểm tra 22 bảng đã sinh ra trong `VIETROUTE_APP`:

**NHẬP Ở SQL*PLUS — đăng nhập/chuyển sang VIETROUTE_APP — PDB_VIETROUTE**

```sql
CONNECT VIETROUTE_APP@//localhost:1521/PDB_VIETROUTE
SET LINESIZE 180 PAGESIZE 60
SELECT table_name FROM user_tables ORDER BY table_name;
SELECT COUNT(*) AS so_nha_xe FROM carriers;
SELECT COUNT(*) AS so_chuyen FROM carrier_trips;
SELECT COUNT(*) AS so_buoc_migration FROM vietroute_schema_history;
```

5. Mở URL app in trong console, đăng nhập bằng tài khoản bootstrap đã cấu hình trong file local. Mật khẩu đăng nhập web khác mật khẩu Oracle `VIETROUTE_APP`. Khi kiểm xong lần đầu, dừng app, đặt bốn cờ init ở mục 2 về `false` rồi chạy lại; kiểm đăng nhập và dữ liệu còn nguyên. Khi có migration/cập nhật quyền cần áp dụng tiếp, bật lại đúng cờ theo quy trình vận hành, không xóa history.
6. Khi đổi mật khẩu `VIETROUTE_APP`: dừng app → đổi trong Oracle theo Bước 5 → sửa `VIETROUTE_DB_PASSWORD` tại nguồn thực sự đang có ưu tiên → thử đăng nhập SQL*Plus mới → chạy lại app. Khi muốn dùng PostgreSQL: dừng app → trỏ `VIETROUTE_LOCAL_ENV_FILE` về file PostgreSQL → kiểm các biến OS/IDE → chạy lại. WAR/Tomcat triển khai không tự đọc file local này; phải cấp các biến `VIETROUTE_DB_*` cho tiến trình Tomcat theo [hướng dẫn local](../01-bat-dau/CHAY_LOCAL.md).

**App làm gì ở lần khởi tạo:** `DatabaseInitializer.afterPropertiesSet()` chỉ chạy khi `DB_INIT` bật. Nhánh Oracle kiểm schema đã chuẩn bị, tạo `vietroute_schema_history` nếu chưa có, đọc manifest Oracle và chạy migration trước khi khởi tạo auth/danh mục. Business init dùng cờ riêng. Hibernate không tự sinh bảng thay migration; app cũng không tự chạy `CREATE USER` hoặc `CREATE TABLESPACE`.

**Nếu Run lỗi, tìm dòng `Caused by` đầu tiên hoặc mã `ORA-...`:**

| Lỗi/hiện tượng | Kiểm tra trước | Cách xử lý |
|---|---|---|
| `ORA-01017` | Username/password và PDB/service | User có tồn tại trong đúng PDB không? Kiểm kết nối SQL*Plus ở Bước 2; không thử mật khẩu liên tục |
| `ORA-01435` hoặc user query không có dòng | Schema cấu hình chưa tồn tại ở PDB | Quản trị tạo user ở Bước 2; `CURRENT_SCHEMA` không tạo user mới |
| `ORA-01031` | Quyền của user ứng dụng | Đối chiếu `DBA_SYS_PRIVS` và bộ grant Bước 2, không cấp `DBA` để né lỗi |
| `ORA-01950` | Default tablespace/quota | Đối chiếu `DBA_TS_QUOTAS`, cấp quota trên đúng tablespace ứng dụng |
| `ORA-00942` khi schema còn rỗng | Cờ `DB_INIT`, user/schema/PDB đang kết nối | Kiểm nguồn env và cờ init; lỗi này cũng có thể do thiếu quyền hoặc migration lỗi trước đó |
| `ORA-28000` / `ORA-28001` | Account locked / password expired | Quản trị xử lý đúng trạng thái theo Bước 5; đồng bộ lại password JDBC khi đã đổi |
| `VIETROUTE_DB_VENDOR does not match VIETROUTE_DB_URL` | Vendor và URL ở các nguồn OS/IDE/local/default | Đặt đồng bộ năm giá trị DB, tránh chỉ đổi file mặc định trong source |
| `Application tables are missing migration history` | Có bảng nhưng không có history hợp lệ | Dừng và kiểm backup/history; không xóa bảng hoặc tạo history giả để app chạy tiếp |
| `Applied migration checksum changed` | Tệp migration khác bản đã áp dụng | Khôi phục đúng tệp theo Git và đối chiếu môi trường, không sửa checksum trong DB |

Không coi dòng cuối `Ứng dụng chưa khởi động` là nguyên nhân gốc. Khi gửi lỗi cho người hỗ trợ, chỉ gửi mã `ORA-...`, đoạn `Caused by` liên quan và nguồn cấu hình; che password, cookie, token và thông tin kết nối nhạy cảm.

### <span style="color: #dc2626;">Bước 5. Đổi, mở khóa và kiểm tra mật khẩu đúng lớp</span>

Trong bài này có **ba loại mật khẩu khác nhau**, không được nhầm khi vấn đáp:

| Loại | Lưu ở đâu | Ai xử lý | Có làm đổi mật khẩu đăng nhập web không? |
|---|---|---|---|
| Mật khẩu user Oracle (`VIETROUTE_APP`, `vr_viewer`) | Oracle data dictionary | `SYSDBA` hoặc quản trị Oracle | Không đổi mật khẩu tài khoản nghiệp vụ trong bảng `auth_users` |
| Mật khẩu kết nối DB của ứng dụng | `.env`/biến môi trường của tiến trình | Người vận hành + Oracle | Có thể làm web không kết nối được nếu hai bên lệch nhau |
| Mật khẩu tài khoản VietRoute (`admin`, `custom01`...) | Hash BCrypt trong `auth_users.password_hash` | Người dùng tự đổi hoặc quản trị cấp tài khoản mới | Có, nhưng không bao giờ lưu mật khẩu thô trong DB |

#### 5.1. Đổi mật khẩu user Oracle dùng cho JDBC

Đây là thao tác của Oracle, thực hiện trong đúng PDB. Không sửa `auth_users` để đổi mật khẩu `VIETROUTE_APP`:

**NHẬP Ở SQL*PLUS — quản trị SYSDBA — đúng PDB ghi trong bài**

```sql
CONNECT / AS SYSDBA
SHOW PDBS
ALTER SESSION SET CONTAINER = PDB_VIETROUTE;
SHOW CON_NAME

ALTER USER VIETROUTE_APP IDENTIFIED BY "<mat_khau_moi>";
ALTER USER VIETROUTE_APP ACCOUNT UNLOCK;

SELECT username, account_status, default_tablespace
  FROM dba_users
 WHERE username = 'VIETROUTE_APP';
```

Sau đó cập nhật `VIETROUTE_DB_PASSWORD` trong biến môi trường của tiến trình chạy web và khởi động lại ứng dụng. Nếu chỉ đổi một phía, ứng dụng sẽ gặp lỗi xác thực JDBC; dữ liệu và hash tài khoản VietRoute không bị thay đổi. Kiểm tra bằng một kết nối độc lập:

**NHẬP Ở SQL*PLUS — đăng nhập/chuyển sang VIETROUTE_APP — PDB_VIETROUTE**

```sql
CONNECT vietroute_app/<mat_khau_moi>@localhost:1521/PDB_VIETROUTE
SELECT USER, SYS_CONTEXT('USERENV', 'CON_NAME') AS container_name FROM dual;
```

Không ghi mật khẩu thật vào Markdown, log, ảnh chụp hoặc Git. Khi thi dùng giá trị minh họa; sau buổi thực hành đổi lại hoặc xóa user thử nghiệm.

#### <span style="color: #dc2626;">5.1a. Đổi hoặc quên mật khẩu PDB_ADMIN</span>

**Còn đăng nhập được:** user tự đổi mật khẩu bằng lệnh SQL*Plus `PASSWORD`, không thêm dấu `;`:

**NHẬP Ở SQL*PLUS — đăng nhập/chuyển sang PDB_ADMIN — PDB_VIETROUTE**

```sql
CONNECT PDB_ADMIN@//localhost:1521/PDB_VIETROUTE
SHOW USER
SHOW CON_NAME
PASSWORD
```

SQL*Plus hỏi mật khẩu cũ và mật khẩu mới. Sau đó kết nối mới lại bằng `CONNECT PDB_ADMIN@//localhost:1521/PDB_VIETROUTE` để kiểm.

**Quên mật khẩu:** dùng tài khoản quản trị có quyền hợp lệ. Trên máy lab có quyền OSDBA, mở CMD chạy `sqlplus / as sysdba`, rồi:

**NHẬP Ở SQL*PLUS — quản trị SYSDBA — đúng PDB ghi trong bài**

```sql
ALTER SESSION SET CONTAINER = PDB_VIETROUTE;
SHOW CON_NAME
SELECT username, account_status FROM dba_users WHERE username = 'PDB_ADMIN';

-- Quản trị đặt mật khẩu mới, không cần biết mật khẩu cũ
PASSWORD PDB_ADMIN
ALTER USER PDB_ADMIN ACCOUNT UNLOCK;
SELECT username, account_status FROM dba_users WHERE username = 'PDB_ADMIN';

-- Kiểm bằng đăng nhập mới; nhập mật khẩu vừa đặt tại prompt
CONNECT PDB_ADMIN@//localhost:1521/PDB_VIETROUTE
SHOW USER
SHOW CON_NAME
```

Nếu user không có dòng thì kiểm đúng PDB/tên admin đã tạo, không tự tạo lại hoặc xóa PDB để lấy lại mật khẩu. `ACCOUNT UNLOCK` chỉ mở khóa, không đặt mật khẩu mới. Đổi mật khẩu `PDB_ADMIN` không làm đổi mật khẩu `VIETROUTE_APP`, không cần sửa password JDBC của web. Nguồn: [Oracle ALTER USER](https://docs.oracle.com/en/database/oracle/oracle-database/26/sqlrf/ALTER-USER.html).

#### 5.2. Mật khẩu tạm của tài khoản VietRoute và lần đăng nhập đầu

Khi quản trị tạo tài khoản qua `/operations/accounts`, backend nhận mật khẩu khởi tạo, băm bằng BCrypt rồi lưu hash; bản ghi mới đặt `must_change_password = TRUE`. Mật khẩu thô không được trả trong `UserDTO`, nhật ký API hoặc JWT. Người dùng đăng nhập bằng **username**, không dùng email.

1. Quản trị tạo tài khoản, chọn role/scope và cấp mật khẩu tạm.
2. Người dùng đăng nhập tại `/login` bằng username và mật khẩu tạm.
3. `JwtAuthenticationFilter` và `EndpointAccess` chỉ cho phép route tự phục vụ; trang nghiệp vụ khác bị chuyển tới `/account` hoặc API trả lỗi yêu cầu đổi mật khẩu.
4. Tại `/account`, nhập mật khẩu hiện tại và mật khẩu mới. Sau khi lưu, backend đặt `must_change_password = FALSE`, tăng `token_version`, xóa challenge còn hiệu lực và thu hồi phiên cũ; đăng nhập lại bằng mật khẩu mới.

Có thể kiểm tra trạng thái mà không đọc hash:

**NHẬP Ở SQL*PLUS — VIETROUTE_APP — thay username thực hành trước**

```sql
SELECT id, username, active, must_change_password, token_version, version
  FROM auth_users
 WHERE username = '<username_thuc_hanh>';
```

Không dùng `UPDATE auth_users SET password_hash = ...` bằng mật khẩu rõ hoặc chuỗi tự nghĩ ra. Việc đổi mật khẩu phải đi qua service để bảo toàn lịch sử hai hash cũ, khóa sai, audit và token version.

#### 5.3. Đổi mật khẩu chủ động khi phiên đã hợp lệ

API tương ứng là `POST /api/v1/auth/change-password`; giao diện gọi API này sau khi lấy CSRF token. Request chỉ chứa `currentPassword` và `newPassword`, không chứa `userId`, `password_hash` hay actor do client tự khai:

**MẪU BODY API — không gõ ở SQL*Plus**

```json
{
  "currentPassword": "<mat_khau_hien_tai>",
  "newPassword": "<mat_khau_moi>"
}
```

Service kiểm tra mật khẩu hiện tại, không cho trùng mật khẩu hiện tại hoặc hai mật khẩu cũ, giới hạn BCrypt 72 byte, rồi cập nhật hash trong transaction. Năm lần nhập sai có thể khóa tài khoản 15 phút; bộ đếm lỗi được lưu trước khi trả lỗi. Sau khi đổi thành công, cookie phiên bị xóa và phải đăng nhập lại.

#### 5.4. “Quên mật khẩu” và reset khẩn cấp: giới hạn cần trả lời rõ

Source hiện **chưa mở API reset qua email, OTP hoặc link challenge**, đồng thời chưa có endpoint quản trị reset mật khẩu của một account đã tồn tại. Bảng `auth_account_challenges` chỉ là cấu trúc nội bộ; không có màn hình đăng ký, gửi email hay endpoint tự phục hồi. Khi quên mật khẩu, người dùng liên hệ quản trị để xác minh và xác định cách hỗ trợ được phép; không mô tả việc cấp lại mật khẩu cho account cũ như một chức năng đang có. Mật khẩu tạm bắt buộc đổi áp dụng cho luồng tạo account mới.

Nếu chỉ diễn tập trên Oracle riêng, tạo tài khoản VietRoute mới bằng giao diện quản trị hoặc bộ tài khoản nền trên DB học; không tự chạy SQL reset trên production và không ghi mật khẩu mới vào tài liệu. `ALTER USER ... IDENTIFIED BY ...` chỉ reset **user Oracle**, không reset `admin` hay `custom01` của VietRoute.

#### 5.5. Quản trị vòng đời user DB trong PDB

Đây là phần dành cho quản trị Oracle, khác với tài khoản nghiệp vụ trên web. Đăng nhập bằng `SYSDBA`, chuyển đúng PDB rồi mới thao tác user local:

**NHẬP Ở SQL*PLUS — quản trị SYSDBA — đúng PDB ghi trong bài**

```sql
CONNECT / AS SYSDBA
SHOW CON_NAME
SHOW PDBS
ALTER SESSION SET CONTAINER = PDB_VIETROUTE;
SHOW CON_NAME

-- Xem trạng thái, profile và tablespace của user DB
SELECT username, account_status, profile, default_tablespace, temporary_tablespace
  FROM dba_users
 WHERE username IN ('VIETROUTE_APP', 'VR_DEV', 'VR_VIEWER');
```

Tạo một user DB mới cho thực hành, đặt quota và cấp đúng quyền tối thiểu:

**NHẬP Ở SQL*PLUS — quản trị SYSDBA — đúng PDB ghi trong bài**

```sql
CREATE USER vr_report IDENTIFIED BY "<mat_khau_thuc_hanh>"
  DEFAULT TABLESPACE vietroute_tbs
  TEMPORARY TABLESPACE temp
  QUOTA 20M ON vietroute_tbs;

GRANT CREATE SESSION TO vr_report;
-- Chỉ cấp quyền đọc cần thiết; không cấp DBA cho user ứng dụng
GRANT SELECT ON vietroute_app.carriers TO vr_report;
GRANT SELECT ON vietroute_app.carrier_trips TO vr_report;
```

Đổi mật khẩu, mở khóa hoặc bắt user đổi mật khẩu ở lần đăng nhập kế tiếp:

**NHẬP Ở SQL*PLUS — quản trị SYSDBA — đúng PDB ghi trong bài**

```sql
ALTER USER vr_report IDENTIFIED BY "<mat_khau_moi>";
ALTER USER vr_report ACCOUNT UNLOCK;
ALTER USER vr_report PASSWORD EXPIRE;
```

`ACCOUNT LOCK` chặn đăng nhập nhưng giữ nguyên user, bảng và quyền; `ACCOUNT UNLOCK` mở lại. `PASSWORD EXPIRE` không xóa mật khẩu mà yêu cầu user đổi mật khẩu khi đăng nhập. Nếu user bị khóa do số lần sai, kiểm tra `ACCOUNT_STATUS` và chính sách `PROFILE` trước khi mở khóa:

**NHẬP Ở SQL*PLUS — quản trị SYSDBA — đúng PDB ghi trong bài**

```sql
SELECT profile, resource_name, limit
  FROM dba_profiles
 WHERE profile = 'DEFAULT'
   AND resource_name IN ('FAILED_LOGIN_ATTEMPTS', 'PASSWORD_LOCK_TIME', 'PASSWORD_LIFE_TIME');

ALTER USER vr_report ACCOUNT LOCK;
ALTER USER vr_report ACCOUNT UNLOCK;
```

Thu hồi quyền và xóa user chỉ thực hiện trên tài khoản thực hành đã xác nhận không còn dữ liệu cần giữ:

**NHẬP Ở SQL*PLUS — quản trị SYSDBA — đúng PDB ghi trong bài**

```sql
REVOKE SELECT ON vietroute_app.carrier_trips FROM vr_report;
REVOKE CREATE SESSION FROM vr_report;

-- User không sở hữu bảng nào cần giữ
DROP USER vr_report;
-- Nếu user có object thực hành và được phép dọn cả object:
-- DROP USER vr_report CASCADE;
```

Không đổi mật khẩu hoặc xóa `SYS`, `SYSTEM`, `VIETROUTE_APP` trên môi trường đang chạy nếu chưa có kế hoạch khôi phục. `SYS` dùng cho quản trị toàn CDB/PDB; `SYSTEM` là tài khoản quản trị; `VIETROUTE_APP` là schema ứng dụng. Không dùng `SYS` hoặc `SYSTEM` làm user trong JDBC của web, không cấp `DBA` cho schema ứng dụng. Mật khẩu DB thật chỉ đặt ở môi trường được cấp, không ghi vào mẫu cấu hình, Markdown, log hay ảnh.

---

## <span style="color: #dc2626;">Phần 2. Thực hành Chương 2: Instance, Startup/Shutdown & Tablespace</span>

*(Thực hiện bằng `sqlplus / as sysdba` để nắm chắc các thao tác quản trị Instance & Lưu trữ khi đi thi).*

### 2.1 Kiểm tra PFILE / SPFILE và `ALTER SYSTEM ... SCOPE`

Chỉ cần kiểm cấu hình và nhớ ba phạm vi; phần thay đổi tham số/tạo file dự phòng tra [sổ tay Oracle](ORACLE_26AI.md).

**NHẬP Ở SQL*PLUS — SYS AS SYSDBA — CDB$ROOT**

```sql
-- [CDB$ROOT] SYS
SHOW PARAMETER spfile
SHOW PARAMETER open_cursors
```

`MEMORY`: đổi trên RAM, mất sau restart. `SPFILE`: lưu file, có tác dụng sau restart. `BOTH`: đổi RAM và lưu file. Không cần đổi tham số máy chỉ để demo phân quyền.

### <span style="color: #dc2626;">2.2 Khởi động từng giai đoạn (`STARTUP`) & 4 chế độ `SHUTDOWN`</span>

> **Cảnh báo thi:** Chạy `SHUTDOWN` ở `CDB$ROOT` sẽ tắt **toàn bộ CDB và mọi PDB** đang chạy (web VietRoute sẽ mất kết nối).

1. **Tắt bình thường / nhanh rồi khởi động từng bước:**
   **NHẬP Ở SQL*PLUS — SYS AS SYSDBA — CDB$ROOT**

   ```sql
   CONNECT / AS SYSDBA
   ALTER SESSION SET CONTAINER = CDB$ROOT;
   SHUTDOWN IMMEDIATE
   STARTUP NOMOUNT            -- Đọc SPFILE/PFILE, cấp phát SGA, bật background process; chưa đọc control file
   SELECT status FROM v$instance;     -- STARTED

   ALTER DATABASE MOUNT;      -- Đọc Control File, biết vị trí datafile/redo log; chưa mở dữ liệu
   SELECT status FROM v$instance;     -- MOUNTED

   ALTER DATABASE OPEN;       -- Mở toàn bộ datafile, sẵn sàng đọc/ghi (tự recovery nếu cần)
   SHOW PDBS
   ```
2. **Bảng so sánh 4 chế độ `SHUTDOWN` (hay hỏi thi):**

| Chế độ | Cho kết nối mới? | Đợi phiên (session) hiện tại? | Đợi giao dịch (transaction) hiện tại? | Checkpoint & đóng file? |
|---|:---:|:---:|:---:|:---:|
| `SHUTDOWN ABORT` | Không | Không | Không | **Không** (lần `STARTUP` sau phải Instance Recovery) |
| `SHUTDOWN IMMEDIATE` | Không | Không | Không (tự rollback giao dịch dở) | **Có** |
| `SHUTDOWN TRANSACTIONAL` | Không | Không | **Có** (đợi `COMMIT`/`ROLLBACK` xong mới tắt) | **Có** |
| `SHUTDOWN NORMAL` | Không | **Có** (treo cho tới khi mọi user `EXIT`) | **Có** | **Có** |

### 2.3 Mở PDB ở `READ ONLY` và `RESTRICTED SESSION`

Thử trên chính PDB của VietRoute để thấy tác dụng thực tế:

**NHẬP Ở SQL*PLUS — SYSDBA; khối có CONNECT thì chuyển user theo lệnh**

```sql
CONNECT / AS SYSDBA
ALTER SESSION SET CONTAINER = CDB$ROOT;
-- [CDB$ROOT] SYS: chuyển PDB_VIETROUTE sang READ ONLY
ALTER PLUGGABLE DATABASE PDB_VIETROUTE CLOSE IMMEDIATE;
ALTER PLUGGABLE DATABASE PDB_VIETROUTE OPEN READ ONLY;

-- Thử vào VIETROUTE_APP xem và ghi
CONNECT vietroute_app/<mat_khau_app>@localhost:1521/PDB_VIETROUTE
SELECT code, name FROM carriers;                 -- Thành công
DELETE FROM carriers WHERE code = 'NO_SUCH';     -- Lỗi ORA-16000 (chỉ đọc)

-- Quay lại SYSDBA mở lại READ WRITE để web chạy bình thường
CONNECT / AS SYSDBA
ALTER PLUGGABLE DATABASE PDB_VIETROUTE CLOSE IMMEDIATE;
ALTER PLUGGABLE DATABASE PDB_VIETROUTE OPEN READ WRITE;
```

Thử **Restricted Session** (bảo trì — chỉ cho quản trị viên có quyền `RESTRICTED SESSION` đăng nhập):

**NHẬP Ở SQL*PLUS — SYSDBA; khối có CONNECT thì chuyển user theo lệnh**

```sql
ALTER SESSION SET CONTAINER = PDB_VIETROUTE;
ALTER SYSTEM ENABLE RESTRICTED SESSION;
-- Thử CONNECT bằng vr_viewer sẽ bị lỗi ORA-01035
-- Tắt chế độ hạn chế để mở lại cho web và user thường:
ALTER SYSTEM DISABLE RESTRICTED SESSION;
```

### <span style="color: #dc2626;">2.4 Quản lý Tablespace & Datafile</span>

**NHẬP Ở SQL*PLUS — quản trị SYSDBA — đúng PDB ghi trong bài**

```sql
-- [PDB_VIETROUTE] SYS
SET LINESIZE 200 PAGESIZE 50
COL tablespace_name FORMAT A20
COL file_name FORMAT A70

-- 1. Phân loại tablespace hiện có (SYSTEM, SYSAUX, UNDO, TEMP, VIETROUTE_TBS)
SELECT tablespace_name, contents, status, extent_management
  FROM dba_tablespaces
 ORDER BY tablespace_name;

-- 2. Xem dung lượng đã cấp và khả năng AUTOEXTEND
SELECT tablespace_name, file_name,
       ROUND(bytes / 1024 / 1024) AS mb,
       autoextensible,
       ROUND(maxbytes / 1024 / 1024) AS max_mb
  FROM dba_data_files
 ORDER BY tablespace_name;

-- 3. Xem dung lượng còn trống từng tablespace
SELECT tablespace_name, ROUND(SUM(bytes) / 1024 / 1024, 2) AS free_mb
  FROM dba_free_space
 GROUP BY tablespace_name
 ORDER BY tablespace_name;

-- 4. Xem segment của các bảng VietRoute đang nằm ở tablespace nào
SELECT segment_name, segment_type, tablespace_name, extents, blocks
  FROM dba_segments
 WHERE owner = 'VIETROUTE_APP' AND segment_type = 'TABLE'
 ORDER BY segment_name;
```

> **Lưu ý khi thi:** Không thể đưa `SYSTEM` sang `OFFLINE`, không thể đưa `SYSTEM` hoặc `SYSAUX` sang `READ ONLY`, và không thể `DROP TABLESPACE` nếu bên trong vẫn còn bảng (trừ khi thêm `INCLUDING CONTENTS AND DATAFILES`).

---

## <span style="color: #dc2626;">Phần 3. Thực hành Chương 3: Phân quyền & Role trên Bảng VietRoute</span>

### 3.1 Các quyền cần nhớ

| Quyền | Cho phép |
|---|---|
| `CREATE SESSION` | Đăng nhập Oracle |
| `CREATE TABLE` và quota | Tạo bảng trong schema của mình và có dung lượng lưu |
| `SELECT ON ...` | Đọc bảng được cấp |
| `INSERT`, `UPDATE`, `DELETE ON ...` | Thêm, sửa, xóa dòng của bảng được cấp |

**Nhớ:** `CREATE TABLE` không cho tự đọc/sửa bảng của user khác. Quyền thao tác bảng phải ghi đúng `schema.ten_bang`. `WITH ADMIN OPTION` cho cấp tiếp quyền hệ thống/role; `WITH GRANT OPTION` cho cấp tiếp quyền object. Phần cấp quyền theo cột và chuỗi cấp tiếp tra sổ tay khi cần.

### <span style="color: #dc2626;">3.2 QUAN TRỌNG: hai CMD, hai user kiểm quyền trên cùng một bảng</span>

Dùng đúng bảng **`VIETROUTE_APP.CARRIERS` (nhà xe)** đã có sau Bước 4. CMD 1 đăng nhập `VIETROUTE_APP` — chủ bảng; CMD 2 đăng nhập `VR_DEV` — user nhận quyền đã tạo ở Bước 3. Không tạo thêm bảng để thử quyền.

**1. Mở hai CMD, đăng nhập hai user vào cùng PDB.** SQL*Plus sẽ hỏi mật khẩu:

| CMD 1 — chủ bảng VietRoute | CMD 2 — user nhận quyền |
|---|---|
| `sqlplus VIETROUTE_APP@//localhost:1521/PDB_VIETROUTE` | `sqlplus VR_DEV@//localhost:1521/PDB_VIETROUTE` |

Ở **cả hai CMD**, chạy `SHOW USER`, `SHOW CON_NAME` và `SET AUTOCOMMIT OFF`. Chỉ thử trên DB học; bài bắt đầu khi `VR_DEV` chưa có quyền trên `CARRIERS`, không có `DBA`/quyền `ANY TABLE`. Nếu đã cấp từ bài trước, kiểm và thu hồi đúng grant thử trước khi diễn tập.

**2. CMD 1 đọc bảng của mình; CMD 2 thử khi chưa có quyền.**

**NHẬP Ở SQL*PLUS — CMD 1 — VIETROUTE_APP — PDB_VIETROUTE**

```sql
-- CMD 1: VIETROUTE_APP, chủ bảng
SELECT code, name, phone FROM CARRIERS WHERE code = 'VRMIENNAM';
-- Kỳ vọng 1 dòng nhà xe Thiên Hành từ foundation.json; chủ bảng đọc được, không cần tự GRANT cho mình

-- Kiểm mã dùng cho dữ liệu thử ở bước 4 chưa có: phải trả về 0
SELECT COUNT(*) FROM CARRIERS
 WHERE code = 'TESTQUYEN' OR scope_code = 'CARRIER_TESTQUYEN';
```

**NHẬP Ở SQL*PLUS — CMD 2 — VR_DEV — PDB_VIETROUTE**

```sql
-- CMD 2: VR_DEV, chưa được cấp quyền
SELECT code, name, phone FROM VIETROUTE_APP.CARRIERS;
-- Mong đợi: ORA-00942, không được đọc bảng
```

**3. CMD 1 cấp SELECT; CMD 2 đọc được nhưng chưa được sửa.**

**NHẬP Ở SQL*PLUS — CMD 1 — VIETROUTE_APP — PDB_VIETROUTE**

```sql
-- CMD 1: VIETROUTE_APP
GRANT SELECT ON CARRIERS TO VR_DEV;
```

**NHẬP Ở SQL*PLUS — CMD 2 — VR_DEV — PDB_VIETROUTE**

```sql
-- CMD 2: VR_DEV
SELECT code, name, phone FROM VIETROUTE_APP.CARRIERS WHERE code = 'VRMIENNAM';
-- Kỳ vọng đọc được đúng 1 dòng đã init
UPDATE VIETROUTE_APP.CARRIERS
   SET description = 'Thu quyen' WHERE code = 'VRMIENNAM';
-- Mong đợi: ORA-01031, chưa được cấp UPDATE
```

**4. CMD 1 cấp thêm quyền ghi; CMD 2 thử INSERT/UPDATE/DELETE trên bảng nhà xe.**

**NHẬP Ở SQL*PLUS — CMD 1 — VIETROUTE_APP — PDB_VIETROUTE**

```sql
-- CMD 1: VIETROUTE_APP
GRANT INSERT, UPDATE, DELETE ON CARRIERS TO VR_DEV;
-- INSERT bên dưới dùng sequence có sẵn để lấy scope_id, cần cấp quyền này
GRANT SELECT ON CARRIER_SCOPE_IDS TO VR_DEV;
SELECT grantee, privilege FROM user_tab_privs_made
 WHERE table_name = 'CARRIERS' AND grantee = 'VR_DEV' ORDER BY privilege;
```

**NHẬP Ở SQL*PLUS — CMD 2 — VR_DEV — PDB_VIETROUTE**

```sql
-- CMD 2: VR_DEV, thử sửa 1 dòng init rồi sẽ ROLLBACK
SELECT code, description FROM VIETROUTE_APP.CARRIERS WHERE code = 'VRMIENNAM';
UPDATE VIETROUTE_APP.CARRIERS
   SET description = 'VR_DEV da duoc cap UPDATE' WHERE code = 'VRMIENNAM';
SELECT code, description FROM VIETROUTE_APP.CARRIERS WHERE code = 'VRMIENNAM';

-- Thêm/sửa/xóa riêng dòng TESTQUYEN, không xóa nhà xe init
INSERT INTO VIETROUTE_APP.CARRIERS
    (scope_id, code, name, phone, scope_code, scope_name_vi, scope_name_en)
VALUES (VIETROUTE_APP.CARRIER_SCOPE_IDS.NEXTVAL,
        'TESTQUYEN', 'Nha xe thu quyen', '02439998888',
        'CARRIER_TESTQUYEN', 'Nha xe thu quyen', 'Permission Test');

UPDATE VIETROUTE_APP.CARRIERS
   SET description = 'VR_DEV duoc phep sua' WHERE code = 'TESTQUYEN';
SELECT code, name, description FROM VIETROUTE_APP.CARRIERS WHERE code = 'TESTQUYEN';
DELETE FROM VIETROUTE_APP.CARRIERS WHERE code = 'TESTQUYEN';
ROLLBACK;
SELECT COUNT(*) FROM VIETROUTE_APP.CARRIERS WHERE code = 'TESTQUYEN';
-- Mỗi INSERT/UPDATE/DELETE tác động 1 dòng; cuối cùng COUNT = 0
SELECT code, description FROM VIETROUTE_APP.CARRIERS WHERE code = 'VRMIENNAM';
-- Description trở về giá trị trước bài thử
```

`ROLLBACK` hủy dữ liệu thử chưa commit; số sequence đã lấy không được hoàn lại. Nếu lệnh ghi báo 0 dòng hoặc lỗi, `ROLLBACK;` rồi kiểm lại mã/quyền trước khi tiếp tục. Không dùng `UPDATE`/`DELETE` thiếu `WHERE`, không COMMIT thay đổi thử trên nhà xe init và **không DROP bảng CARRIERS**.

**5. CMD 1 thu hồi; CMD 2 thử lại để chứng minh mất quyền.** Hoàn tất `ROLLBACK` ở bước 4 trước:

**NHẬP Ở SQL*PLUS — CMD 1 — VIETROUTE_APP — PDB_VIETROUTE**

```sql
-- CMD 1: VIETROUTE_APP
REVOKE INSERT, UPDATE, DELETE ON CARRIERS FROM VR_DEV;
REVOKE SELECT ON CARRIER_SCOPE_IDS FROM VR_DEV;
```

Ở **CMD 2**, chạy lại `UPDATE` của bước 3: bị chặn; `SELECT` vẫn được vì chưa thu hồi quyền đọc. Sau đó:

**NHẬP Ở SQL*PLUS — CMD 1 — VIETROUTE_APP — PDB_VIETROUTE**

```sql
-- CMD 1: VIETROUTE_APP
REVOKE SELECT ON CARRIERS FROM VR_DEV;
```

Ở **CMD 2**, chạy lại `SELECT code, name FROM VIETROUTE_APP.CARRIERS;`: không đọc được nữa. Nếu vẫn đọc/sửa được thì kiểm còn quyền qua role/grant khác hay không.

**Nói với thầy:** “CMD 1 là chủ bảng VIETROUTE_APP.CARRIERS; CMD 2 là VR_DEV đang truy cập bảng đó. Em cấp quyền ở CMD 1 rồi sang CMD 2 thử, thu hồi ở CMD 1 rồi thử lại ở CMD 2. Hai user cùng PDB; SELECT không bao gồm quyền ghi.”

### 3.3 Cấp quyền qua role chỉ đọc

Thực hiện riêng sau bài hai CMD; giữ ví dụ role đơn giản trên bảng VietRoute:

**NHẬP Ở SQL*PLUS — quản trị SYSDBA — đúng PDB ghi trong bài**

```sql
-- SYS quản trị trong đúng PDB; chỉ CREATE ROLE khi chưa có
CONNECT / AS SYSDBA
ALTER SESSION SET CONTAINER = PDB_VIETROUTE;
CREATE ROLE vr_read_role;
GRANT SELECT ON vietroute_app.carriers TO vr_read_role;
GRANT vr_read_role TO vr_viewer;
```

Đăng nhập mới bằng `VR_VIEWER`, chạy `SELECT * FROM session_roles;` và `SELECT code, name FROM vietroute_app.carriers;` để kiểm đọc được. Quản trị dùng `REVOKE vr_read_role FROM vr_viewer;`, rồi user **đăng nhập lại** kiểm không còn quyền đọc nếu không có đường cấp khác. Không cần role có mật khẩu hoặc quyền theo cột cho bài cơ bản này.

Nguồn: [Oracle GRANT](https://docs.oracle.com/en/database/oracle/oracle-database/26/sqlrf/GRANT.html), [Oracle REVOKE](https://docs.oracle.com/en/database/oracle/oracle-database/26/sqlrf/REVOKE.html).

---

## <span style="color: #dc2626;">Phần 4. Thực hành DML đơn giản để đi thi (trên dữ liệu VietRoute)</span>

**Bạn phụ trách auth: ưu tiên mục 4.6 (tiêu đề đỏ) bên dưới.** Mục 4.1–4.5 là ví dụ nghiệp vụ nhà xe. Các câu dưới dùng bảng thật và mã trong dữ liệu init, không dùng ID tự đoán. Giữ thứ tự **4.1 → 4.2 → 4.3 → 4.5**; mục 4.4 chỉ để trả lời về lỗi. Dừng web lab khi diễn tập ghi để tránh thao tác đồng thời với giao diện.

**NHẬP Ở SQL*PLUS — VIETROUTE_APP — PDB_VIETROUTE**

```sql
CONNECT VIETROUTE_APP@//localhost:1521/PDB_VIETROUTE
SHOW USER
SHOW CON_NAME
SET AUTOCOMMIT OFF
SET LINESIZE 200 PAGESIZE 50
```

**Nguồn mã dùng trong bài:**

| Dữ liệu | Mã thật trong init | Nguồn |
|---|---|---|
| Nhà xe Thiên Hành; xe ghế ngồi 29 chỗ | `VRMIENNAM`; `VRSOUTH01`, biển `50F-100.01` | [foundation.json](../../src/main/resources/bootstrap/foundation.json) |
| Nhà xe An Phúc | `VRBACNAM` | foundation.json |
| Nhà xe Duy Long; xe 16 chỗ | `DUYLONG`; `DLG16`, biển `15B-000.16` | [operations.json](../../src/main/resources/bootstrap/operations.json) |
| Loại xe ghế ngồi | `category`: `type='VALUE'`, `ref_type='VEHICLE_TYPE'`, `code='SEAT'` | foundation.json |

Init phải được bật như **Bước 4**; không phải chỉ Run là luôn chèn thêm dữ liệu. Init giữ dữ liệu đã sửa, không tự đưa mọi giá trị về ban đầu. Số chuyến/ngày có thể khác theo lịch và lần khởi tạo; tra dữ liệu thực tế, không nhập cứng trip ID, vehicle ID hoặc ngày chuyến.

### 4.1 Truy vấn dữ liệu (`SELECT`, `JOIN`, `GROUP BY`, `HAVING`, `FETCH FIRST`)

**Kiểm dữ liệu trước khi ghi.** Ba truy vấn đầu phải tìm được mã dùng trong bài. Nếu thiếu, kiểm user/PDB và các cờ init ở Bước 4, không chạy tiếp INSERT/UPDATE với ID đoán:

**NHẬP Ở SQL*PLUS — VIETROUTE_APP — PDB_VIETROUTE**

```sql
SELECT id, code, name, phone, description FROM carriers
 WHERE code IN ('VRMIENNAM', 'VRBACNAM', 'DUYLONG') ORDER BY code;

SELECT c.code AS ma_nha_xe, v.id, v.code AS ma_xe, v.plate_number, v.capacity,
       k.code AS loai_xe
  FROM carrier_vehicles v
  JOIN carriers c ON c.id = v.carrier_id AND c.scope_id = v.scope_id
  JOIN category k ON k.id = v.vehicle_type_id
 WHERE (c.code = 'VRMIENNAM' AND v.code = 'VRSOUTH01')
    OR (c.code = 'DUYLONG' AND v.code = 'DLG16');

SELECT id, code, name FROM category
 WHERE type = 'VALUE' AND ref_type = 'VEHICLE_TYPE' AND code = 'SEAT';
-- Kỳ vọng đúng 1 dòng; ID lấy từ kết quả DB, không gán cứng

-- Đếm xe, tổng ghế theo nhà xe từ dữ liệu đang có
SELECT c.code, c.name, COUNT(v.id) AS so_xe, SUM(v.capacity) AS tong_ghe
  FROM carriers c LEFT JOIN carrier_vehicles v ON v.carrier_id = c.id
 GROUP BY c.code, c.name
HAVING COUNT(v.id) >= 1
 ORDER BY c.code;

-- 5 chuyến có giá toàn tuyến cao nhất; không dùng cột base_fare (không tồn tại)
SELECT t.code, c.code AS ma_nha_xe, t.name_vi, t.plate_number, t.status,
       (SELECT MAX(s.cumulative_fare) FROM trip_stops s WHERE s.trip_id = t.id) AS gia_toan_tuyen
  FROM carrier_trips t JOIN carriers c ON c.id = t.carrier_id
 ORDER BY gia_toan_tuyen DESC NULLS LAST, t.id
 FETCH FIRST 5 ROWS ONLY;
```

Giá toàn tuyến ở đây lấy từ mức giá tích lũy lớn nhất trong snapshot `trip_stops`. Không lọc ngày hiện tại để tránh mất kết quả khi cửa sổ ngày init đã cũ.

### 4.2 Thêm dữ liệu (`INSERT`) với Sequence & Subquery

**INSERT là thêm dòng mới trên bảng thật, không chèn lại mã init đã có.** Dùng `TESTBUS`/`TBXE01` để sau đó xóa được mà không vướng các chuyến đã seed. Trước khi thêm, chạy hai câu kiểm trùng:

**NHẬP Ở SQL*PLUS — VIETROUTE_APP — PDB_VIETROUTE**

```sql
SELECT code, scope_code FROM carriers
 WHERE code = 'TESTBUS' OR scope_code = 'CARRIER_TESTBUS';
SELECT code, plate_number FROM carrier_vehicles
 WHERE plate_key = '29B99999';
```

Cả hai phải không có dòng. Nếu đã có từ lần học trước, kiểm đúng dữ liệu và dọn theo 4.5 hoặc chọn mã/biển mới rồi thay đồng bộ cả bài; không chạy lại INSERT nguyên xi.

**NHẬP Ở SQL*PLUS — VIETROUTE_APP — PDB_VIETROUTE**

```sql
-- Giống init: scope_id lấy từ sequence; ID/audit mặc định theo migration
INSERT INTO carriers (scope_id, code, name, phone, description,
                      scope_code, scope_name_vi, scope_name_en)
VALUES (carrier_scope_ids.NEXTVAL, 'TESTBUS', 'Nha xe thu nghiem', '02439998888',
        'Du lieu thuc hanh SQL', 'CARRIER_TESTBUS', 'Nha xe thu nghiem', 'Test Bus');

-- Giống init: lấy carrier_id/scope_id từ nhà xe, lấy loại SEAT từ category
INSERT INTO carrier_vehicles
    (carrier_id, scope_id, code, plate_number, vehicle_type_id, capacity)
SELECT c.id, c.scope_id, 'TBXE01', '29B-999.99', k.id, 29
  FROM carriers c CROSS JOIN category k
 WHERE c.code = 'TESTBUS'
   AND k.type = 'VALUE' AND k.ref_type = 'VEHICLE_TYPE' AND k.code = 'SEAT';

SELECT c.code AS ma_nha_xe, v.code AS ma_xe, v.plate_number, v.capacity, k.code AS loai_xe
  FROM carriers c JOIN carrier_vehicles v ON v.carrier_id = c.id AND v.scope_id = c.scope_id
  JOIN category k ON k.id = v.vehicle_type_id
 WHERE c.code = 'TESTBUS' AND v.code = 'TBXE01';
```

Mỗi INSERT phải báo **1 dòng**; SELECT cuối phải có đúng một xe 29 chỗ, loại `SEAT`. Đúng kết quả thì `COMMIT;` để giữ cặp dòng này cho các mục tiếp theo. Nếu báo lỗi hoặc 0 dòng, `ROLLBACK;` và kiểm lại nguồn trước khi tiếp tục. Không điền `id`, `plate_key` hoặc các cột generated. Audit mặc định actor 0 yêu cầu tài khoản system đã được migration tạo; sequence đã lấy số thì ROLLBACK không trả lại số đó.

### 4.3 Cập nhật dữ liệu (`UPDATE`) trên dữ liệu init và dòng vừa thêm

**Thử đúng dòng init có sẵn:** nhà xe Thiên Hành, mã `VRMIENNAM`. Đọc giá trị trước → sửa → xem kết quả → rollback để có thể tập lại:

**NHẬP Ở SQL*PLUS — VIETROUTE_APP — PDB_VIETROUTE**

```sql
SELECT code, phone, description FROM carriers WHERE code = 'VRMIENNAM';
UPDATE carriers SET description = 'Da thao tac UPDATE khi thi'
 WHERE code = 'VRMIENNAM';
SELECT code, phone, description FROM carriers WHERE code = 'VRMIENNAM';
ROLLBACK;
SELECT code, phone, description FROM carriers WHERE code = 'VRMIENNAM';
```

SELECT phải có một dòng; UPDATE phải báo **1 dòng**, sau ROLLBACK nội dung trở về giá trị trước khi sửa. Không dùng tên có dấu/ID đoán làm điều kiện, không chạy UPDATE thiếu WHERE.

Nếu thầy yêu cầu **lưu thay đổi thật**, dùng `COMMIT;` thay cho `ROLLBACK;` ngay sau khi SELECT xác nhận đúng dòng/giá trị. Init không tự khôi phục giá trị cũ sau restart; muốn đổi lại phải dựa vào giá trị đã đọc trước khi sửa.

**Sửa cặp dòng đã tạo và COMMIT ở 4.2:**

**NHẬP Ở SQL*PLUS — VIETROUTE_APP — PDB_VIETROUTE**

```sql
UPDATE carriers SET phone = '02437776666' WHERE code = 'TESTBUS';
UPDATE carrier_vehicles SET capacity = 31
 WHERE code = 'TBXE01'
   AND carrier_id = (SELECT id FROM carriers WHERE code = 'TESTBUS');
SELECT c.code, c.phone, v.code AS ma_xe, v.capacity
  FROM carriers c JOIN carrier_vehicles v ON v.carrier_id = c.id
 WHERE c.code = 'TESTBUS' AND v.code = 'TBXE01';
```

Mỗi UPDATE phải báo **1 dòng**. Đúng kết quả thì `COMMIT;`, muốn hủy thay đổi thì `ROLLBACK;`. Nếu 0 dòng, quay lại SELECT ở 4.2: không coi “không báo lỗi” là đã cập nhật thành công. Không tăng lặp sức chứa xe init vì xe đã có snapshot chuyến liên quan.

### 4.4 Nhận biết 4 lỗi ràng buộc khi thầy hỏi

Phần này **không nằm trong chuỗi lệnh chạy bình thường**; chỉ cố tình gây lỗi khi thầy yêu cầu:

| Mã lỗi | Nguyên nhân gắn với bảng hiện tại |
|---|---|
| `ORA-00001` | Chèn lại `carriers.code='VRMIENNAM'` đã init, hoặc trùng biển xe sau chuẩn hóa |
| `ORA-01400` | INSERT thiếu cột bắt buộc như `carriers.phone` |
| `ORA-02291` | `carrier_vehicles` tham chiếu cặp `(carrier_id, scope_id)` không có trong `carriers`, hoặc loại xe sai |
| `ORA-02292` | Xóa nhà xe còn xe/tài xế/tuyến/chuyến hoặc mapping quyền tham chiếu |

Không dùng `carrier_id=999999` hoặc `vehicle_type_id=1` làm ví dụ chạy thật; những số đó không chứng minh quan hệ dữ liệu hợp lệ. Xem ràng buộc hiện hành ở [migration carrier](../../src/main/resources/db/migration/oracle/carrier/001_schema.sql) và [khóa ngoại](../../src/main/resources/db/migration/oracle/foundation/002_references.sql).

### 4.5 Xóa dữ liệu (`DELETE`) đúng thứ tự & Giao dịch (`SAVEPOINT`, `ROLLBACK`)

Dùng đúng cặp `TESTBUS`/`TBXE01` đã COMMIT ở 4.2. Không xóa `VRMIENNAM`/`DUYLONG` chỉ để thử, vì dữ liệu init đã có nhiều bảng con liên quan:

**NHẬP Ở SQL*PLUS — VIETROUTE_APP — PDB_VIETROUTE**

```sql
-- Phải tìm được đúng 1 dòng trước khi xóa
SELECT v.id, v.code, v.plate_number FROM carrier_vehicles v
  JOIN carriers c ON c.id = v.carrier_id
 WHERE c.code = 'TESTBUS' AND v.code = 'TBXE01';

SAVEPOINT truoc_khi_xoa;
DELETE FROM carrier_vehicles
 WHERE code = 'TBXE01'
   AND carrier_id = (SELECT id FROM carriers WHERE code = 'TESTBUS');
-- Kỳ vọng: 1 dòng bị xóa
ROLLBACK TO truoc_khi_xoa;
-- Đọc lại SELECT trên: xe xuất hiện lại

-- Dọn cặp dòng thực hành: con trước, cha sau
DELETE FROM carrier_vehicles
 WHERE code = 'TBXE01'
   AND carrier_id = (SELECT id FROM carriers WHERE code = 'TESTBUS');
DELETE FROM carriers WHERE code = 'TESTBUS';
```

Hai DELETE cuối mỗi lệnh phải báo **1 dòng**, sau đó `COMMIT;`. Nếu lỗi FK hoặc số dòng khác mong đợi thì `ROLLBACK;` và kiểm có thêm dữ liệu liên kết từ buổi học khác không; không xóa dây chuyền các bảng còn lại để vượt lỗi.

**NHẬP Ở SQL*PLUS — VIETROUTE_APP — PDB_VIETROUTE**

```sql
SELECT code FROM carriers WHERE code = 'TESTBUS';
SELECT code, plate_number FROM carrier_vehicles WHERE plate_key = '29B99999';
-- Sau khi COMMIT dọn bài: cả hai không còn dòng
```

**Nhớ:** `DELETE ... WHERE ...` là DML, rollback được trước COMMIT. `TRUNCATE`/`DROP` là DDL, không dùng để dọn vài dòng thực hành trên bảng chứa dữ liệu init.

---

### <span style="color: #dc2626;">4.6 TRỌNG TÂM AUTH: SELECT, JOIN, CRUD và kiểm quyền hai CMD</span>

Đăng nhập `VIETROUTE_APP@//localhost:1521/PDB_VIETROUTE`, kiểm `SHOW USER`, `SHOW CON_NAME`, đặt `SET AUTOCOMMIT OFF`. Các mã lấy từ [default-access.json](../../src/main/resources/auth/default-access.json), cột/ràng buộc theo [migration auth Oracle](../../src/main/resources/db/migration/oracle/auth/001_schema.sql). Dùng DB lab đã init; không giả định ID account/nhà xe.

**BẮT ĐẦU PHẦN AUTH — MỞ CMD WINDOWS VÀ NHẬP:**

```bat
sqlplus VIETROUTE_APP@//localhost:1521/PDB_VIETROUTE
```

Nhập mật khẩu Oracle của VIETROUTE_APP khi được hỏi. Khi đã thấy dấu nhắc SQL, nhập:

**NHẬP Ở SQL*PLUS — VIETROUTE_APP — PDB_VIETROUTE**

```sql
SHOW USER
SHOW CON_NAME
SET AUTOCOMMIT OFF
SET LINESIZE 200 PAGESIZE 50
```

Kết quả phải là user VIETROUTE_APP và PDB_VIETROUTE; sau đó làm B, C, D ngay trong session này. Riêng E mở thêm CMD 2 theo E1–E8.

**Bốn tài khoản web dùng riêng cho phần của bạn:**

| Username | Role init | Phạm vi cần tìm khi truy vấn |
|---|---|---|
| `admin` | `ADMIN` | Quản trị theo quyền hiện hành |
| `operatorduylong` | `OPERATOR` | Nhà xe `DUYLONG` |
| `driverduylong` | `DRIVER` | Hồ sơ tài xế/nhà xe `DUYLONG` |
| `customduylong` | `CUSTOMER` | Dữ liệu khách hàng của chính account |

Đây là **tài khoản đăng nhập web, nằm trong `auth_users`**, không phải user Oracle để chạy `sqlplus`. SQL vẫn đăng nhập bằng `VIETROUTE_APP`; bài hai CMD dùng `VIETROUTE_APP` và `VR_DEV`. Đăng nhập web bằng mật khẩu bạn đang giữ; tài liệu không lưu mật khẩu. Không reset mật khẩu hoặc sửa hash để diễn tập SQL.

#### <span style="color: #dc2626;">A. Tám bảng auth cần trình bày</span>

| Bảng | Nội dung |
|---|---|
| `auth_users` | Tài khoản web, hồ sơ và trạng thái |
| `auth_roles` | Role nghiệp vụ: `ADMIN`, `OPERATOR`, `DRIVER`, `CUSTOMER` |
| `auth_functions` | Function: `ADMIN_CONSOLE`, `DEFAULT_OPERATOR`, `DEFAULT_DRIVER`, `DEFAULT_CUSTOMER` |
| `auth_user_roles` | Gán user–role theo scope |
| `auth_role_functions` | Gán role–function |
| `auth_function_resources` | Menu và endpoint thuộc function |
| `auth_access_changes` | Lịch sử thay đổi quyền do hệ thống ghi |
| `auth_account_challenges` | Challenge nội bộ; không phải chức năng đăng ký/reset email đã có |

**Không dùng `SELECT * FROM auth_users`**: chỉ chọn field cần trình bày, không đọc hash mật khẩu/token/challenge ra màn hình.

#### <span style="color: #dc2626;">B. SELECT và JOIN trên tài khoản init</span>

**B1. Tìm bốn tài khoản của bạn — VIETROUTE_APP.**

**NHẬP Ở SQL*PLUS — VIETROUTE_APP — PDB_VIETROUTE**

```sql
-- 1. Tài khoản đã init; không đọc password_hash
SELECT id, username, display_name, active, must_change_password,
       failed_login_attempts, locked_until
  FROM auth_users
 WHERE username IN ('admin', 'customduylong', 'operatorduylong', 'driverduylong')
 ORDER BY username;
```

**B2. Xem role và function đã init — VIETROUTE_APP.**

**NHẬP Ở SQL*PLUS — VIETROUTE_APP — PDB_VIETROUTE**

```sql
-- 2. Role và function init hiện có
SELECT code, name_vi, active, all_scopes FROM auth_roles ORDER BY code;
SELECT code, name_vi, parent_code, active FROM auth_functions ORDER BY code;
```

**B3. Xem user được gán role và scope nào — VIETROUTE_APP.**

**NHẬP Ở SQL*PLUS — VIETROUTE_APP — PDB_VIETROUTE**

```sql
-- 3. User -> role -> scope nhà xe: operatorduylong có global mapping và scoped mapping
SELECT u.username, ur.role_code, r.name_vi AS ten_role, ur.scope_id,
       CASE WHEN ur.scope_id = 0 THEN 'GLOBAL_MAPPING' ELSE c.code END AS pham_vi,
       ur.active AS mapping_active, r.active AS role_active
  FROM auth_users u
  JOIN auth_user_roles ur ON ur.user_id = u.id
  JOIN auth_roles r ON r.code = ur.role_code
  LEFT JOIN carriers c ON c.scope_id = ur.scope_id
 WHERE u.username IN ('admin', 'operatorduylong', 'driverduylong', 'customduylong')
 ORDER BY u.username, ur.role_code, ur.scope_id;
```

**B4. Xem menu và API theo user — VIETROUTE_APP.**

**NHẬP Ở SQL*PLUS — VIETROUTE_APP — PDB_VIETROUTE**

```sql
-- 4. Role -> function -> menu/API; dùng DISTINCT vì user có nhiều scope mapping
SELECT DISTINCT u.username, r.code AS role_code, f.code AS function_code,
       fr.kind, fr.http_method, fr.path_template
  FROM auth_users u
  JOIN auth_user_roles ur ON ur.user_id = u.id
  JOIN auth_roles r ON r.code = ur.role_code
  JOIN auth_role_functions rf ON rf.role_code = r.code
  JOIN auth_functions f ON f.code = rf.function_code
  JOIN auth_function_resources fr ON fr.function_code = f.code
 WHERE u.username IN ('admin', 'operatorduylong', 'driverduylong', 'customduylong')
   AND u.active = TRUE AND u.deleted = FALSE AND ur.active = TRUE
   AND r.active = TRUE AND r.deleted = FALSE AND f.active = TRUE AND f.deleted = FALSE
 ORDER BY u.username, role_code, function_code, fr.kind, fr.http_method, fr.path_template;
```

**B5. Đọc metadata lịch sử — VIETROUTE_APP.**

**NHẬP Ở SQL*PLUS — VIETROUTE_APP — PDB_VIETROUTE**

```sql
-- 5. Lịch sử: chỉ đọc metadata, không xuất before_state/after_state thô
SELECT event_type, target_kind, actor_id, created_at FROM auth_access_changes
 ORDER BY created_at DESC, id DESC FETCH FIRST 5 ROWS ONLY;
```

**B6. Đếm challenge nội bộ — VIETROUTE_APP.**

**NHẬP Ở SQL*PLUS — VIETROUTE_APP — PDB_VIETROUTE**

```sql
-- 6. Challenge: chỉ đếm, không đọc token_hash
SELECT purpose, COUNT(*) AS so_challenge FROM auth_account_challenges GROUP BY purpose;
```

Kỳ vọng bốn account/bốn role/bốn function theo init đầy đủ. `operatorduylong` có mapping role `OPERATOR`; scope nhà xe `DUYLONG` lấy từ DB, không gán cứng một số ID; khách `customduylong` có role CUSTOMER global, không suy thành mapping nhà xe. Challenge có thể không có dòng. `scope_id=0` là mapping global, **không có nghĩa user tự có mọi quyền/mọi nhà xe**; truy vấn JOIN số 4 dùng học quan hệ, không thay toàn bộ kiểm tra tokenVersion/lifecycle/scope của backend.

#### <span style="color: #dc2626;">C. CRUD role, function và bảng nối trên bảng auth thật</span>

Dùng role `THI_AUTH` và function `THI_AUTH_FUNCTION` mới, đều inactive, không gắn menu/API. Giữ chung một session và **không COMMIT** trong bài này. Trước hết kiểm hai mã chưa có; nếu có thì dừng, không xóa dữ liệu cũ để thử:

**C1. Kiểm mã thử chưa có và account có sẵn — giữ nguyên session VIETROUTE_APP.**

**NHẬP Ở SQL*PLUS — VIETROUTE_APP — PDB_VIETROUTE**

```sql
SELECT code FROM auth_roles WHERE code = 'THI_AUTH';
SELECT code FROM auth_functions WHERE code = 'THI_AUTH_FUNCTION';
SELECT id, username FROM auth_users WHERE username = 'customduylong';
-- Hai câu đầu: 0 dòng; câu cuối: đúng 1 account đã init
```

**C2. INSERT role, function và mapping thử — giữ nguyên session VIETROUTE_APP.**

**NHẬP Ở SQL*PLUS — VIETROUTE_APP — PDB_VIETROUTE**

```sql
-- CREATE: thêm role và function thử vào bảng thật
INSERT INTO auth_roles (code, name_vi, name_en, active)
VALUES ('THI_AUTH', 'Role on thi', 'Exam role', FALSE);
INSERT INTO auth_functions (code, name_vi, name_en, active)
VALUES ('THI_AUTH_FUNCTION', 'Function on thi', 'Exam function', FALSE);

-- Nối role -> function
INSERT INTO auth_role_functions (role_code, function_code)
VALUES ('THI_AUTH', 'THI_AUTH_FUNCTION');

-- Nối account init -> role thử, mapping inactive và scope global
INSERT INTO auth_user_roles (user_id, role_code, scope_id, active)
SELECT id, 'THI_AUTH', 0, FALSE FROM auth_users WHERE username = 'customduylong';
```

**C3. SELECT kiểm mapping vừa thêm — giữ nguyên session VIETROUTE_APP.**

**NHẬP Ở SQL*PLUS — VIETROUTE_APP — PDB_VIETROUTE**

```sql
-- READ: thấy đúng cặp mapping vừa tạo, không phải quyền đang có hiệu lực
SELECT u.username, ur.role_code, ur.active AS mapping_active,
       r.active AS role_active, rf.function_code
  FROM auth_users u JOIN auth_user_roles ur ON ur.user_id = u.id
  JOIN auth_roles r ON r.code = ur.role_code
  JOIN auth_role_functions rf ON rf.role_code = r.code
 WHERE u.username = 'customduylong' AND r.code = 'THI_AUTH';
```

**C4. UPDATE rồi SELECT tên role — giữ nguyên session VIETROUTE_APP.**

**NHẬP Ở SQL*PLUS — VIETROUTE_APP — PDB_VIETROUTE**

```sql
-- UPDATE: sửa tên role vừa thêm
UPDATE auth_roles SET name_vi = 'Role on thi da sua',
       updated_at = CURRENT_TIMESTAMP, version = version + 1 WHERE code = 'THI_AUTH';
SELECT code, name_vi, version FROM auth_roles WHERE code = 'THI_AUTH';
```

**C5. DELETE theo khóa ngoại rồi ROLLBACK — giữ nguyên session VIETROUTE_APP.**

**NHẬP Ở SQL*PLUS — VIETROUTE_APP — PDB_VIETROUTE**

```sql
-- DELETE: bảng nối trước, role/function sau để không vướng FK
DELETE FROM auth_user_roles WHERE role_code = 'THI_AUTH'
 AND user_id = (SELECT id FROM auth_users WHERE username = 'customduylong') AND scope_id = 0;
DELETE FROM auth_role_functions WHERE role_code = 'THI_AUTH' AND function_code = 'THI_AUTH_FUNCTION';
DELETE FROM auth_functions WHERE code = 'THI_AUTH_FUNCTION';
DELETE FROM auth_roles WHERE code = 'THI_AUTH';
ROLLBACK;
```

Mỗi INSERT/UPDATE/DELETE phải tác động **1 dòng**. Nếu lỗi hoặc 0 dòng thì ROLLBACK và kiểm lại điều kiện, không chạy tiếp cho đủ bài. Kết thúc kiểm hai mã thử không còn; các role/function init vẫn giữ nguyên. Role SQL `VR_READ_ROLE` khác role ứng dụng trong `auth_roles`; `GRANT SELECT` không tự tạo quyền endpoint trên web.

#### <span style="color: #dc2626;">D. UPDATE hồ sơ account init, không đụng mật khẩu/quyền</span>

**NHẬP Ở SQL*PLUS — VIETROUTE_APP — PDB_VIETROUTE**

```sql
SELECT username, display_name FROM auth_users WHERE username = 'customduylong';
UPDATE auth_users SET display_name = 'Khach Duy Long thu UPDATE',
       updated_at = CURRENT_TIMESTAMP, version = version + 1 WHERE username = 'customduylong';
SELECT username, display_name FROM auth_users WHERE username = 'customduylong';
ROLLBACK;
SELECT username, display_name FROM auth_users WHERE username = 'customduylong';
```

Kỳ vọng UPDATE 1 dòng rồi tên trở về ban đầu. **Tạo account web mới dùng `/operations/accounts`** để service tạo BCrypt, audit và trạng thái đúng; không INSERT mật khẩu rõ/hash tự nghĩ vào `auth_users`. Xóa account web qua chức năng quản trị theo nghiệp vụ; không DELETE account init đã được nhiều bảng tham chiếu. Không viết tay challenge/history để giả lập chức năng chưa có. Bài SQL role/function ở C chỉ học DML trên lab, không thay luồng cấp quyền thật qua service.

#### <span style="color: #dc2626;">E. Hai CMD kiểm quyền trên chính AUTH_ROLES</span>

Làm đúng thứ tự **E1 → E8**, chuyển qua lại giữa hai cửa sổ. CMD 1 là `VIETROUTE_APP` chủ bảng; CMD 2 là `VR_DEV` nhận quyền. `VR_DEV` phải chưa có quyền trên AUTH_ROLES, không có DBA/ANY TABLE hoặc role khác cấp quyền đó. Thao tác trên DB lab, không dùng bốn account web để đăng nhập SQL*Plus.

**E1. CMD 1 — mở user chủ bảng. Gõ trong CMD Windows:**

**NHẬP Ở CMD WINDOWS — mở kết nối theo user trong lệnh**

```bat
sqlplus VIETROUTE_APP@//localhost:1521/PDB_VIETROUTE
```

Sau khi nhập mật khẩu và thấy dấu nhắc SQL, gõ ở **chính cửa sổ CMD 1**:

**NHẬP Ở SQL*PLUS — CMD 1 — VIETROUTE_APP — PDB_VIETROUTE**

```sql
SHOW USER
SHOW CON_NAME
SET AUTOCOMMIT OFF
SELECT code, name_vi FROM AUTH_ROLES WHERE code = 'OPERATOR';
```

Kết quả: user VIETROUTE_APP, PDB_VIETROUTE, SELECT tìm được 1 role OPERATOR.

**E2. CMD 2 — mở user nhận quyền. Gõ trong CMD Windows thứ hai:**

**NHẬP Ở CMD WINDOWS — mở kết nối theo user trong lệnh**

```bat
sqlplus VR_DEV@//localhost:1521/PDB_VIETROUTE
```

Sau khi nhập mật khẩu, gõ ở **CMD 2**:

**NHẬP Ở SQL*PLUS — CMD 2 — VR_DEV — PDB_VIETROUTE**

```sql
SHOW USER
SHOW CON_NAME
SET AUTOCOMMIT OFF
SELECT code, name_vi FROM VIETROUTE_APP.AUTH_ROLES WHERE code = 'OPERATOR';
```

Kết quả: user VR_DEV, cùng PDB; SELECT chưa được phép (thường ORA-00942).

**E3. CMD 1 — cấp quyền đọc. Chỉ gõ ở CMD 1:**

**NHẬP Ở SQL*PLUS — CMD 1 — VIETROUTE_APP — PDB_VIETROUTE**

```sql
GRANT SELECT ON AUTH_ROLES TO VR_DEV;
```

**E4. CMD 2 — thử đọc lại, rồi thử sửa khi chưa có quyền UPDATE:**

**NHẬP Ở SQL*PLUS — CMD 2 — VR_DEV — PDB_VIETROUTE**

```sql
SELECT code, name_vi FROM VIETROUTE_APP.AUTH_ROLES WHERE code = 'OPERATOR';
```

SELECT phải có 1 dòng. Tiếp theo vẫn **CMD 2**:

**NHẬP Ở SQL*PLUS — CMD 2 — VR_DEV — PDB_VIETROUTE**

```sql
UPDATE VIETROUTE_APP.AUTH_ROLES SET name_vi = 'Thu quyen UPDATE'
 WHERE code = 'OPERATOR';
```

UPDATE phải bị chặn (thiếu quyền, thường ORA-01031). Đây là lỗi dự kiến để chứng minh SELECT không bao gồm UPDATE.

**E5. CMD 1 — cấp thêm quyền sửa. Chỉ gõ ở CMD 1:**

**NHẬP Ở SQL*PLUS — CMD 1 — VIETROUTE_APP — PDB_VIETROUTE**

```sql
GRANT UPDATE ON AUTH_ROLES TO VR_DEV;
```

**E6. CMD 2 — thử sửa, đọc kết quả rồi hoàn lại:**

**NHẬP Ở SQL*PLUS — CMD 2 — VR_DEV — PDB_VIETROUTE**

```sql
SELECT code, name_vi FROM VIETROUTE_APP.AUTH_ROLES WHERE code = 'OPERATOR';
UPDATE VIETROUTE_APP.AUTH_ROLES SET name_vi = 'Thu quyen UPDATE'
 WHERE code = 'OPERATOR';
SELECT code, name_vi FROM VIETROUTE_APP.AUTH_ROLES WHERE code = 'OPERATOR';
ROLLBACK;
SELECT code, name_vi FROM VIETROUTE_APP.AUTH_ROLES WHERE code = 'OPERATOR';
```

UPDATE phải báo 1 dòng; SELECT giữa bài thấy tên thử, SELECT sau ROLLBACK thấy tên ban đầu. **Làm xong ROLLBACK ở CMD 2 rồi mới sang E7.**

**E7. CMD 1 — thu hồi cả hai quyền:**

**NHẬP Ở SQL*PLUS — CMD 1 — VIETROUTE_APP — PDB_VIETROUTE**

```sql
REVOKE SELECT, UPDATE ON AUTH_ROLES FROM VR_DEV;
```

**E8. CMD 2 — thử đọc sau thu hồi:**

**NHẬP Ở SQL*PLUS — CMD 2 — VR_DEV — PDB_VIETROUTE**

```sql
SELECT code, name_vi FROM VIETROUTE_APP.AUTH_ROLES WHERE code = 'OPERATOR';
```

SELECT phải bị chặn nếu không còn đường cấp quyền khác. Nói với thầy: “CMD 1 cấp/thu hồi quyền trên bảng auth của em; CMD 2 chứng minh quyền có hoặc chưa có bằng thao tác thật. Em rollback tên role sau thử.”

---

## <span style="color: #dc2626;">Phần 5. Bộ câu hỏi vấn đáp tủ & Kịch bản dọn dẹp</span>

### <span style="color: #dc2626;">23 câu trả lời ngắn gọn chuẩn ý chấm điểm</span>

1. **User mới tạo chưa đăng nhập được vì thiếu quyền gì?** → Quyền hệ thống `CREATE SESSION` (lỗi `ORA-01045`).
2. **User có `CREATE TABLE` nhưng `CREATE TABLE` hoặc `INSERT` vẫn lỗi `ORA-01950` vì sao?** → Vì chưa được cấp **Quota** (hạn mức dung lượng) trên Tablespace lưu bảng đó (`QUOTA ... ON <tablespace>`).
3. **Khác biệt giữa `WITH ADMIN OPTION` và `WITH GRANT OPTION` khi `REVOKE`?** → `ADMIN OPTION` (quyền hệ thống) thu hồi **không lan truyền**; `GRANT OPTION` (quyền đối tượng) thu hồi **có lan truyền**.
4. **Vì sao quyền `SELECT` qua Role không tạo được `VIEW` trên bảng của schema khác?** → Oracle yêu cầu quyền đối tượng để tạo `VIEW` / `PROCEDURE` phải được cấp **trực tiếp cho User**, không thông qua Role.
5. **Khác biệt giữa `CONTAINER = CURRENT` và `CONTAINER = ALL`?** → `CURRENT` chỉ cấp quyền ở container hiện tại; `ALL` cấp ở `CDB$ROOT` và mọi `PDB`.
6. **Vì sao `PFILE` sửa bằng Notepad được còn `SPFILE` thì không?** → `PFILE` (`init*.ora`) là file văn bản thuần; `SPFILE` (`spfile*.ora`) là file nhị phân do Oracle quản lý qua `ALTER SYSTEM ... SCOPE=...`.
7. **Thứ tự Oracle tìm file tham số khi chạy `STARTUP`?** → `spfile<SID>.ora` → `spfile.ora` → `init<SID>.ora`.
8. **Sự khác nhau giữa `Database`, `Tablespace`, `Segment`, `Extent`, `Data Block`?** → 1 Database gồm nhiều Tablespace; 1 Tablespace gồm ≥1 Datafile vật lý; mỗi bảng/index là 1 Segment gồm nhiều Extent; mỗi Extent gồm nhiều Data Block liên tiếp.
9. **Tablespace nào không được `OFFLINE` / không được `READ ONLY`?** → `SYSTEM` không được `OFFLINE` và không được `READ ONLY`; `SYSAUX` không được `READ ONLY`.
10. **Vì sao thao tác ở `PDB_CLONE` không làm thay đổi dữ liệu ở `FREEPDB1`?** → Vì mỗi PDB là một database độc lập có datafile, tablespace, user và dictionary riêng biệt trong cùng CDB.
11. **`ALTER USER VIETROUTE_APP IDENTIFIED BY ...` có đổi được mật khẩu `admin` trên web không?** → Không. Lệnh đó đổi user Oracle dùng cho JDBC; tài khoản web nằm trong `auth_users` và xác thực bằng hash BCrypt.
12. **Đổi mật khẩu Oracle xong web lỗi đăng nhập DB vì sao?** → `VIETROUTE_DB_PASSWORD` của tiến trình chưa khớp mật khẩu mới, hoặc URL đang trỏ nhầm PDB/service. Kiểm tra kết nối SQL*Plus và biến môi trường rồi khởi động lại app.
13. **Tài khoản VietRoute mới tạo vì sao bị bắt đổi mật khẩu?** → Service tạo tài khoản đặt `must_change_password = TRUE`; JWT chỉ cho route tự phục vụ cho tới khi đổi thành công.
14. **Đổi mật khẩu VietRoute cập nhật những gì?** → BCrypt hash hiện tại, hai hash cũ để chống dùng lại, `must_change_password`, bộ đếm lỗi, `token_version`, `version`, audit và challenge; tất cả trong transaction.
15. **Vì sao sau khi đổi mật khẩu phải đăng nhập lại?** → `token_version` tăng và cookie phiên bị xóa, nên JWT/cookie cũ bị thu hồi ngay ở lần kiểm tra tiếp theo.
16. **Có API quên mật khẩu gửi email/OTP không?** → Chưa có. `auth_account_challenges` là cấu trúc nội bộ, chưa mở endpoint reset/email; tài liệu không được hứa tính năng này.
17. **Có nên chạy `UPDATE auth_users SET password_hash = ...` khi người dùng quên mật khẩu không?** → Không. Cách đó bỏ qua service kiểm BCrypt, lịch sử, audit, token version và quyền. Source hiện chưa có endpoint quản trị reset account cũ; không tự thêm chức năng bằng hướng dẫn SQL trực tiếp.
18. **Nhập sai mật khẩu nhiều lần được lưu thế nào?** → Service dùng transaction để ghi bộ đếm trước khi trả lỗi; lần sai thứ năm khóa 15 phút. Không dùng mật khẩu thô trong log hoặc nhật ký API.
19. **`ACCOUNT LOCK`, `ACCOUNT UNLOCK` và `PASSWORD EXPIRE` khác nhau thế nào?** → LOCK chặn đăng nhập; UNLOCK mở lại; PASSWORD EXPIRE giữ user nhưng buộc đổi mật khẩu ở lần đăng nhập kế tiếp.
20. **Vì sao user DB có `CREATE SESSION` vẫn không tạo được bảng?** → `CREATE SESSION` chỉ cho đăng nhập; muốn tạo bảng cần `CREATE TABLE` và quota trên tablespace, nhưng user báo cáo chỉ đọc không nên cấp hai quyền này.
21. **`DROP USER` và `DROP USER ... CASCADE` khác nhau thế nào?** → `DROP USER` chỉ xóa user khi không còn object; `CASCADE` xóa cả object thuộc user, chỉ dùng cho user thực hành đã được phép dọn.
22. **Vì sao phải `ALTER SESSION SET CONTAINER` trước khi đổi user DB?** → User local và dictionary của từng PDB độc lập; thao tác nhầm container có thể đổi nhầm user hoặc nhận `ORA-65040`/lỗi không đúng phạm vi.
23. **Có nên cấp `DBA` cho `VIETROUTE_APP` để khỏi thiếu quyền migration không?** → Không. Cấp quyền tối thiểu theo migration (`CREATE SESSION`, bảng/view/sequence/procedure/trigger và quota); `DBA` vượt quá nhu cầu và làm sai mục tiêu phân quyền.

### <span style="color: #dc2626;">Script dọn dẹp tài khoản thực hành (giữ nguyên Web VietRoute)</span>

**QUAN TRỌNG — xóa user theo từng bước.** Nhánh này chỉ dọn `VR_DEV`/`VR_VIEWER`, giữ `VIETROUTE_APP` và dữ liệu web. Muốn xóa cả user ứng dụng và tablespace thì làm nhánh sáu bước ngay bên dưới.

**1. Đóng hai CMD đang đăng nhập user thực hành.** Gõ `ROLLBACK;` rồi `EXIT` tại từng CMD để kết thúc giao dịch và session. Mở CMD quản trị bằng `sqlplus / as sysdba`.

**2. Tìm đúng PDB có user cần xóa**, không đoán chỉ từ tên user:

**NHẬP Ở SQL*PLUS — quản trị SYSDBA — đúng PDB ghi trong bài**

```sql
ALTER SESSION SET CONTAINER = CDB$ROOT;
SHOW PDBS
SELECT c.name AS pdb_name, u.username
  FROM cdb_users u JOIN v$containers c ON c.con_id = u.con_id
 WHERE u.username IN ('VR_DEV', 'VR_VIEWER');

-- Chỉ dùng tên dưới đây nếu kết quả tra đúng là PDB_VIETROUTE
ALTER SESSION SET CONTAINER = PDB_VIETROUTE;
SHOW CON_NAME
SELECT sid, serial#, username FROM v$session
 WHERE con_id = SYS_CONTEXT('USERENV', 'CON_ID')
   AND username IN ('VR_DEV', 'VR_VIEWER');
SELECT owner, object_name, object_type FROM dba_objects
 WHERE owner IN ('VR_DEV', 'VR_VIEWER');
```

Nếu còn session thì đóng công cụ đang giữ kết nối. Kiểm object của user và chỉ tiếp tục khi được phép bỏ toàn bộ object đó. Kết quả tra user có thể thiếu khi PDB đóng/restricted hoặc tài khoản thiếu quyền; không có dòng chưa đủ kết luận user không tồn tại.

**3. Xóa từng user đã kiểm.**

**NHẬP Ở SQL*PLUS — quản trị SYSDBA — đúng PDB ghi trong bài**

```sql
DROP USER vr_dev CASCADE;
DROP USER vr_viewer CASCADE;
```

`DROP USER ten_user;` dùng khi user không còn object; thêm `CASCADE` khi được phép xóa cả object. Xóa user không xóa tablespace hoặc role. `ORA-01940` nghĩa là còn session kết nối, không phải thiếu `CASCADE`.

**4. Kiểm đã xóa và dọn role nếu cần.**

**NHẬP Ở SQL*PLUS — quản trị SYSDBA — đúng PDB ghi trong bài**

```sql
SELECT username FROM dba_users WHERE username IN ('VR_DEV', 'VR_VIEWER');
-- Mong đợi: không còn dòng

-- Chỉ chạy với role đã tạo và không còn cần dùng
-- DROP ROLE vr_read_role;
```

Nếu đã tạo `VR_REPORT` ở Bước 5 và muốn dọn thì kiểm tương tự rồi xóa riêng user đó. Không xóa `VR_ADMIN`. Nếu role thực hành khác đã có từ buổi học trước, kiểm đúng tên/phạm vi trước khi dọn, không chạy lệnh DROP hàng loạt.

### <span style="color: #dc2626;">Dọn toàn bộ schema ứng dụng và tablespace để gõ lại</span>

Đây là nhánh **làm lại bài trên Oracle local học tập**, xóa dữ liệu `VIETROUTE_APP` và cả datafile của `VIETROUTE_TBS`. Các lệnh `DROP` là DDL, không thể dùng `ROLLBACK` để lấy lại dữ liệu. Nếu còn cần dữ liệu thì xuất Data Pump/backup và kiểm khả năng phục hồi trước. Không chạy nhánh này trên DB đang phục vụ ứng dụng thật. Hướng dẫn chỉ mô tả thao tác; chưa có lệnh xóa nào được chạy trên máy bạn.

**1. Dừng kết nối, tìm rồi vào đúng PDB.** Stop web trong IntelliJ/Tomcat, đóng các connection `VIETROUTE_APP`/user thực hành ở SQL Developer và SQL*Plus. Mở session quản trị, tìm PDB chứa user và tablespace trước:

**NHẬP Ở SQL*PLUS — quản trị SYSDBA — đúng PDB ghi trong bài**

```sql
CONNECT / AS SYSDBA
ALTER SESSION SET CONTAINER = CDB$ROOT;
SHOW PDBS
SELECT c.name AS pdb_name, u.username
  FROM cdb_users u JOIN v$containers c ON c.con_id = u.con_id
 WHERE u.username = 'VIETROUTE_APP';
SELECT c.name AS pdb_name, t.tablespace_name
  FROM cdb_tablespaces t JOIN v$containers c ON c.con_id = t.con_id
 WHERE t.tablespace_name = 'VIETROUTE_TBS';

-- Chỉ dùng tên này nếu đúng PDB cần dọn từ kết quả trên
ALTER SESSION SET CONTAINER = PDB_VIETROUTE;
SHOW CON_NAME
SHOW USER

SELECT sid, serial#, username, status, program
  FROM v$session
 WHERE con_id = SYS_CONTEXT('USERENV', 'CON_ID')
   AND username IN ('VIETROUTE_APP', 'VR_DEV', 'VR_VIEWER', 'VR_REPORT');
```

Chỉ tiếp tục khi đúng `PDB_VIETROUTE` và đã đóng các phiên cần xóa. `ORA-01940` khi `DROP USER` nghĩa là còn phiên kết nối; quay lại đóng app/công cụ đang giữ kết nối, không chạy lại `DROP` liên tục.

Nếu cùng tên xuất hiện ở nhiều PDB, chọn đúng bản bài học cần xóa; không xóa tất cả bản cùng tên. Nếu kết quả thiếu, kiểm trạng thái PDB như nhánh xóa user phía trên.

**2. Kiểm phạm vi trước khi xóa.** Không suy rằng tablespace chỉ có dữ liệu của `VIETROUTE_APP` vì tên là `VIETROUTE_TBS`:

**NHẬP Ở SQL*PLUS — quản trị SYSDBA — đúng PDB ghi trong bài**

```sql
SELECT tablespace_name, status, contents
  FROM dba_tablespaces WHERE tablespace_name IN ('VIETROUTE_TBS', 'USERS');
SELECT file_name, bytes, autoextensible
  FROM dba_data_files WHERE tablespace_name = 'VIETROUTE_TBS';
SELECT username, default_tablespace
  FROM dba_users
 WHERE default_tablespace = 'VIETROUTE_TBS'
    OR username IN ('VIETROUTE_APP', 'VR_ADMIN', 'VR_DEV', 'VR_VIEWER', 'VR_REPORT');
SELECT owner, segment_type, COUNT(*) AS segment_count
  FROM dba_segments WHERE tablespace_name = 'VIETROUTE_TBS'
 GROUP BY owner, segment_type ORDER BY owner, segment_type;
SELECT username, tablespace_name, bytes, max_bytes
  FROM dba_ts_quotas WHERE tablespace_name = 'VIETROUTE_TBS';
SELECT property_name, property_value
  FROM database_properties
 WHERE property_name IN ('DEFAULT_PERMANENT_TABLESPACE', 'DEFAULT_TEMP_TABLESPACE');
```

Nếu truy vấn cho thấy **`VR_ADMIN` đang dùng `VIETROUTE_TBS` làm default tablespace**, giữ tài khoản này và xử lý default ở bước 4; không xóa `VR_ADMIN` chỉ để xóa tablespace. Kết quả kiểm local trước khi đổi quy ước tên ghi nhận `VR_ADMIN` dùng tablespace cũ `VR_TBS`; đây không phải bằng chứng `VIETROUTE_TBS` đã tồn tại. Các lệnh dọn dưới đây chỉ nhắm `VIETROUTE_TBS`, không dọn tablespace cũ. Nếu có segment của `VR_ADMIN` hoặc bất kỳ schema cần giữ nào trong `VIETROUTE_TBS`, dừng nhánh xóa để sao lưu/di chuyển đối tượng trước. Đổi default tablespace không di chuyển bảng/index đã có. Không xóa `SYSTEM`, `SYSAUX`, tablespace UNDO hoặc TEMP.

**3. Xóa user/schema của bài học.** Chỉ gõ từng dòng tương ứng với user có tồn tại và đã quyết định bỏ toàn bộ dữ liệu. Nếu mục tiêu chỉ là xóa schema ứng dụng thì chỉ dùng dòng `VIETROUTE_APP`; các dòng còn lại là tùy chọn dọn bài thực hành:

**NHẬP Ở SQL*PLUS — quản trị SYSDBA — đúng PDB ghi trong bài**

```sql
DROP USER VIETROUTE_APP CASCADE;
```

**NHẬP Ở SQL*PLUS — quản trị SYSDBA — đúng PDB ghi trong bài**

```sql
-- Tùy chọn: chỉ chạy với user thực hành có tồn tại và cần xóa
DROP USER VR_DEV CASCADE;
DROP USER VR_VIEWER CASCADE;
DROP USER VR_REPORT CASCADE;
```

`CASCADE` xóa object thuộc user, kể cả object nằm ở tablespace khác; không chỉ xóa phần ở `VIETROUTE_TBS`. Lệnh này không tự xóa tablespace và không tự xóa các role. Dọn `VR_READ_ROLE`/`VR_EDIT_ROLE` riêng theo mục trước nếu đã tạo và không cần giữ. Tham khảo [Oracle DROP USER](https://docs.oracle.com/en/database/oracle/oracle-database/26/sqlrf/DROP-USER.html).

**4. Tách tài khoản cần giữ khỏi default `VIETROUTE_TBS`.** Nếu truy vấn bước 2 xác nhận tablespace thường `USERS` tồn tại trong chính PDB này, dùng nó làm default mới cho `VR_ADMIN`:

**NHẬP Ở SQL*PLUS — quản trị SYSDBA — đúng PDB ghi trong bài**

```sql
ALTER USER VR_ADMIN DEFAULT TABLESPACE USERS;
```

Chỉ chạy khi `VR_ADMIN` tồn tại. Với user khác cần giữ đang có default `VIETROUTE_TBS`, chọn tablespace đích hợp lệ và xử lý tương tự; nếu có object thì còn phải di chuyển object trước. Nếu `DEFAULT_PERMANENT_TABLESPACE` của PDB đang là `VIETROUTE_TBS`, đổi default của PDB sang `USERS` sau khi kiểm tablespace đích:

**NHẬP Ở SQL*PLUS — quản trị SYSDBA — đúng PDB ghi trong bài**

```sql
-- Chỉ chạy khi default permanent tablespace hiện tại thực sự là VIETROUTE_TBS
ALTER DATABASE DEFAULT TABLESPACE USERS;
```

Nếu không có `USERS`, chọn/tạo một tablespace thường khác theo cấu hình của bạn rồi thay tên đích; không gõ hai lệnh trên nguyên xi. Không tự chuyển dữ liệu hoặc xóa tài khoản khác để vượt lỗi.

**5. Kiểm lại rồi xóa tablespace và datafile.** Chạy lại ba truy vấn sau; chỉ tiếp tục khi không còn segment cần giữ, không còn user dùng default `VIETROUTE_TBS`, và PDB không dùng nó làm default:

**NHẬP Ở SQL*PLUS — quản trị SYSDBA — đúng PDB ghi trong bài**

```sql
SELECT owner, segment_name, segment_type
  FROM dba_segments WHERE tablespace_name = 'VIETROUTE_TBS';
SELECT username FROM dba_users WHERE default_tablespace = 'VIETROUTE_TBS';
SELECT property_name, property_value
  FROM database_properties WHERE property_value = 'VIETROUTE_TBS';
```

Sau khi các điều kiện trên đã đạt, gõ bằng session quản trị trong `PDB_VIETROUTE`:

**NHẬP Ở SQL*PLUS — quản trị SYSDBA — đúng PDB ghi trong bài**

```sql
DROP TABLESPACE VIETROUTE_TBS INCLUDING CONTENTS AND DATAFILES;
```

`INCLUDING CONTENTS` xóa nội dung; `AND DATAFILES` yêu cầu Oracle xóa cả file vật lý trên máy chủ. Không xóa `.dbf` bằng File Explorer trước. Nếu Oracle báo phụ thuộc/ràng buộc thì kiểm đối tượng liên quan; không thêm `CASCADE CONSTRAINTS` để bỏ qua dữ liệu của schema khác. Nếu hệ điều hành không xóa được file, kiểm alert log và đường dẫn đã ghi ở bước 2, không suy rằng thông báo xóa tablespace bảo đảm mọi file đã biến mất. Tham khảo [Oracle quản lý và xóa tablespace](https://docs.oracle.com/en/database/oracle/oracle-database/26/admin/managing-tablespaces.html).

**Nhớ khi gõ:** tên sau `DROP TABLESPACE` là `VIETROUTE_TBS`, không phải tên file `vietroute_tbs01.dbf`. Không cần đưa datafile về `OFFLINE FOR DROP` trước khi chạy nhánh xóa cả tablespace này. Xóa tablespace không tự xóa user; vì vậy nhánh làm lại bài đã xử lý user ở bước 3.

**6. Xác nhận và gõ lại từ đầu.**

**NHẬP Ở SQL*PLUS — quản trị SYSDBA — đúng PDB ghi trong bài**

```sql
SELECT username FROM dba_users WHERE username = 'VIETROUTE_APP';
SELECT tablespace_name FROM dba_tablespaces WHERE tablespace_name = 'VIETROUTE_TBS';
SELECT file_name FROM dba_data_files WHERE tablespace_name = 'VIETROUTE_TBS';
SELECT username, account_status, default_tablespace
  FROM dba_users WHERE username = 'VR_ADMIN';
```

Ba truy vấn đầu không có dòng; `VR_ADMIN` vẫn có nếu trước đó tồn tại. PDB và dịch vụ Oracle vẫn được giữ. Quay về **Bước 2** tạo `VIETROUTE_TBS` → tạo `VIETROUTE_APP`/grant/quota → kiểm đăng nhập → **Bước 4** cấu hình `.env.oracle.local`, bật đủ bốn cờ init và Run. Không cần tạo lại PDB và không chép history/bảng cũ vào schema mới. Sau khi app khởi tạo thành công, kiểm bảng/history/dữ liệu rồi tắt cờ init như hướng dẫn.
