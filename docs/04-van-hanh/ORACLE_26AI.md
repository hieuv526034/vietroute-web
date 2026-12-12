# Sổ tay Quản trị Hệ Cơ sở dữ liệu Oracle 26ai (A–Z cho Môn học & Thực hành VietRoute)

Tài liệu này là hướng dẫn thực hành và ôn tập **Quản trị Hệ Cơ sở dữ liệu Oracle** trên **Oracle Database 26ai Free**. User/schema ứng dụng thống nhất là **`VIETROUTE_APP`**, tách khỏi tài khoản `VR_ADMIN`. Các ví dụ dưới đây dùng `FREEPDB1`; với PDB học hiện tại `PDB_VIETROUTE`, thay tên container/service tương ứng ở toàn bộ lệnh. Xem [hướng dẫn thi Oracle](THUC_HANH_THI_ORACLE_VIETROUTE.md) để làm theo bộ tên `PDB_VIETROUTE` / `VIETROUTE_TBS` / `VIETROUTE_APP`. Số bảng và dữ liệu phải kiểm sau khi khởi tạo, không suy từ ví dụ trong tài liệu.

> **Trạng thái trong VietRoute:** Ứng dụng hỗ trợ chạy song song cả **PostgreSQL** và **Oracle Database 26ai** (`ojdbc17`, `OracleDialect`, `src/main/resources/database/oracle.properties`, `OracleJdbcDialect`, bộ migration riêng `src/main/resources/db/migration/oracle/*`, kiểm thử `OracleIntegrationTest`). Chuyển đổi DB qua `VIETROUTE_DB_VENDOR=postgresql|oracle` trong `.env` local.

---

## 1. Kiến trúc Oracle Database & Instance (Câu tủ vấn đáp)

Trong Oracle, cần phân biệt rạch ròi **2 khái niệm**:

- **Oracle Instance** = **Bộ nhớ (Memory: SGA + PGA)** + **Các tiến trình nền (Background Processes)**. Instance chỉ tồn tại trên RAM khi dịch vụ chạy (`OracleServiceFREE`).
- **Oracle Database** = **Tập các file vật lý trên ổ đĩa**: Datafiles (`.dbf`), Control Files (`.ctl`), Online Redo Log Files (`.log`), cùng các file hỗ trợ như `SPFILE`/`PFILE`, Password File, Archived Redo Logs.

### Sơ đồ thành phần chính

| Nhóm | Thành phần | Vai trò cốt lõi (nhớ để trả lời vấn đáp) |
|---|---|---|
| **Memory (SGA - dùng chung)** | `Database Buffer Cache` | Lưu bản sao các data block đọc từ đĩa để tăng tốc truy vấn và ghi trì hoãn (dirty buffer). |
| | `Shared Pool` | Gồm **Library Cache** (lưu SQL execution plan đã parse để tái sử dụng) và **Data Dictionary Cache** (lưu metadata bảng, user, quyền). |
| | `Redo Log Buffer` | Bộ đệm vòng ghi mọi thay đổi (INSERT/UPDATE/DELETE/DDL) trước khi ghi xuống đĩa phục vụ Recovery. |
| | `Large Pool` / `Java Pool` / `Streams Pool` | Phục vụ RMAN backup, Shared Server, truy vấn song song. |
| **Memory (PGA - riêng từng session)** | `Sort Area`, `Hash Area`, `Session Memory` | Bộ nhớ riêng cho từng server process để `ORDER BY`, `GROUP BY`, `HASH JOIN`, lưu biến phiên. |
| **Background Processes** | `DBWn` (Database Writer) | Ghi các dirty block từ Buffer Cache xuống Datafile (khi checkpoint, đầy cache, tablespace offline...). |
| | `LGWR` (Log Writer) | Ghi Redo Log Buffer xuống Online Redo Log **ngay khi `COMMIT`** (đảm bảo tính Durability của ACID). |
| | `CKPT` (Checkpoint) | Cập nhật SCN (System Change Number) vào header của Datafile và Control File để rút ngắn thời gian khôi phục. |
| | `SMON` (System Monitor) | Tự động **Instance Recovery** khi khởi động lại sau crash; dọn temporary segment. |
| | `PMON` / `CLMN` (Process Monitor) | Dọn tài nguyên, rollback transaction và nhả khóa khi session client bị ngắt bất ngờ; đăng ký service với Listener. |
| | `ARCn` (Archiver) | Sao chép Online Redo Log đầy sang Archived Redo Log (chỉ chạy khi bật `ARCHIVELOG`). |
| **Storage Logic → Vật lý** | `Database` → `Tablespace` → `Segment` → `Extent` → `Data Block` | 1 Tablespace gồm ≥ 1 Datafile vật lý; 1 bảng/index là 1 Segment gồm nhiều Extent; mỗi Extent gồm nhiều Data Block liên tiếp. |
| **Multitenant (CDB/PDB)** | `CDB$ROOT` (`FREE`) | Container gốc chứa metadata hệ thống, Common User (`C##...`), Control File, Redo Log, `SPFILE`. Không tạo bảng nghiệp vụ ở đây. |
| | `PDB$SEED` | Khuôn mẫu chỉ đọc (`READ ONLY`) dùng để tạo nhanh PDB mới. |
| | `PDB` (`FREEPDB1`, `PDB_CLONE`, `PDB_NEW`) | Database độc lập chứa tablespace, local user, role, bảng và dữ liệu riêng của từng ứng dụng. |
| **Network** | `TNS Listener` (`OracleOraDB23Home1TNSListener`, cổng `1521`) | Lắng nghe kết nối mạng, định tuyến theo **Service Name** (`FREEPDB1`). |

### Bộ lệnh kiểm tra Instance, Memory, Process & File thực tế trên máy

Chạy bằng `sqlplus / as sysdba`:

```sql
SET LINESIZE 180 PAGESIZE 60

-- 1. Thông tin Instance (tên instance, phiên bản, trạng thái OPEN)
SELECT instance_name, host_name, version_full, status, database_status, startup_time
  FROM v$instance;

-- 2. Thông tin Database (CDB, chế độ mở, chế độ ARCHIVELOG)
SELECT name, db_unique_name, open_mode, log_mode, cdb
  FROM v$database;

-- 3. Danh sách các Pluggable Database (PDB) và trạng thái
SHOW CON_NAME;
SHOW PDBS;
SELECT con_id, name, open_mode, restricted FROM v$pdbs ORDER BY con_id;

-- 4. Kiểm tra bộ nhớ SGA và PGA của Instance
SHOW SGA;
SELECT name, ROUND(bytes / 1024 / 1024, 2) AS size_mb FROM v$sgainfo;
SELECT name, ROUND(value / 1024 / 1024, 2) AS size_mb
  FROM v$pgastat
 WHERE unit = 'bytes';

-- 5. Xem các Background Processes đang chạy (DBW0, LGWR, CKPT, SMON, PMON...)
SELECT name, description
  FROM v$bgprocess
 WHERE paddr <> HEXTORAW('00')
 ORDER BY name;

-- 6. Xem Control Files, Online Redo Logs và SPFILE
SELECT name, status FROM v$controlfile;
SELECT l.group#, l.bytes / 1024 / 1024 AS size_mb, l.status, lf.member
  FROM v$log l
  JOIN v$logfile lf ON lf.group# = l.group#
 ORDER BY l.group#;
SHOW PARAMETER spfile;
SHOW PARAMETER memory;
SHOW PARAMETER sga_target;
SHOW PARAMETER pga_aggregate_target;
```

Kiểm tra dịch vụ Windows & TNS Listener trên PowerShell:

```powershell
Get-Service OracleServiceFREE, OracleOraDB23Home1TNSListener
lsnrctl status
lsnrctl services
```

---

## 2. Khởi động, Tắt Instance & Quản lý PDB

### 3 giai đoạn khởi động Instance (`STARTUP`)

1. **`STARTUP NOMOUNT`**: đọc `SPFILE`/`PFILE`, cấp phát SGA, khởi chạy Background Processes. Chưa mở Control File (dùng khi tạo DB mới hoặc phục hồi Control File).
2. **`STARTUP MOUNT`**: mở Control File, biết vị trí Datafile và Redo Log nhưng chưa mở cho user truy cập (dùng khi đổi `ARCHIVELOG`, đổi tên datafile, full recovery).
3. **`STARTUP OPEN`** (mặc định của `STARTUP`): mở toàn bộ Datafile và Online Redo Log; nếu lần trước tắt đột ngột, `SMON` tự động chạy Instance Recovery.

### 4 chế độ tắt Instance (`SHUTDOWN`)

| Chế độ | Chờ session cũ? | Chờ transaction đang chạy? | Cần Instance Recovery khi bật lại? | Khi nào dùng? |
|---|---|---|---|---|
| `SHUTDOWN NORMAL` | Có (không cho kết nối mới) | Có | Không | Rất hiếm dùng vì bị treo nếu còn 1 user quên thoát. |
| `SHUTDOWN TRANSACTIONAL` | Không (ngắt ngay khi xong giao dịch) | Có | Không | Bảo trì êm ái, không cắt ngang giao dịch đang dở. |
| `SHUTDOWN IMMEDIATE` | Không (rollback giao dịch chưa commit) | Không | Không | **Dùng phổ biến nhất** khi bảo trì/restart. |
| `SHUTDOWN ABORT` | Không (rút điện tức thì) | Không | **Có** (`SMON` tự phục hồi) | Chỉ dùng khẩn cấp khi `IMMEDIATE` bị treo. |

### Quản trị Pluggable Database (PDB)

```sql
-- Chuyển ngữ cảnh giữa CDB$ROOT và PDB
ALTER SESSION SET CONTAINER = CDB$ROOT;
ALTER SESSION SET CONTAINER = FREEPDB1;

-- Đóng / Mở một PDB (chạy ở CDB$ROOT)
ALTER PLUGGABLE DATABASE FREEPDB1 CLOSE IMMEDIATE;
ALTER PLUGGABLE DATABASE FREEPDB1 OPEN READ ONLY;
ALTER PLUGGABLE DATABASE FREEPDB1 CLOSE IMMEDIATE;
ALTER PLUGGABLE DATABASE FREEPDB1 OPEN READ WRITE;

-- Lưu trạng thái để FREEPDB1 tự mở READ WRITE sau mỗi lần khởi động lại Instance
ALTER PLUGGABLE DATABASE FREEPDB1 SAVE STATE;

-- Xem danh sách PDB đã lưu trạng thái
SELECT con_name, state FROM dba_pdb_saved_states;

-- Tạo một PDB mới từ PDB$SEED (ví dụ thực hành tạo PDB học tập)
CREATE PLUGGABLE DATABASE PDB_LAB
  ADMIN USER lab_admin IDENTIFIED BY "<MAT_KHAU_LAB>"
  ROLES = (DBA)
  FILE_NAME_CONVERT = (
    'C:\app\ZimJi\product\26ai\oradata\FREE\pdbseed\',
    'C:\app\ZimJi\product\26ai\oradata\FREE\pdb_lab\'
  );
ALTER PLUGGABLE DATABASE PDB_LAB OPEN READ WRITE;

-- Clone một PDB sẵn có (ví dụ nhân bản FREEPDB1)
CREATE PLUGGABLE DATABASE PDB_LAB_CLONE FROM FREEPDB1
  FILE_NAME_CONVERT = (
    'C:\app\ZimJi\product\26ai\oradata\FREE\FREEPDB1\',
    'C:\app\ZimJi\product\26ai\oradata\FREE\pdb_lab_clone\'
  );

-- Xóa PDB thực hành (phải CLOSE trước)
ALTER PLUGGABLE DATABASE PDB_LAB CLOSE IMMEDIATE;
DROP PLUGGABLE DATABASE PDB_LAB INCLUDING DATAFILES;
```

---

## 3. Quản trị Storage: Tablespace, Datafile & Quota

Mọi thao tác quản trị Tablespace cho ứng dụng đều thực hiện **trong đúng PDB** (`ALTER SESSION SET CONTAINER = FREEPDB1;`).

### Tạo, mở rộng, thay đổi trạng thái & xóa Tablespace

```sql
ALTER SESSION SET CONTAINER = FREEPDB1;

-- 1. Tạo Permanent Tablespace (tự động mở rộng)
CREATE TABLESPACE VIETROUTE_TBS
  DATAFILE 'C:\app\ZimJi\product\26ai\oradata\FREE\FREEPDB1\vietroute_tbs01.dbf'
  SIZE 50M AUTOEXTEND ON NEXT 10M MAXSIZE 2G
  EXTENT MANAGEMENT LOCAL AUTOALLOCATE
  SEGMENT SPACE MANAGEMENT AUTO;

-- 2. Thêm Datafile thứ 2 vào Tablespace khi cần mở rộng dung lượng
ALTER TABLESPACE VIETROUTE_TBS
  ADD DATAFILE 'C:\app\ZimJi\product\26ai\oradata\FREE\FREEPDB1\vietroute_tbs02.dbf'
  SIZE 50M AUTOEXTEND ON NEXT 10M MAXSIZE 2G;

-- 3. Resize trực tiếp một Datafile
ALTER DATABASE DATAFILE 'C:\app\ZimJi\product\26ai\oradata\FREE\FREEPDB1\vietroute_tbs01.dbf'
  RESIZE 100M;

-- 4. Tạo Temporary Tablespace riêng (phục vụ SORT / HASH JOIN)
CREATE TEMPORARY TABLESPACE VIETROUTE_TEMP
  TEMPFILE 'C:\app\ZimJi\product\26ai\oradata\FREE\FREEPDB1\vietroute_temp01.dbf'
  SIZE 50M AUTOEXTEND ON NEXT 10M MAXSIZE 1G;

-- 5. Đổi chế độ READ ONLY / READ WRITE hoặc OFFLINE / ONLINE
ALTER TABLESPACE VIETROUTE_TBS READ ONLY;
ALTER TABLESPACE VIETROUTE_TBS READ WRITE;
ALTER TABLESPACE VIETROUTE_TBS OFFLINE NORMAL;
ALTER TABLESPACE VIETROUTE_TBS ONLINE;

-- 6. Xóa Tablespace thực hành kèm xóa file vật lý
-- DROP TABLESPACE TBS_LAB INCLUDING CONTENTS AND DATAFILES;
```

### Truy vấn giám sát Tablespace, dung lượng trống & Segment lớn nhất

```sql
ALTER SESSION SET CONTAINER = FREEPDB1;

-- Danh sách Tablespace và trạng thái
SELECT tablespace_name, status, contents, extent_management, segment_space_management
  FROM dba_tablespaces
 ORDER BY tablespace_name;

-- Danh sách Datafile, kích thước hiện tại và AUTOEXTEND
SELECT tablespace_name, file_name,
       ROUND(bytes / 1024 / 1024, 2) AS size_mb,
       ROUND(maxbytes / 1024 / 1024, 2) AS max_mb,
       autoextensible
  FROM dba_data_files
 ORDER BY tablespace_name, file_id;

-- Tính % dung lượng đã dùng của từng Tablespace
SELECT df.tablespace_name,
       ROUND(df.total_mb, 2) AS total_mb,
       ROUND(df.total_mb - NVL(fs.free_mb, 0), 2) AS used_mb,
       ROUND(NVL(fs.free_mb, 0), 2) AS free_mb,
       ROUND((df.total_mb - NVL(fs.free_mb, 0)) / df.total_mb * 100, 1) AS used_pct
  FROM (SELECT tablespace_name, SUM(bytes) / 1024 / 1024 AS total_mb
          FROM dba_data_files GROUP BY tablespace_name) df
  LEFT JOIN (SELECT tablespace_name, SUM(bytes) / 1024 / 1024 AS free_mb
               FROM dba_free_space GROUP BY tablespace_name) fs
    ON fs.tablespace_name = df.tablespace_name
 ORDER BY used_pct DESC;

-- Top 10 bảng/index chiếm nhiều dung lượng nhất của VIETROUTE_APP
SELECT segment_name, segment_type, tablespace_name,
       ROUND(bytes / 1024 / 1024, 2) AS size_mb, extents, blocks
  FROM dba_segments
 WHERE owner = 'VIETROUTE_APP'
 ORDER BY bytes DESC
 FETCH FIRST 10 ROWS ONLY;
```

---

## 4. Quản trị Profile (Chính sách mật khẩu & Giới hạn tài nguyên)

Trong đề thi Quản trị Oracle, giảng viên rất hay yêu cầu tạo **Profile** để khóa tài khoản sau N lần nhập sai, giới hạn số phiên đồng thời (`SESSIONS_PER_USER`) hoặc thời gian nhàn rỗi (`IDLE_TIME`).

> **Lưu ý quan trọng:** Các tham số **Password** (`FAILED_LOGIN_ATTEMPTS`, `PASSWORD_LOCK_TIME`, `PASSWORD_LIFE_TIME`...) **luôn có hiệu lực**; còn các tham số **Resource** (`SESSIONS_PER_USER`, `IDLE_TIME`, `CPU_PER_SESSION`) chỉ có hiệu lực khi bật `RESOURCE_LIMIT = TRUE`.

```sql
ALTER SESSION SET CONTAINER = FREEPDB1;

-- Bật kiểm soát Resource Limits
ALTER SYSTEM SET RESOURCE_LIMIT = TRUE SCOPE = BOTH;

-- Tạo Profile bảo mật cho tài khoản ứng dụng/nhân viên
CREATE PROFILE VIETROUTE_SEC_PROFILE LIMIT
  SESSIONS_PER_USER        5       -- Tối đa 5 phiên đồng thời
  IDLE_TIME                30      -- Tự ngắt phiên nếu nhàn rỗi 30 phút
  CONNECT_TIME             480     -- Tối đa 8 giờ/phiên
  FAILED_LOGIN_ATTEMPTS    5       -- Sai 5 lần liên tiếp sẽ khóa
  PASSWORD_LOCK_TIME       1/96    -- Khóa 15 phút (1/96 ngày = 15 phút)
  PASSWORD_LIFE_TIME       90      -- Hết hạn mật khẩu sau 90 ngày
  PASSWORD_GRACE_TIME      7       -- Gia hạn 7 ngày cảnh báo trước khi khóa
  PASSWORD_REUSE_MAX       3       -- Không lặp lại 3 mật khẩu gần nhất
  PASSWORD_REUSE_TIME      UNLIMITED;

-- Gán Profile cho User
ALTER USER VIETROUTE_DEV PROFILE VIETROUTE_SEC_PROFILE;

-- Kiểm tra các thông số của Profile
SELECT profile, resource_name, resource_type, limit
  FROM dba_profiles
 WHERE profile IN ('DEFAULT', 'VIETROUTE_SEC_PROFILE')
 ORDER BY profile, resource_type, resource_name;

-- Đưa về DEFAULT và xóa Profile thực hành khi cần
-- ALTER USER VIETROUTE_DEV PROFILE DEFAULT;
-- DROP PROFILE VIETROUTE_SEC_PROFILE CASCADE;
```

---

## 5. Quản trị User (Common vs Local) & Phân cấp 4 tầng VietRoute

### Phân biệt Common User và Local User (hay bị hỏi)

- **Common User (`C##...`)**: tạo ở `CDB$ROOT`, tên bắt buộc bắt đầu bằng `C##` (theo `COMMON_USER_PREFIX`), tồn tại xuyên suốt CDB và mọi PDB.
- **Local User**: tạo bên trong một PDB cụ thể (như `FREEPDB1`), không cần tiền tố `C##`, chỉ tồn tại trong PDB đó. **Ứng dụng thực tế luôn dùng Local User trong PDB.**
- **User gắn liền với Schema**: tạo user `VIETROUTE_APP` đồng nghĩa tạo schema `VIETROUTE_APP`. Tên định danh không đặt ngoặc kép được Oracle tự chuẩn hóa thành **CHỮ HOA**.

### Phân cấp 4 tầng tài khoản đã triển khai trong `FREEPDB1`

| Cấp | User / Role | Tablespace & Quota | Nguyên tắc quyền tối thiểu (Least Privilege) |
|---|---|---|---|
| **Cấp 0** | `SYS`, `SYSTEM` | `SYSTEM` / `SYSAUX` | Quản trị lõi CDB/PDB, cứu hộ hệ thống. **Tuyệt đối không dùng chạy app.** |
| **Cấp 1** | `VIETROUTE_ADMIN` (`VIETROUTE_ROLE_ADMIN`) | `VIETROUTE_TBS` (`UNLIMITED`) | Quản trị schema dự án: tạo bảng, view, sequence, procedure, trigger, synonym, type. |
| **Cấp 2** | `VIETROUTE_APP` (`VIETROUTE_ROLE_APP`) | `VIETROUTE_TBS` (`UNLIMITED`) | **Tài khoản chạy ứng dụng VietRoute**, sở hữu toàn bộ 22 bảng nghiệp vụ. |
| **Cấp 3** | `VIETROUTE_DEV` (`VIETROUTE_ROLE_APP` + `CREATE SYNONYM`) | `VIETROUTE_TBS` (`500M`) | Tài khoản phát triển/thực hành DDL/DML độc lập, không ảnh hưởng dữ liệu chính. |
| **Cấp 4** | `VIETROUTE_RO` (`VIETROUTE_ROLE_RO`) | `VIETROUTE_TBS` (`0M`) | **Chỉ đọc (Read-Only)**: chỉ có `CREATE SESSION`, không tạo được bảng, chỉ đọc bảng/view được cấp tường minh. |

### Kịch bản SQL tạo mới từ A–Z (dùng để học & tái tạo)

```sql
ALTER SESSION SET CONTAINER = FREEPDB1;

-- Bước 1: Tạo các Role theo từng vai trò
CREATE ROLE VIETROUTE_ROLE_ADMIN;
GRANT CREATE SESSION, CREATE TABLE, CREATE VIEW, CREATE SEQUENCE,
      CREATE PROCEDURE, CREATE TRIGGER, CREATE SYNONYM, CREATE TYPE
  TO VIETROUTE_ROLE_ADMIN;

CREATE ROLE VIETROUTE_ROLE_APP;
GRANT CREATE SESSION, CREATE TABLE, CREATE VIEW, CREATE SEQUENCE,
      CREATE PROCEDURE, CREATE TRIGGER
  TO VIETROUTE_ROLE_APP;

CREATE ROLE VIETROUTE_ROLE_RO;
GRANT CREATE SESSION TO VIETROUTE_ROLE_RO;

-- Bước 2: Tạo User gắn với Tablespace & Quota rõ ràng
CREATE USER VIETROUTE_ADMIN IDENTIFIED BY "<MAT_KHAU_ADMIN>"
  DEFAULT TABLESPACE VIETROUTE_TBS
  TEMPORARY TABLESPACE TEMP
  QUOTA UNLIMITED ON VIETROUTE_TBS;
GRANT VIETROUTE_ROLE_ADMIN TO VIETROUTE_ADMIN;

CREATE USER VIETROUTE_APP IDENTIFIED BY "<MAT_KHAU_APP>"
  DEFAULT TABLESPACE VIETROUTE_TBS
  TEMPORARY TABLESPACE TEMP
  QUOTA UNLIMITED ON VIETROUTE_TBS;
GRANT VIETROUTE_ROLE_APP TO VIETROUTE_APP;

CREATE USER VIETROUTE_DEV IDENTIFIED BY "<MAT_KHAU_DEV>"
  DEFAULT TABLESPACE VIETROUTE_TBS
  TEMPORARY TABLESPACE TEMP
  QUOTA 500M ON VIETROUTE_TBS;
GRANT VIETROUTE_ROLE_APP, CREATE SYNONYM TO VIETROUTE_DEV;

CREATE USER VIETROUTE_RO IDENTIFIED BY "<MAT_KHAU_RO>"
  DEFAULT TABLESPACE VIETROUTE_TBS
  TEMPORARY TABLESPACE TEMP
  QUOTA 0 ON VIETROUTE_TBS;
GRANT VIETROUTE_ROLE_RO TO VIETROUTE_RO;
```

### Vòng đời quản trị tài khoản (`ALTER USER` / `DROP USER`)

```sql
ALTER SESSION SET CONTAINER = FREEPDB1;

-- Đổi mật khẩu
ALTER USER VIETROUTE_DEV IDENTIFIED BY "<MAT_KHAU_MOI>";

-- Bắt buộc người dùng phải đổi mật khẩu ở lần đăng nhập kế tiếp
ALTER USER VIETROUTE_DEV PASSWORD EXPIRE;

-- Khóa / Mở khóa tài khoản
ALTER USER VIETROUTE_DEV ACCOUNT LOCK;
ALTER USER VIETROUTE_DEV ACCOUNT UNLOCK;

-- Tăng/giảm Quota trên Tablespace
ALTER USER VIETROUTE_DEV QUOTA 200M ON VIETROUTE_TBS;

-- Xóa tài khoản (thêm CASCADE nếu user đã sở hữu bảng/đối tượng)
-- DROP USER <TEN_USER> CASCADE;
```

---

## 6. Quản trị Quyền (Privileges), Role (RBAC) & Synonym

### Điểm cực kỳ hay bị hỏi: `WITH ADMIN OPTION` vs `WITH GRANT OPTION`

| Tiêu chí | System Privilege (`WITH ADMIN OPTION`) | Object Privilege (`WITH GRANT OPTION`) |
|---|---|---|
| Áp dụng cho | Quyền hệ thống (`CREATE SESSION`, `CREATE TABLE`, `CREATE VIEW`, `ROLE`) | Quyền trên đối tượng cụ thể (`SELECT`, `INSERT`, `UPDATE`, `DELETE`, `EXECUTE` trên bảng/view/sequence) |
| Ví dụ | `GRANT CREATE TABLE TO A WITH ADMIN OPTION;` | `GRANT SELECT ON VIETROUTE_APP.CARRIERS TO A WITH GRANT OPTION;` |
| Nếu A cấp tiếp cho B, sau đó DBA `REVOKE` từ A | **B VẪN GIỮ QUYỀN** (không thu hồi dây chuyền) | **B BỊ THU HỒI THEO** (**Cascade Revoke** — thu hồi dây chuyền) |

### Thực hành cấp quyền Object, View che cột nhạy cảm & Synonym trên dữ liệu thật `VIETROUTE_APP`

```sql
ALTER SESSION SET CONTAINER = FREEPDB1;

-- 1. Cấp quyền đọc các bảng nghiệp vụ của VIETROUTE_APP cho role VIETROUTE_ROLE_RO
GRANT SELECT ON VIETROUTE_APP.CARRIERS TO VIETROUTE_ROLE_RO;
GRANT SELECT ON VIETROUTE_APP.CARRIER_ROUTES TO VIETROUTE_ROLE_RO;
GRANT SELECT ON VIETROUTE_APP.CARRIER_TRIPS TO VIETROUTE_ROLE_RO;
GRANT SELECT ON VIETROUTE_APP.BOOKINGS TO VIETROUTE_ROLE_RO;
GRANT SELECT ON VIETROUTE_APP.CATEGORY TO VIETROUTE_ROLE_RO;

-- 2. Cấp quyền sửa có giới hạn cột (Column-level Privilege) cho VIETROUTE_DEV
GRANT SELECT, UPDATE (operation_note) ON VIETROUTE_APP.CARRIER_TRIPS TO VIETROUTE_DEV;

-- 3. Tạo View che cột nhạy cảm (ẩn password_hash, previous_password_hash trên auth_users)
CREATE OR REPLACE VIEW VIETROUTE_APP.V_PUBLIC_USERS AS
SELECT id, username, display_name, email, active, created_at
  FROM VIETROUTE_APP.AUTH_USERS
 WHERE id > 0 AND NOT deleted;

GRANT SELECT ON VIETROUTE_APP.V_PUBLIC_USERS TO VIETROUTE_ROLE_RO;

-- 4. Tạo Synonym để VIETROUTE_RO truy vấn không cần ghi tiền tố VIETROUTE_APP.
CREATE OR REPLACE SYNONYM VIETROUTE_RO.CARRIERS FOR VIETROUTE_APP.CARRIERS;
CREATE OR REPLACE SYNONYM VIETROUTE_RO.BOOKINGS FOR VIETROUTE_APP.BOOKINGS;
CREATE OR REPLACE SYNONYM VIETROUTE_RO.V_PUBLIC_USERS FOR VIETROUTE_APP.V_PUBLIC_USERS;

-- 5. Quản lý Role có mật khẩu hoặc Role không tự bật (Non-Default Role)
-- CREATE ROLE ROLE_REPORT IDENTIFIED BY "<MAT_KHAU_ROLE>";
-- ALTER USER VIETROUTE_DEV DEFAULT ROLE VIETROUTE_ROLE_APP;
-- Khi user đăng nhập muốn bật thêm role: SET ROLE ROLE_REPORT IDENTIFIED BY "<MAT_KHAU_ROLE>";

-- 6. Thu hồi quyền
-- REVOKE UPDATE ON VIETROUTE_APP.CARRIER_TRIPS FROM VIETROUTE_DEV;
-- REVOKE SELECT ON VIETROUTE_APP.BOOKINGS FROM VIETROUTE_ROLE_RO;
```

### Bộ truy vấn Data Dictionary để kiểm tra quyền (học thuộc 6 view này)

```sql
ALTER SESSION SET CONTAINER = FREEPDB1;

-- 1. Kiểm tra danh sách User, trạng thái, tablespace, profile
SELECT username, account_status, default_tablespace, profile, lock_date, expiry_date
  FROM dba_users
 WHERE username LIKE 'VIETROUTE%'
 ORDER BY username;

-- 2. Kiểm tra Role đã cấp cho User
SELECT grantee, granted_role, admin_option, default_role
  FROM dba_role_privs
 WHERE grantee LIKE 'VIETROUTE%'
 ORDER BY grantee, granted_role;

-- 3. Kiểm tra System Privileges cấp trực tiếp cho User hoặc cho Role
SELECT grantee, privilege, admin_option
  FROM dba_sys_privs
 WHERE grantee LIKE 'VIETROUTE%'
 ORDER BY grantee, privilege;

-- 4. Kiểm tra System Privileges bên trong từng Role
SELECT role, privilege, admin_option
  FROM role_sys_privs
 WHERE role LIKE 'VIETROUTE%'
 ORDER BY role, privilege;

-- 5. Kiểm tra Object Privileges trên bảng/view
SELECT grantee, owner, table_name, privilege, grantable
  FROM dba_tab_privs
 WHERE grantee LIKE 'VIETROUTE%' OR grantee = 'VIETROUTE_APP' OR owner = 'VIETROUTE_APP'
 ORDER BY grantee, table_name, privilege;

-- 6. Kiểm tra Quota của User trên Tablespace
SELECT tablespace_name, username,
       ROUND(bytes / 1024 / 1024, 2) AS used_mb,
       CASE WHEN max_bytes = -1 THEN 'UNLIMITED' ELSE TO_CHAR(ROUND(max_bytes / 1024 / 1024, 2)) || ' MB' END AS quota
  FROM dba_ts_quotas
 WHERE username LIKE 'VIETROUTE%'
 ORDER BY username;

-- 7. Khi đang đăng nhập bằng chính user thường (ví dụ VIETROUTE_RO), tự kiểm quyền hiện có:
SELECT USER, SYS_CONTEXT('USERENV', 'CON_NAME') AS pdb_name FROM DUAL;
SELECT * FROM session_roles;
SELECT * FROM session_privs;
```

---

## 7. Quản trị Session, Transaction, Lock & Concurrency

```sql
ALTER SESSION SET CONTAINER = FREEPDB1;

-- 1. Xem các phiên người dùng đang kết nối vào FREEPDB1
SELECT sid, serial#, username, status, machine, program, sql_id, logon_time
  FROM v$session
 WHERE username IS NOT NULL
 ORDER BY logon_time DESC;

-- 2. Phát hiện phiên đang bị chặn (blocking session) do khóa hàng/bảng
SELECT blocking_session, sid AS waiting_session, serial#, username, event, seconds_in_wait
  FROM v$session
 WHERE blocking_session IS NOT NULL;

-- 3. Xem chi tiết các khóa đang giữ (TM = Table DML lock, TX = Row Transaction lock)
SELECT s.sid, s.serial#, s.username, l.type, l.lmode, l.request, l.block
  FROM v$lock l
  JOIN v$session s ON s.sid = l.sid
 WHERE s.username IS NOT NULL
 ORDER BY l.block DESC, s.sid;

-- 4. Ngắt một phiên bị treo hoặc đang giữ khóa (thay sid, serial# thực tế)
-- ALTER SYSTEM KILL SESSION '123,45678' IMMEDIATE;
```

### Kịch bản thực hành Transaction & Lock (chạy trên 2 cửa sổ `sqlplus VIETROUTE_APP@localhost:1521/FREEPDB1`)

- **Cửa sổ 1:**
  ```sql
  SELECT id, code, operation_note FROM carrier_trips WHERE ROWNUM = 1 FOR UPDATE;
  SAVEPOINT sp1;
  UPDATE carrier_trips SET operation_note = 'Đang thử nghiệm khóa hàng' WHERE ROWNUM = 1;
  -- Chưa COMMIT!
  ```
- **Cửa sổ 2:**
  ```sql
  -- Thử khóa cùng dòng với NOWAIT → nhận ngay ORA-00054 (resource busy)
  SELECT id, code FROM carrier_trips WHERE ROWNUM = 1 FOR UPDATE NOWAIT;
  ```
- **Cửa sổ 1:** gõ `ROLLBACK TO sp1;` rồi `ROLLBACK;` để trả lại dữ liệu sạch.

---

## 8. Backup, Recovery, ARCHIVELOG, Data Pump & RMAN

### Kiểm tra & bật chế độ `ARCHIVELOG` (bắt buộc cho Hot Backup & Point-in-Time Recovery)

```sql
-- Kiểm tra chế độ hiện tại (ở CDB$ROOT)
ARCHIVE LOG LIST;
SELECT log_mode FROM v$database;

-- Các bước bật ARCHIVELOG (thực hiện khi có cửa sổ bảo trì ở CDB$ROOT):
-- SHUTDOWN IMMEDIATE;
-- STARTUP MOUNT;
-- ALTER DATABASE ARCHIVELOG;
-- ALTER DATABASE OPEN;
-- ALTER SYSTEM SWITCH LOGFILE;
```

### Backup & Restore Logic bằng Data Pump (`expdp` / `impdp`)

```sql
-- Bước 1: Tạo thư mục vật lý (ví dụ C:\oracle_backup) và khai báo DIRECTORY trong FREEPDB1
ALTER SESSION SET CONTAINER = FREEPDB1;
CREATE OR REPLACE DIRECTORY VR_BACKUP_DIR AS 'C:\oracle_backup';
GRANT READ, WRITE ON DIRECTORY VR_BACKUP_DIR TO VIETROUTE_APP, VIETROUTE_ADMIN;
```

```powershell
# Bước 2: Xuất (export) toàn bộ schema VIETROUTE_APP (22 bảng + dữ liệu + trigger + function)
expdp VIETROUTE_APP@localhost:1521/FREEPDB1 SCHEMAS=VIETROUTE_APP DIRECTORY=VR_BACKUP_DIR DUMPFILE=vietroute_app_%U.dmp LOGFILE=exp_vietroute.log

# Bước 3: Nhập (import) sang schema khác (ví dụ VIETROUTE_DEV) để kiểm thử phục hồi
impdp VIETROUTE_ADMIN@localhost:1521/FREEPDB1 REMAP_SCHEMA=VIETROUTE_APP:VIETROUTE_DEV DIRECTORY=VR_BACKUP_DIR DUMPFILE=vietroute_app_01.dmp LOGFILE=imp_vietroute.log
```

### Backup & Recovery Vật lý bằng RMAN (Recovery Manager)

```powershell
# Kết nối RMAN tới CDB mục tiêu
rman target /
```

```rman
-- Xem cấu hình RMAN hiện tại
SHOW ALL;

-- Backup toàn bộ CDB + tất cả PDB (cần bật ARCHIVELOG nếu DB đang OPEN)
BACKUP DATABASE PLUS ARCHIVELOG;

-- Backup riêng 1 PDB (FREEPDB1)
BACKUP PLUGGABLE DATABASE FREEPDB1;

-- Liệt kê các bản sao lưu và kiểm tra tính toàn vẹn
LIST BACKUP SUMMARY;
CROSSCHECK BACKUP;
VALIDATE DATABASE;

-- Phục hồi một PDB khi hỏng datafile
-- ALTER PLUGGABLE DATABASE FREEPDB1 CLOSE IMMEDIATE;
-- RESTORE PLUGGABLE DATABASE FREEPDB1;
-- RECOVER PLUGGABLE DATABASE FREEPDB1;
-- ALTER PLUGGABLE DATABASE FREEPDB1 OPEN;
```

---

## 9. Auditing & Bảo mật (Unified Auditing)

Oracle 26ai sử dụng mặc định **Unified Auditing** (mọi nhật ký kiểm toán tập trung trong `UNIFIED_AUDIT_TRAIL`).

```sql
ALTER SESSION SET CONTAINER = FREEPDB1;

-- 1. Kiểm tra Unified Auditing đã bật chưa (giá trị TRUE)
SELECT value FROM v$option WHERE parameter = 'Unified Auditing';

-- 2. Tạo Audit Policy giám sát mọi thao tác UPDATE/DELETE trên bảng BOOKINGS và AUTH_USERS
CREATE AUDIT POLICY vr_sensitive_dml
  ACTIONS UPDATE, DELETE ON VIETROUTE_APP.BOOKINGS,
          UPDATE, DELETE ON VIETROUTE_APP.AUTH_USERS;

-- 3. Kích hoạt policy
AUDIT POLICY vr_sensitive_dml;

-- 4. Xem các policy đang bật
SELECT policy_name, enabled_option, entity_name, success, failure
  FROM audit_unified_enabled_policies;

-- 5. Xem nhật ký kiểm toán mới nhất
SELECT event_timestamp, dbusername, action_name, object_schema, object_name, return_code
  FROM unified_audit_trail
 WHERE object_schema = 'VIETROUTE_APP'
 ORDER BY event_timestamp DESC
 FETCH FIRST 20 ROWS ONLY;

-- 6. Tắt và xóa policy thực hành khi không cần nữa
-- NOAUDIT POLICY vr_sensitive_dml;
-- DROP AUDIT POLICY vr_sensitive_dml;
```

---

## 10. Bộ câu hỏi vấn đáp thường gặp & Liên kết cấu hình VietRoute

### 10 câu hỏi thầy hay hỏi (kèm câu trả lời chuẩn ngắn gọn)

1. **Instance khác Database chỗ nào?**
   - *Instance* là bộ nhớ (SGA + PGA) và tiến trình nền trên RAM; *Database* là tập file vật lý (Datafile, Control File, Redo Log) trên đĩa. Một Database có thể được nhiều Instance mở (RAC).
2. **Khi user gõ `COMMIT`, chuyện gì xảy ra đầu tiên?**
   - `LGWR` ghi Redo Record từ Redo Log Buffer xuống Online Redo Log File trên đĩa rồi mới báo thành công. `DBWn` **không** cần ghi ngay Datafile (ghi trì hoãn theo checkpoint) nên `COMMIT` rất nhanh mà vẫn đảm bảo Durability.
3. **Khác nhau giữa `SHUTDOWN IMMEDIATE` và `SHUTDOWN ABORT`?**
   - `IMMEDIATE` rollback giao dịch chưa commit, đóng sạch file, không cần recovery khi mở lại; `ABORT` dừng tức thì không đồng bộ, lần mở sau `SMON` phải chạy Instance Recovery từ Redo Log.
4. **Tại sao phải phân biệt `CDB$ROOT` và `PDB` (`FREEPDB1`)?**
   - `CDB$ROOT` quản lý hạ tầng chung và Common User (`C##`); dữ liệu ứng dụng, tablespace riêng và Local User luôn đặt trong PDB để cô lập, dễ clone/unplug/plug và bảo mật.
5. **Tạo user xong nhưng tạo bảng báo lỗi `ORA-01950: no privileges on tablespace` là do đâu?**
   - User có `CREATE TABLE` nhưng chưa được cấp **Quota** (`ALTER USER ... QUOTA ... ON VIETROUTE_TBS;`).
6. **Phân biệt `WITH ADMIN OPTION` và `WITH GRANT OPTION` khi `REVOKE`?**
   - `WITH ADMIN OPTION` (System Privilege / Role) **không** thu hồi dây chuyền; `WITH GRANT OPTION` (Object Privilege) **có** thu hồi dây chuyền (Cascade Revoke).
7. **Tại sao nên cấp quyền qua `ROLE` thay vì cấp trực tiếp cho từng User?**
   - Dễ quản lý tập trung theo chức năng (Admin/App/Dev/RO), thêm bớt quyền 1 lần ở Role áp dụng ngay cho mọi user thuộc Role, tránh sai sót khi kiểm toán.
8. **Làm sao cho `VIETROUTE_RO` đọc được bảng `BOOKINGS` của `VIETROUTE_APP` mà không phải gõ `VIETROUTE_APP.BOOKINGS` và không xem được cột `password_hash` của `AUTH_USERS`?**
   - Cấp `GRANT SELECT ON VIETROUTE_APP.BOOKINGS TO VIETROUTE_ROLE_RO` + tạo `SYNONYM VIETROUTE_RO.BOOKINGS FOR VIETROUTE_APP.BOOKINGS`; với `AUTH_USERS` tạo `VIEW` chỉ chọn các cột công khai rồi `GRANT SELECT` trên View đó.
9. **Khác nhau giữa `expdp`/`impdp` (Data Pump) và `RMAN`?**
   - Data Pump là **Logical Backup** (xuất DDL/dữ liệu theo schema/bảng, dễ di chuyển giữa các môi trường/PDB); RMAN là **Physical Backup** (sao lưu block datafile + archived redo log, hỗ trợ khôi phục theo từng giây Point-in-Time Recovery).
10. **Làm sao phát hiện và xử lý 1 phiên đang làm treo hệ thống vì giữ khóa?**
    - Truy vấn `V$SESSION` (`WHERE blocking_session IS NOT NULL`) và `V$LOCK` để tìm `SID, SERIAL#` của phiên giữ khóa, sau đó dùng `ALTER SYSTEM KILL SESSION 'sid,serial#' IMMEDIATE;`.

### Cấu hình kết nối VietRoute local (`.env`)

File `src/main/resources/database/oracle.properties`:

```properties
db.url=jdbc:oracle:thin:@//localhost:1521/FREEPDB1
db.username=VIETROUTE_APP
db.password=
db.schema=VIETROUTE_APP
```

Biến môi trường trong `.env` (chỉ lưu local, **không commit** vào Git; bản PostgreSQL cũ được giữ riêng tại `.env.postgresql`):

```env
VIETROUTE_DB_VENDOR=oracle
VIETROUTE_DB_URL=jdbc:oracle:thin:@//localhost:1521/FREEPDB1
VIETROUTE_DB_USER=VIETROUTE_APP
VIETROUTE_DB_PASSWORD=<MAT_KHAU_APP>
VIETROUTE_DB_SCHEMA=VIETROUTE_APP
```
