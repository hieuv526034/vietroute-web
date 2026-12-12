# Hướng dẫn Thực hành & Ôn thi Oracle 26ai trên Chính Bài Web VietRoute

Tài liệu này tổng hợp toàn bộ kiến thức **3 buổi thực hành môn Hệ quản trị CSDL Oracle** (Quản lý Instance & Tablespace, Quản trị Người dùng/Quyền/Role, Clone/Tạo PDB & DML) nhưng áp dụng **trực tiếp trên bài web VietRoute**, mức độ vừa phải, lệnh ngắn gọn, có giải thích bản chất để bạn **tự dựng được từ đầu, chạy được web, làm được bài thi thực hành (INSERT/UPDATE/DELETE/QUERY/Phân quyền) và trả lời trôi chảy khi thầy hỏi vấn đáp**.

> **Lưu ý nhanh về công cụ:** Các lệnh SQL*Plus như `SHOW PDBS`, `SHOW CON_NAME`, `SHOW USER`, `CONNECT ...`, `DESC ...` không cần dấu `;`; riêng `CONNECT` không thêm `;`. `ALTER SESSION` là câu lệnh SQL, giống `SELECT`, `CREATE`, `GRANT`, `INSERT`, `UPDATE`, `DELETE`, `COMMIT`, `ROLLBACK`, nên phải kết thúc bằng `;` khi nhập tại SQL*Plus.

> **Trước khi chạy source:** Ở Oracle, tạo user bằng `CREATE USER` đồng thời thiết lập schema cùng tên. App **không tự tạo PDB, tablespace hoặc user/schema Oracle**. Quản trị phải làm Bước 1–2 trước; sau đó bật `VIETROUTE_DB_INIT_ENABLED=true` để app tạo history, bảng và các object theo migration trong schema đã chuẩn bị. Chỉ đổi `db.vendor=oracle` rồi bấm Run chưa đủ. `CREATE SCHEMA` của Oracle không tạo một namespace/user mới như PostgreSQL; xem [Oracle CREATE SCHEMA](https://docs.oracle.com/en/database/oracle/oracle-database/26/sqlrf/CREATE-SCHEMA.html).

---

> **Tên dùng thống nhất:** `PDB_VIETROUTE` là PDB; `VIETROUTE_TBS` là tablespace; `VIETROUTE_APP` là user/schema sở hữu bảng và dùng kết nối JDBC. `VR_ADMIN` là tài khoản riêng, không phải tên schema ứng dụng theo cấu hình này. Tạo `VIETROUTE_APP` là tạo user/schema mới, không đổi tên hoặc chuyển bảng từ `VR_ADMIN`. Nếu `VIETROUTE_TBS` đã có thì kiểm tra và dùng lại, bỏ qua lệnh tạo tablespace ở Bước 2.

## Phần 0. Giải thích bản chất để hiểu & trả lời vấn đáp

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

## Phần 1. Dựng môi trường VietRoute trên Oracle từ đầu (A → Z)

Bạn có thể chọn **1 trong 2 cách**:
- **Cách A (Khuyên dùng khi đi thi / muốn tách sạch khỏi `FREEPDB1`)**: Tạo PDB riêng tên `PDB_VIETROUTE` từ `PDB$SEED`, tạo tablespace riêng, tạo user `VIETROUTE_APP`, rồi chạy web để app tự tạo 22 bảng.
- **Cách B (Dùng nhanh trên máy nhà)**: Dùng luôn `FREEPDB1` có sẵn, tạo user `VIETROUTE_APP` trong `FREEPDB1`.

Dưới đây làm theo **Cách A** (nếu dùng Cách B thì bỏ qua Bước 1 và thay `PDB_VIETROUTE` bằng `FREEPDB1`).

### Bước 1. Kết nối `SYSDBA` tại `CDB$ROOT` và tạo PDB riêng `PDB_VIETROUTE`

Mở Command Prompt (Administrator) hoặc PowerShell:

```bat
sqlplus / as sysdba
```

Kiểm tra mình đang ở `CDB$ROOT` và xem đường dẫn datafile mẫu của `PDB$SEED`:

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

### Bước 2. Tạo Tablespace riêng và User ứng dụng `VIETROUTE_APP`

**Chọn cách làm trước khi gõ:** nếu PDB đã có thì không tạo lại Bước 1. Nếu muốn giữ dữ liệu, dùng lại `VIETROUTE_TBS` và chỉ tạo `VIETROUTE_APP` khi chưa có. Nếu muốn làm lại toàn bộ bài học từ đầu, đọc mục **Dọn toàn bộ schema ứng dụng và tablespace để gõ lại** ở cuối tài liệu trước; xóa xong mới quay về bước này. Các ký hiệu `<...>` là chỗ bạn phải thay bằng giá trị riêng, không gõ nguyên dấu ngoặc.

Chuyển session vào đúng PDB vừa tạo (hoặc `FREEPDB1`), kiểm tra đường dẫn thư mục datafile để tạo tablespace riêng cho app:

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

```sql
-- Thay <thu_muc_pdb> bằng thư mục chứa file của PDB_VIETROUTE vừa xem ở trên
CREATE TABLESPACE vietroute_tbs
  DATAFILE '<thu_muc_pdb>/vietroute_tbs01.dbf' SIZE 50M
  AUTOEXTEND ON NEXT 10M MAXSIZE 500M;
```

Tạo user `VIETROUTE_APP` (đây chính là schema chứa toàn bộ 22 bảng của web VietRoute) và cấp **đúng bộ quyền tối thiểu để chạy web + tự chạy migration**:

Thực hiện bằng quản trị trong đúng PDB ở trên. `CREATE USER vietroute_app` không dùng dấu ngoặc kép nên Oracle lưu tên là `VIETROUTE_APP`. User tạo trong `FREEPDB1` không tự xuất hiện trong `PDB_VIETROUTE`, kể cả tên giống nhau. Nếu user đã tồn tại thì kiểm tra trạng thái/quyền thay vì chạy `DROP USER` để làm lại.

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
   ```properties
   VIETROUTE_DB_VENDOR=oracle
   VIETROUTE_DB_URL=jdbc:oracle:thin:@//localhost:1521/PDB_VIETROUTE
   VIETROUTE_DB_USER=VIETROUTE_APP
   VIETROUTE_DB_PASSWORD=<mat_khau_app>
   VIETROUTE_DB_SCHEMA=VIETROUTE_APP
   ```
   Trên schema học mới, kiểm tra đủ bốn cờ sau. `DB_INIT` mặc định là `false` trong `AppSettings`, không được bật chỉ bằng `db.vendor=oracle`:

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

### Bước 5. Đổi, mở khóa và kiểm tra mật khẩu đúng lớp

Trong bài này có **ba loại mật khẩu khác nhau**, không được nhầm khi vấn đáp:

| Loại | Lưu ở đâu | Ai xử lý | Có làm đổi mật khẩu đăng nhập web không? |
|---|---|---|---|
| Mật khẩu user Oracle (`VIETROUTE_APP`, `vr_viewer`) | Oracle data dictionary | `SYSDBA` hoặc quản trị Oracle | Không đổi mật khẩu tài khoản nghiệp vụ trong bảng `auth_users` |
| Mật khẩu kết nối DB của ứng dụng | `.env`/biến môi trường của tiến trình | Người vận hành + Oracle | Có thể làm web không kết nối được nếu hai bên lệch nhau |
| Mật khẩu tài khoản VietRoute (`admin`, `custom01`...) | Hash BCrypt trong `auth_users.password_hash` | Người dùng tự đổi hoặc quản trị cấp tài khoản mới | Có, nhưng không bao giờ lưu mật khẩu thô trong DB |

#### 5.1. Đổi mật khẩu user Oracle dùng cho JDBC

Đây là thao tác của Oracle, thực hiện trong đúng PDB. Không sửa `auth_users` để đổi mật khẩu `VIETROUTE_APP`:

```sql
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

```sql
CONNECT vietroute_app/<mat_khau_moi>@localhost:1521/PDB_VIETROUTE
SELECT USER, SYS_CONTEXT('USERENV', 'CON_NAME') AS container_name FROM dual;
```

Không ghi mật khẩu thật vào Markdown, log, ảnh chụp hoặc Git. Khi thi dùng giá trị minh họa; sau buổi thực hành đổi lại hoặc xóa user thử nghiệm.

#### 5.2. Mật khẩu tạm của tài khoản VietRoute và lần đăng nhập đầu

Khi quản trị tạo tài khoản qua `/operations/accounts`, backend nhận mật khẩu khởi tạo, băm bằng BCrypt rồi lưu hash; bản ghi mới đặt `must_change_password = TRUE`. Mật khẩu thô không được trả trong `UserDTO`, nhật ký API hoặc JWT. Người dùng đăng nhập bằng **username**, không dùng email.

1. Quản trị tạo tài khoản, chọn role/scope và cấp mật khẩu tạm.
2. Người dùng đăng nhập tại `/login` bằng username và mật khẩu tạm.
3. `JwtAuthenticationFilter` và `EndpointAccess` chỉ cho phép route tự phục vụ; trang nghiệp vụ khác bị chuyển tới `/account` hoặc API trả lỗi yêu cầu đổi mật khẩu.
4. Tại `/account`, nhập mật khẩu hiện tại và mật khẩu mới. Sau khi lưu, backend đặt `must_change_password = FALSE`, tăng `token_version`, xóa challenge còn hiệu lực và thu hồi phiên cũ; đăng nhập lại bằng mật khẩu mới.

Có thể kiểm tra trạng thái mà không đọc hash:

```sql
SELECT id, username, active, must_change_password, token_version, version
  FROM auth_users
 WHERE username = '<username_thuc_hanh>';
```

Không dùng `UPDATE auth_users SET password_hash = ...` bằng mật khẩu rõ hoặc chuỗi tự nghĩ ra. Việc đổi mật khẩu phải đi qua service để bảo toàn lịch sử hai hash cũ, khóa sai, audit và token version.

#### 5.3. Đổi mật khẩu chủ động khi phiên đã hợp lệ

API tương ứng là `POST /api/v1/auth/change-password`; giao diện gọi API này sau khi lấy CSRF token. Request chỉ chứa `currentPassword` và `newPassword`, không chứa `userId`, `password_hash` hay actor do client tự khai:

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

```sql
ALTER USER vr_report IDENTIFIED BY "<mat_khau_moi>";
ALTER USER vr_report ACCOUNT UNLOCK;
ALTER USER vr_report PASSWORD EXPIRE;
```

`ACCOUNT LOCK` chặn đăng nhập nhưng giữ nguyên user, bảng và quyền; `ACCOUNT UNLOCK` mở lại. `PASSWORD EXPIRE` không xóa mật khẩu mà yêu cầu user đổi mật khẩu khi đăng nhập. Nếu user bị khóa do số lần sai, kiểm tra `ACCOUNT_STATUS` và chính sách `PROFILE` trước khi mở khóa:

```sql
SELECT profile, resource_name, limit
  FROM dba_profiles
 WHERE profile = 'DEFAULT'
   AND resource_name IN ('FAILED_LOGIN_ATTEMPTS', 'PASSWORD_LOCK_TIME', 'PASSWORD_LIFE_TIME');

ALTER USER vr_report ACCOUNT LOCK;
ALTER USER vr_report ACCOUNT UNLOCK;
```

Thu hồi quyền và xóa user chỉ thực hiện trên tài khoản thực hành đã xác nhận không còn dữ liệu cần giữ:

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

## Phần 2. Thực hành Chương 2: Instance, Startup/Shutdown & Tablespace

*(Thực hiện bằng `sqlplus / as sysdba` để nắm chắc các thao tác quản trị Instance & Lưu trữ khi đi thi).*

### 2.1 Kiểm tra PFILE / SPFILE và `ALTER SYSTEM ... SCOPE`

```sql
-- [CDB$ROOT] SYS
SHOW CON_NAME
SHOW PARAMETER spfile
SHOW PARAMETER open_cursors

-- 1. Thay đổi chỉ trên RAM (mất khi restart)
ALTER SYSTEM SET open_cursors = 350 SCOPE = MEMORY;
SELECT name, value FROM v$parameter WHERE name = 'open_cursors';
SELECT name, value FROM v$spparameter WHERE name = 'open_cursors';

-- 2. Thay đổi chỉ ghi vào SPFILE (chưa có tác dụng ngay, restart mới áp dụng)
ALTER SYSTEM SET open_cursors = 400 SCOPE = SPFILE;

-- 3. Thay đổi cả RAM lẫn SPFILE (áp dụng ngay và lưu vĩnh viễn)
ALTER SYSTEM SET open_cursors = 450 SCOPE = BOTH;

-- Khôi phục lại mặc định (thường là 300)
ALTER SYSTEM SET open_cursors = 300 SCOPE = BOTH;
```

- **Tạo PFILE dự phòng từ SPFILE** (đọc được bằng Notepad):
  ```sql
  CREATE PFILE = 'C:/oradata/initFREE_vietroute.ora' FROM SPFILE;
  ```

### 2.2 Khởi động từng giai đoạn (`STARTUP`) & 4 chế độ `SHUTDOWN`

> **Cảnh báo thi:** Chạy `SHUTDOWN` ở `CDB$ROOT` sẽ tắt **toàn bộ CDB và mọi PDB** đang chạy (web VietRoute sẽ mất kết nối).

1. **Tắt bình thường / nhanh rồi khởi động từng bước:**
   ```sql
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

```sql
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

```sql
ALTER SESSION SET CONTAINER = PDB_VIETROUTE;
ALTER SYSTEM ENABLE RESTRICTED SESSION;
-- Thử CONNECT bằng vr_viewer sẽ bị lỗi ORA-01035
-- Tắt chế độ hạn chế để mở lại cho web và user thường:
ALTER SYSTEM DISABLE RESTRICTED SESSION;
```

### 2.4 Quản lý Tablespace & Datafile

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

## Phần 3. Thực hành Chương 3: Phân quyền & Role trên Bảng VietRoute

### 3.1 Quyền đối tượng (`GRANT OPTION`) vs Quyền hệ thống (`ADMIN OPTION`)

Thí nghiệm trực tiếp với bảng `VIETROUTE_APP.CARRIERS`:

```sql
-- 1. Cấp quyền SELECT trên bảng carriers cho vr_dev kèm WITH GRANT OPTION
CONNECT vietroute_app/<mat_khau_app>@localhost:1521/PDB_VIETROUTE
GRANT SELECT ON carriers TO vr_dev WITH GRANT OPTION;

-- 2. vr_dev cấp tiếp quyền SELECT đó cho vr_viewer
CONNECT vr_dev/"VrDev#2026"@localhost:1521/PDB_VIETROUTE
GRANT SELECT ON vietroute_app.carriers TO vr_viewer;

-- 3. vr_viewer kiểm tra đọc được dữ liệu nhà xe
CONNECT vr_viewer/"VrView#2026"@localhost:1521/PDB_VIETROUTE
SELECT code, name, phone FROM vietroute_app.carriers;

-- 4. VIETROUTE_APP thu hồi quyền của vr_dev -> vr_viewer CŨNG MẤT QUYỀN THEO (lan truyền!)
CONNECT vietroute_app/<mat_khau_app>@localhost:1521/PDB_VIETROUTE
REVOKE SELECT ON carriers FROM vr_dev;

CONNECT vr_viewer/"VrView#2026"@localhost:1521/PDB_VIETROUTE
SELECT code, name FROM vietroute_app.carriers;  -- Lỗi ORA-00942 (mất quyền theo dây chuyền)
```

> **Câu hỏi tủ:** *Thu hồi quyền hệ thống (`WITH ADMIN OPTION`, ví dụ `CREATE TABLE`) có lan truyền không?*
> **Trả lời:** **Không!** Thu hồi quyền hệ thống **không lan truyền** sang người đã được cấp tiếp. Còn thu hồi quyền đối tượng (`WITH GRANT OPTION`, ví dụ `SELECT ON carriers`) thì **có lan truyền** (cắt gốc là ngọn mất theo).

### 3.2 Quyền trên cột (Column-level Privilege)

Chỉ cho phép `vr_dev` sửa đúng 2 cột `phone` và `description` trên bảng `carriers` (không được sửa `code` hay `name`):

```sql
CONNECT vietroute_app/<mat_khau_app>@localhost:1521/PDB_VIETROUTE
GRANT SELECT, UPDATE (phone, description) ON carriers TO vr_dev;

CONNECT vr_dev/"VrDev#2026"@localhost:1521/PDB_VIETROUTE
-- Hợp lệ:
UPDATE vietroute_app.carriers SET description = 'Cap nhat thu nghiem' WHERE code = 'DUYLONG';
ROLLBACK;
-- Bị chặn (ORA-01031: insufficient privileges):
UPDATE vietroute_app.carriers SET name = 'Doi ten' WHERE code = 'DUYLONG';
```

### 3.3 Tạo Role, Role có mật khẩu và `SET ROLE`

```sql
-- [PDB_VIETROUTE] SYS
CONNECT / AS SYSDBA
ALTER SESSION SET CONTAINER = PDB_VIETROUTE;

-- Tạo role chỉ đọc các bảng chính của VietRoute
CREATE ROLE vr_read_role;
GRANT SELECT ON vietroute_app.carriers TO vr_read_role;
GRANT SELECT ON vietroute_app.carrier_vehicles TO vr_read_role;
GRANT SELECT ON vietroute_app.carrier_routes TO vr_read_role;
GRANT SELECT ON vietroute_app.carrier_trips TO vr_read_role;

-- Tạo role nhạy cảm có mật khẩu cho phép sửa số điện thoại nhà xe
CREATE ROLE vr_edit_role IDENTIFIED BY "Role#2026";
GRANT UPDATE (phone, description) ON vietroute_app.carriers TO vr_edit_role;

-- Gán cả 2 role cho vr_viewer, nhưng chỉ bật mặc định vr_read_role
GRANT vr_read_role, vr_edit_role TO vr_viewer;
ALTER USER vr_viewer DEFAULT ROLE vr_read_role;
```

Kiểm tra khi `vr_viewer` đăng nhập:

```sql
CONNECT vr_viewer/"VrView#2026"@localhost:1521/PDB_VIETROUTE
SELECT * FROM session_roles;                        -- Chỉ có VR_READ_ROLE
SELECT code, name FROM vietroute_app.carriers;      -- Đọc được

-- Bật role có mật khẩu để sửa dữ liệu
SET ROLE vr_read_role, vr_edit_role IDENTIFIED BY "Role#2026";
SELECT * FROM session_roles;                        -- Có cả 2 role

-- Tắt toàn bộ role trong phiên:
SET ROLE NONE;
SELECT * FROM vietroute_app.carriers;               -- ORA-00942 vì đã tắt role
```

---

## Phần 4. Thực hành DML đơn giản để đi thi (trên dữ liệu VietRoute)

Đăng nhập bằng chủ schema `VIETROUTE_APP` vào PDB của bạn:

```sql
CONNECT vietroute_app/<mat_khau_app>@localhost:1521/PDB_VIETROUTE
SET LINESIZE 200 PAGESIZE 50
```

### 4.1 Truy vấn dữ liệu (`SELECT`, `JOIN`, `GROUP BY`, `HAVING`, `FETCH FIRST`)

```sql
-- 1. Xem danh sách nhà xe đang hoạt động
SELECT id, code, name, phone
  FROM carriers
 WHERE active = TRUE
 ORDER BY id;

-- 2. Đếm số xe và tổng số ghế của từng nhà xe (JOIN + GROUP BY + HAVING)
SELECT c.code, c.name,
       COUNT(v.id) AS so_xe,
       SUM(v.capacity) AS tong_ghe
  FROM carriers c
  LEFT JOIN carrier_vehicles v ON v.carrier_id = c.id
 GROUP BY c.code, c.name
HAVING COUNT(v.id) >= 1
 ORDER BY tong_ghe DESC NULLS LAST;

-- 3. Top 5 chuyến có giá vé cơ bản cao nhất (Oracle 12c+ dùng FETCH FIRST)
SELECT code, name_vi, plate_number, base_fare, status
  FROM carrier_trips
 ORDER BY base_fare DESC
 FETCH FIRST 5 ROWS ONLY;
```

### 4.2 Thêm dữ liệu (`INSERT`) với Sequence & Subquery

Ta thêm 1 nhà xe thử nghiệm (`TESTBUS`) và 1 xe (`29B-999.99`) để thực hành trọn bộ `INSERT → UPDATE → DELETE` mà **không đụng vào 7 nhà xe gốc**:

```sql
-- 1. Thêm 1 nhà xe mới (lấy scope_id từ sequence carrier_scope_ids)
INSERT INTO carriers (
    scope_id, code, name, phone, description,
    scope_code, scope_name_vi, scope_name_en
) VALUES (
    carrier_scope_ids.NEXTVAL,
    'TESTBUS',
    'Nha xe Thu nghiem',
    '02439998888',
    'Du lieu thuc hanh DML Oracle',
    'CARRIER_TESTBUS',
    'Nha xe Thu nghiem',
    'Test Bus Carrier'
);

-- 2. Thêm 1 xe thuộc nhà xe TESTBUS (lấy carrier_id, scope_id từ carriers và vehicle_type_id từ category)
INSERT INTO carrier_vehicles (
    carrier_id, scope_id, code, plate_number, vehicle_type_id, capacity
) VALUES (
    (SELECT id FROM carriers WHERE code = 'TESTBUS'),
    (SELECT scope_id FROM carriers WHERE code = 'TESTBUS'),
    'TBXE01',
    '29B-999.99',
    (SELECT id FROM category WHERE ref_type = 'VEHICLE_TYPE' AND ROWNUM = 1),
    34
);

COMMIT;

-- Kiểm tra lại kết quả vừa thêm
SELECT c.code AS ma_nha_xe, v.code AS ma_xe, v.plate_number, v.capacity
  FROM carriers c
  JOIN carrier_vehicles v ON v.carrier_id = c.id
 WHERE c.code = 'TESTBUS';
```

### 4.3 Cập nhật dữ liệu (`UPDATE`) và thí nghiệm "quên WHERE"

```sql
-- 1. Sửa 1 cột theo điều kiện
UPDATE carriers
   SET phone = '02437776666',
       description = 'Da cap nhat so hotline'
 WHERE code = 'TESTBUS';

-- 2. Tăng sức chứa xe thêm 2 chỗ
UPDATE carrier_vehicles
   SET capacity = capacity + 2
 WHERE code = 'TBXE01';

COMMIT;

-- 3. Thí nghiệm "quên WHERE" và cứu nguy bằng ROLLBACK
UPDATE carriers SET phone = '0000000000';
SELECT code, phone FROM carriers;        -- Toàn bộ bị đổi thành 0000000000!
ROLLBACK;
SELECT code, phone FROM carriers;        -- Trở lại bình thường như trước khi UPDATE!
```

### 4.4 Cố tình gây 4 lỗi ràng buộc kinh điển khi thi

Khi thầy hỏi *"Nếu vi phạm khóa ngoại / trùng mã / thiếu NOT NULL thì Oracle báo mã lỗi gì?"*, hãy nhớ 4 mã lỗi sau:

```sql
-- 1. ORA-00001: Vi phạm ràng buộc UNIQUE (trùng mã nhà xe TESTBUS)
INSERT INTO carriers (scope_id, code, name, phone, scope_code, scope_name_vi, scope_name_en)
VALUES (carrier_scope_ids.NEXTVAL, 'TESTBUS', 'Trung ma', '0900000000', 'CARRIER_DUP', 'Trung', 'Dup');

-- 2. ORA-01400: Chèn NULL vào cột NOT NULL (thiếu cột phone, name...)
INSERT INTO carriers (scope_id, code) VALUES (carrier_scope_ids.NEXTVAL, 'NULLBUS');

-- 3. ORA-02291: Khóa ngoại - bản ghi cha không tồn tại (carrier_id = 999999 không có)
INSERT INTO carrier_vehicles (carrier_id, scope_id, code, plate_number, vehicle_type_id, capacity)
VALUES (999999, 999999, 'ERRXE01', '29B-111.11', 1, 29);

-- 4. ORA-02292: Khóa ngoại - xóa cha khi đang còn bản ghi con (nếu có FK trỏ về)
-- (Với schema VietRoute có khóa logic/FK, luôn xóa bản ghi con ở carrier_vehicles trước rồi mới xóa ở carriers)
```

### 4.5 Xóa dữ liệu (`DELETE`) đúng thứ tự & Giao dịch (`SAVEPOINT`, `ROLLBACK`)

```sql
-- Thực hành SAVEPOINT
SAVEPOINT truoc_khi_xoa;
DELETE FROM carrier_vehicles WHERE code = 'TBXE01';
SELECT COUNT(*) FROM carrier_vehicles WHERE code = 'TBXE01';  -- = 0

ROLLBACK TO truoc_khi_xoa;
SELECT COUNT(*) FROM carrier_vehicles WHERE code = 'TBXE01';  -- = 1 (khôi phục lại!)

-- Xóa thật đúng thứ tự: con (carrier_vehicles) trước -> cha (carriers) sau
DELETE FROM carrier_vehicles WHERE code = 'TBXE01';
DELETE FROM carriers WHERE code = 'TESTBUS';
COMMIT;
```

> **Phân biệt `DELETE` vs `TRUNCATE` (câu hỏi thi phổ biến):**
> - `DELETE FROM ten_bang [WHERE ...]`: là lệnh **DML**, xóa từng dòng, có hỗ trợ `WHERE`, ghi vào Undo/Redo nên **`ROLLBACK` được**.
> - `TRUNCATE TABLE ten_bang`: là lệnh **DDL**, xóa sạch toàn bộ bảng, **tự động `COMMIT` ngầm**, **không `ROLLBACK` được**.

---

## Phần 5. Bộ câu hỏi vấn đáp tủ & Kịch bản dọn dẹp

### 23 câu trả lời ngắn gọn chuẩn ý chấm điểm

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

### Script dọn dẹp tài khoản thực hành (giữ nguyên Web VietRoute)

Sau khi học/thi thử xong, nếu chỉ muốn xóa 2 user thực hành và 2 role thực hành mà **vẫn giữ nguyên `VIETROUTE_APP` và dữ liệu web**:

```sql
CONNECT / AS SYSDBA
ALTER SESSION SET CONTAINER = PDB_VIETROUTE;

DROP ROLE vr_read_role;
DROP ROLE vr_edit_role;
DROP USER vr_dev CASCADE;
DROP USER vr_viewer CASCADE;
```

Chỉ chạy từng lệnh cho user/role thực sự có; lỗi `ORA-01918` hoặc `ORA-01919` nghĩa là user/role đó không tồn tại. Nếu đã tạo `VR_REPORT` ở Bước 5 và muốn dọn luôn thì kiểm object trước rồi xóa riêng user thực hành này. Phần trên giữ `VIETROUTE_APP` và `VIETROUTE_TBS` để web tiếp tục dùng.

### Dọn toàn bộ schema ứng dụng và tablespace để gõ lại

Đây là nhánh **làm lại bài trên Oracle local học tập**, xóa dữ liệu `VIETROUTE_APP` và cả datafile của `VIETROUTE_TBS`. Các lệnh `DROP` là DDL, không thể dùng `ROLLBACK` để lấy lại dữ liệu. Nếu còn cần dữ liệu thì xuất Data Pump/backup và kiểm khả năng phục hồi trước. Không chạy nhánh này trên DB đang phục vụ ứng dụng thật. Hướng dẫn chỉ mô tả thao tác; chưa có lệnh xóa nào được chạy trên máy bạn.

**1. Dừng kết nối và kiểm đúng PDB.** Stop web trong IntelliJ/Tomcat, đóng các connection `VIETROUTE_APP`/user thực hành ở SQL Developer và SQL*Plus. Mở session quản trị:

```sql
CONNECT / AS SYSDBA
ALTER SESSION SET CONTAINER = PDB_VIETROUTE;
SHOW CON_NAME
SHOW USER

SELECT sid, serial#, username, status, program
  FROM v$session
 WHERE con_id = SYS_CONTEXT('USERENV', 'CON_ID')
   AND username IN ('VIETROUTE_APP', 'VR_DEV', 'VR_VIEWER', 'VR_REPORT');
```

Chỉ tiếp tục khi đúng `PDB_VIETROUTE` và đã đóng các phiên cần xóa. `ORA-01940` khi `DROP USER` nghĩa là còn phiên kết nối; quay lại đóng app/công cụ đang giữ kết nối, không chạy lại `DROP` liên tục.

**2. Kiểm phạm vi trước khi xóa.** Không suy rằng tablespace chỉ có dữ liệu của `VIETROUTE_APP` vì tên là `VIETROUTE_TBS`:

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

```sql
DROP USER VIETROUTE_APP CASCADE;
```

```sql
-- Tùy chọn: chỉ chạy với user thực hành có tồn tại và cần xóa
DROP USER VR_DEV CASCADE;
DROP USER VR_VIEWER CASCADE;
DROP USER VR_REPORT CASCADE;
```

`CASCADE` xóa object thuộc user, kể cả object nằm ở tablespace khác; không chỉ xóa phần ở `VIETROUTE_TBS`. Lệnh này không tự xóa tablespace và không tự xóa các role. Dọn `VR_READ_ROLE`/`VR_EDIT_ROLE` riêng theo mục trước nếu đã tạo và không cần giữ. Tham khảo [Oracle DROP USER](https://docs.oracle.com/en/database/oracle/oracle-database/26/sqlrf/DROP-USER.html).

**4. Tách tài khoản cần giữ khỏi default `VIETROUTE_TBS`.** Nếu truy vấn bước 2 xác nhận tablespace thường `USERS` tồn tại trong chính PDB này, dùng nó làm default mới cho `VR_ADMIN`:

```sql
ALTER USER VR_ADMIN DEFAULT TABLESPACE USERS;
```

Chỉ chạy khi `VR_ADMIN` tồn tại. Với user khác cần giữ đang có default `VIETROUTE_TBS`, chọn tablespace đích hợp lệ và xử lý tương tự; nếu có object thì còn phải di chuyển object trước. Nếu `DEFAULT_PERMANENT_TABLESPACE` của PDB đang là `VIETROUTE_TBS`, đổi default của PDB sang `USERS` sau khi kiểm tablespace đích:

```sql
-- Chỉ chạy khi default permanent tablespace hiện tại thực sự là VIETROUTE_TBS
ALTER DATABASE DEFAULT TABLESPACE USERS;
```

Nếu không có `USERS`, chọn/tạo một tablespace thường khác theo cấu hình của bạn rồi thay tên đích; không gõ hai lệnh trên nguyên xi. Không tự chuyển dữ liệu hoặc xóa tài khoản khác để vượt lỗi.

**5. Kiểm lại rồi xóa tablespace và datafile.** Chạy lại ba truy vấn sau; chỉ tiếp tục khi không còn segment cần giữ, không còn user dùng default `VIETROUTE_TBS`, và PDB không dùng nó làm default:

```sql
SELECT owner, segment_name, segment_type
  FROM dba_segments WHERE tablespace_name = 'VIETROUTE_TBS';
SELECT username FROM dba_users WHERE default_tablespace = 'VIETROUTE_TBS';
SELECT property_name, property_value
  FROM database_properties WHERE property_value = 'VIETROUTE_TBS';
```

Sau khi các điều kiện trên đã đạt, gõ bằng session quản trị trong `PDB_VIETROUTE`:

```sql
DROP TABLESPACE VIETROUTE_TBS INCLUDING CONTENTS AND DATAFILES;
```

`INCLUDING CONTENTS` xóa nội dung; `AND DATAFILES` yêu cầu Oracle xóa cả file vật lý trên máy chủ. Không xóa `.dbf` bằng File Explorer trước. Nếu Oracle báo phụ thuộc/ràng buộc thì kiểm đối tượng liên quan; không thêm `CASCADE CONSTRAINTS` để bỏ qua dữ liệu của schema khác. Nếu hệ điều hành không xóa được file, kiểm alert log và đường dẫn đã ghi ở bước 2, không suy rằng thông báo xóa tablespace bảo đảm mọi file đã biến mất. Tham khảo [Oracle quản lý và xóa tablespace](https://docs.oracle.com/en/database/oracle/oracle-database/26/admin/managing-tablespaces.html).

**6. Xác nhận và gõ lại từ đầu.**

```sql
SELECT username FROM dba_users WHERE username = 'VIETROUTE_APP';
SELECT tablespace_name FROM dba_tablespaces WHERE tablespace_name = 'VIETROUTE_TBS';
SELECT file_name FROM dba_data_files WHERE tablespace_name = 'VIETROUTE_TBS';
SELECT username, account_status, default_tablespace
  FROM dba_users WHERE username = 'VR_ADMIN';
```

Ba truy vấn đầu không có dòng; `VR_ADMIN` vẫn có nếu trước đó tồn tại. PDB và dịch vụ Oracle vẫn được giữ. Quay về **Bước 2** tạo `VIETROUTE_TBS` → tạo `VIETROUTE_APP`/grant/quota → kiểm đăng nhập → **Bước 4** cấu hình `.env.oracle.local`, bật đủ bốn cờ init và Run. Không cần tạo lại PDB và không chép history/bảng cũ vào schema mới. Sau khi app khởi tạo thành công, kiểm bảng/history/dữ liệu rồi tắt cờ init như hướng dẫn.
