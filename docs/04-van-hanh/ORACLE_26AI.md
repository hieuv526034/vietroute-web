# Hướng dẫn Oracle 26ai từ A–Z (Local & Phân cấp tài khoản)

Tài liệu này ghi chú chi tiết cách hoạt động của Oracle Database 26ai Free trên máy local, các cấp tài khoản/quyền đã tạo trong `FREEPDB1`, và cách chúng liên kết với cấu hình dự án VietRoute.

> **Trạng thái hiện tại trong VietRoute (`ORACLECFG01`):** Ứng dụng vẫn dùng **PostgreSQL** làm cơ sở dữ liệu chạy chính. Nhánh cấu hình `oracle` (`ojdbc17`, `OracleDialect`, `src/main/resources/database/oracle.properties`, `OracleJdbcDialect`) mới chuẩn bị kết nối JDBC Thin; runtime vẫn **chủ đích chặn** (`OracleJdbcDialect.requireApplicationSupport()`) cho đến khi có đủ migration SQL Oracle, repository query tương thích Oracle và bộ kiểm thử regression Oracle thật.

---

## 1. Kiến trúc Oracle 26ai dễ hiểu (CDB, PDB, Listener, Service Name)

Khác với PostgreSQL hay MySQL, Oracle sử dụng mô hình **Multitenant**:

| Thành phần | Tên trên máy local | Vai trò |
|---|---|---|
| **CDB** (Container Database) | `FREE` | Container gốc quản lý hệ thống (`SYS`, `SYSTEM`, `PDB$SEED`). Không tạo bảng nghiệp vụ ở đây. |
| **PDB** (Pluggable Database) | `FREEPDB1` | Database độc lập chứa tablespace, user, schema và dữ liệu riêng của dự án. |
| **TNS Listener** | `OracleOraDB23Home1TNSListener` (cổng `1521`) | Tiếp nhận kết nối mạng từ SQL*Plus, SQL Developer, DBeaver hoặc JDBC Thin. |
| **Service Name** | `FREEPDB1` | Tên dịch vụ để kết nối vào đúng PDB (`localhost:1521/FREEPDB1`), không dùng SID kiểu cũ. |

### Kiểm tra nhanh dịch vụ trên Windows (PowerShell)

```powershell
# 1. Kiểm tra Windows Services đang chạy
Get-Service OracleServiceFREE, OracleOraDB23Home1TNSListener

# 2. Kiểm tra Listener đang lắng nghe cổng 1521 và nhận diện service freepdb1
lsnrctl status
```

### Đăng nhập quản trị gốc & kiểm tra danh sách PDB

```powershell
sqlplus / as sysdba
```

```sql
-- Xem các PDB hiện có (FREEPDB1 phải ở trạng thái READ WRITE)
SHOW PDBS;

-- Lưu trạng thái để FREEPDB1 tự mở READ WRITE mỗi lần khởi động lại Windows/OracleServiceFREE
ALTER PLUGGABLE DATABASE FREEPDB1 SAVE STATE;
```

---

## 2. Nguyên tắc User & Schema trong Oracle

- **Trong Oracle, User và Schema gắn làm một:** khi tạo user `VIETROUTE_APP`, Oracle tự có schema `VIETROUTE_APP`.
- **Tên định danh mặc định viết HOA:** nếu không đặt trong ngoặc kép `"..."`, Oracle tự chuyển thành chữ HOA (`VIETROUTE_APP`, `FREEPDB1`). Đó là lý do `OracleJdbcDialect.validateSchema()` yêu cầu `VIETROUTE_DB_SCHEMA` phải viết HOA và không được là `SYS` hoặc `SYSTEM`.
- **Tablespace & Quota:** người dùng bình thường không thể tạo bảng nếu chưa được cấp `QUOTA` trên một tablespace (ví dụ `VIETROUTE_DATA`).

---

## 3. Phân cấp tài khoản & Role đã tạo trong `FREEPDB1`

| Cấp | Tên tài khoản / Role | Loại | Tablespace & Quota | Quyền chính & mục đích học/dùng |
|---|---|---|---|---|
| **Cấp 0** | `SYS`, `SYSTEM` | Có sẵn của Oracle (CDB/PDB) | `SYSTEM` / `SYSAUX` | Chỉ dùng để khởi tạo PDB, tạo tablespace, tạo user/role và cứu hộ hệ thống. Không dùng cho ứng dụng. |
| **Cấp 1** | `VIETROUTE_ADMIN` (Role: `VIETROUTE_ROLE_ADMIN`) | Local User trong `FREEPDB1` | `VIETROUTE_DATA` (`UNLIMITED`) | Quản trị schema dự án: tạo/sửa bảng, view, sequence, procedure, trigger, synonym, type. |
| **Cấp 2** | `VIETROUTE_APP` (Role: `VIETROUTE_ROLE_APP`) | Local User trong `FREEPDB1` | `VIETROUTE_DATA` (`UNLIMITED`) | **Tài khoản ứng dụng chính** khớp `oracle.properties` (`db.username=VIETROUTE_APP`, `db.schema=VIETROUTE_APP`). Chỉ có quyền tối thiểu cần thiết để chạy/tạo đối tượng trong schema riêng. |
| **Cấp 3** | `VIETROUTE_DEV` (Role: `VIETROUTE_ROLE_APP` + `CREATE SYNONYM`) | Local User trong `FREEPDB1` | `VIETROUTE_DATA` (`500M`) | Dùng để thực hành DDL/DML, test SQL trên `FREEPDB1` mà không ảnh hưởng dữ liệu chính của `VIETROUTE_APP`. |
| **Cấp 4** | `VIETROUTE_RO` (Role: `VIETROUTE_ROLE_RO`) | Local User trong `FREEPDB1` | `VIETROUTE_DATA` (`0M`) | Tài khoản **chỉ đọc (Read-Only)**: chỉ có `CREATE SESSION`, không tạo được bảng. Chỉ đọc được các bảng/view được `GRANT SELECT` tường minh. |

---

## 4. Kịch bản SQL tạo mới từ A–Z (dùng để học & tái tạo)

Khi chạy với quyền `SYSDBA` (`sqlplus / as sysdba`), luôn chuyển vào đúng PDB trước khi tạo tablespace/role/user:

```sql
-- Bước 1: Bảo đảm FREEPDB1 luôn tự mở khi service khởi động
ALTER PLUGGABLE DATABASE FREEPDB1 SAVE STATE;

-- Bước 2: Chuyển ngữ cảnh vào PDB FREEPDB1
ALTER SESSION SET CONTAINER = FREEPDB1;

-- Bước 3: Tạo Tablespace riêng cho dữ liệu VietRoute
CREATE TABLESPACE VIETROUTE_DATA
  DATAFILE 'C:\app\ZimJi\product\26ai\oradata\FREE\FREEPDB1\vietroute_data01.dbf'
  SIZE 50M AUTOEXTEND ON NEXT 10M MAXSIZE 2G
  EXTENT MANAGEMENT LOCAL AUTOALLOCATE
  SEGMENT SPACE MANAGEMENT AUTO;

-- Bước 4: Tạo các Role theo nguyên tắc quyền tối thiểu (Least Privilege)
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

-- Bước 5: Tạo 4 cấp User (thay <MAT_KHAU_...> bằng mật khẩu bạn tự chọn)
CREATE USER VIETROUTE_ADMIN IDENTIFIED BY "<MAT_KHAU_ADMIN>"
  DEFAULT TABLESPACE VIETROUTE_DATA
  TEMPORARY TABLESPACE TEMP
  QUOTA UNLIMITED ON VIETROUTE_DATA;
GRANT VIETROUTE_ROLE_ADMIN TO VIETROUTE_ADMIN;

CREATE USER VIETROUTE_APP IDENTIFIED BY "<MAT_KHAU_APP>"
  DEFAULT TABLESPACE VIETROUTE_DATA
  TEMPORARY TABLESPACE TEMP
  QUOTA UNLIMITED ON VIETROUTE_DATA;
GRANT VIETROUTE_ROLE_APP TO VIETROUTE_APP;

CREATE USER VIETROUTE_DEV IDENTIFIED BY "<MAT_KHAU_DEV>"
  DEFAULT TABLESPACE VIETROUTE_DATA
  TEMPORARY TABLESPACE TEMP
  QUOTA 500M ON VIETROUTE_DATA;
GRANT VIETROUTE_ROLE_APP, CREATE SYNONYM TO VIETROUTE_DEV;

CREATE USER VIETROUTE_RO IDENTIFIED BY "<MAT_KHAU_RO>"
  DEFAULT TABLESPACE VIETROUTE_DATA
  TEMPORARY TABLESPACE TEMP
  QUOTA 0 ON VIETROUTE_DATA;
GRANT VIETROUTE_ROLE_RO TO VIETROUTE_RO;
```

### Cấp quyền đọc bảng từ `VIETROUTE_APP` sang `VIETROUTE_RO`

Trong Oracle, quyền `SELECT` trên bảng thuộc về chủ sở hữu schema. Khi `VIETROUTE_APP` đã có bảng (ví dụ `USERS`), đăng nhập bằng `VIETROUTE_APP` hoặc `SYSDBA` để cấp quyền đọc cho `VIETROUTE_RO`:

```sql
GRANT SELECT ON VIETROUTE_APP.USERS TO VIETROUTE_RO;

-- Nếu muốn VIETROUTE_RO gọi "SELECT * FROM USERS" không cần ghi tiền tố schema:
CREATE SYNONYM VIETROUTE_RO.USERS FOR VIETROUTE_APP.USERS;
```

---

## 5. Bộ lệnh kiểm tra, đổi mật khẩu & dọn dẹp khi học

### Đổi mật khẩu hoặc mở khóa tài khoản (chạy bằng `sqlplus / as sysdba`)

```sql
ALTER SESSION SET CONTAINER = FREEPDB1;

-- Đặt mật khẩu mới theo ý muốn
ALTER USER VIETROUTE_ADMIN IDENTIFIED BY "<MAT_KHAU_MOI>";
ALTER USER VIETROUTE_APP IDENTIFIED BY "<MAT_KHAU_MOI>";
ALTER USER VIETROUTE_DEV IDENTIFIED BY "<MAT_KHAU_MOI>";
ALTER USER VIETROUTE_RO IDENTIFIED BY "<MAT_KHAU_MOI>";

-- Mở khóa nếu nhập sai nhiều lần dẫn đến LOCKED(TIMED)
ALTER USER VIETROUTE_APP ACCOUNT UNLOCK;
```

### Kiểm tra kết nối từng cấp bằng `sqlplus`

```powershell
sqlplus VIETROUTE_ADMIN@localhost:1521/FREEPDB1
sqlplus VIETROUTE_APP@localhost:1521/FREEPDB1
sqlplus VIETROUTE_DEV@localhost:1521/FREEPDB1
sqlplus VIETROUTE_RO@localhost:1521/FREEPDB1
```

Sau khi đăng nhập thành công, chạy lệnh sau để xác nhận đang đứng đúng user và đúng PDB:

```sql
SELECT USER, SYS_CONTEXT('USERENV', 'CON_NAME') AS PDB_NAME FROM DUAL;
```

### Truy vấn kiểm tra metadata trong `FREEPDB1`

```sql
ALTER SESSION SET CONTAINER = FREEPDB1;

SELECT username, account_status, default_tablespace
  FROM dba_users
 WHERE username LIKE 'VIETROUTE%'
 ORDER BY username;

SELECT grantee, granted_role
  FROM dba_role_privs
 WHERE grantee LIKE 'VIETROUTE%'
 ORDER BY grantee, granted_role;

SELECT tablespace_name, username, max_bytes
  FROM dba_ts_quotas
 WHERE username LIKE 'VIETROUTE%'
 ORDER BY username;
```

### Xóa sạch để thực hành tạo lại (cẩn thận: mất dữ liệu trong các schema `VIETROUTE_*`)

```sql
ALTER SESSION SET CONTAINER = FREEPDB1;
DROP USER VIETROUTE_RO CASCADE;
DROP USER VIETROUTE_DEV CASCADE;
DROP USER VIETROUTE_APP CASCADE;
DROP USER VIETROUTE_ADMIN CASCADE;
DROP ROLE VIETROUTE_ROLE_RO;
DROP ROLE VIETROUTE_ROLE_APP;
DROP ROLE VIETROUTE_ROLE_ADMIN;
DROP TABLESPACE VIETROUTE_DATA INCLUDING CONTENTS AND DATAFILES;
```

---

## 6. Liên kết với cấu hình VietRoute & lộ trình kích hoạt sau này

File `src/main/resources/database/oracle.properties` đã cấu hình sẵn mẫu chuẩn JDBC Thin:

```properties
db.url=jdbc:oracle:thin:@//localhost:1521/FREEPDB1
db.username=VIETROUTE_APP
db.password=
db.schema=VIETROUTE_APP
```

Biến môi trường tương ứng trong `.env` (chỉ lưu ở máy local, **không commit** vào Git):

```env
VIETROUTE_DB_VENDOR=oracle
VIETROUTE_DB_URL=jdbc:oracle:thin:@//localhost:1521/FREEPDB1
VIETROUTE_DB_USER=VIETROUTE_APP
VIETROUTE_DB_PASSWORD=<MAT_KHAU_APP>
VIETROUTE_DB_SCHEMA=VIETROUTE_APP
```

> **Lưu ý quan trọng:** Nếu chạy ứng dụng web với `VIETROUTE_DB_VENDOR=oracle` ngay lúc này, `JdbcSchema` và `OracleJdbcDialect` sẽ chủ đích ném `IllegalStateException` để ngăn lỗi SQL không tương thích. Khi đội phát triển triển khai hỗ trợ Oracle đầy đủ trong tương lai, cần hoàn thiện: (1) bộ DDL migration cho Oracle, (2) repository/native SQL tương thích Oracle (`{h-schema}`, kiểu dữ liệu, phân trang, sequence/identity, JSON), (3) cơ chế chọn schema an toàn trong transaction Oracle, và (4) bộ kiểm thử regression trên Oracle 26ai thật.
