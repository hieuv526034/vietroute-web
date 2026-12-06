-- Actor kỹ thuật không đăng nhập và 5 nhóm danh mục chuẩn cho Oracle 26ai.
MERGE INTO auth_users target
USING (SELECT 0 AS id FROM DUAL) src
ON (target.id = src.id)
WHEN NOT MATCHED THEN
    INSERT (id, username, password_hash, display_name, active, must_change_password, created_by, updated_by)
    VALUES (0, 'system', '!SYSTEM_DISABLED', 'Hệ thống', FALSE, FALSE, 0, 0);

MERGE INTO category target
USING (SELECT 'VEHICLE_TYPE' AS ref_type, 'VEHICLE_TYPE' AS code FROM DUAL) src
ON (target.ref_type = src.ref_type AND target.code = src.code)
WHEN NOT MATCHED THEN
    INSERT (code, type, name, ref_type, props, sort_order)
    VALUES ('VEHICLE_TYPE', 'GROUP', 'Loại xe', 'VEHICLE_TYPE', '{"nameEn":"Vehicle types","fields":[{"name":"seatCount","type":"number","required":true,"min":1,"max":100,"scale":0}]}', 0);

MERGE INTO category target
USING (SELECT 'BOOKING_SOURCE' AS ref_type, 'BOOKING_SOURCE' AS code FROM DUAL) src
ON (target.ref_type = src.ref_type AND target.code = src.code)
WHEN NOT MATCHED THEN
    INSERT (code, type, name, ref_type, props, sort_order)
    VALUES ('BOOKING_SOURCE', 'GROUP', 'Nguồn đặt chỗ', 'BOOKING_SOURCE', '{"nameEn":"Booking sources","fields":[]}', 1);

MERGE INTO category target
USING (SELECT 'PROVINCE' AS ref_type, 'PROVINCE' AS code FROM DUAL) src
ON (target.ref_type = src.ref_type AND target.code = src.code)
WHEN NOT MATCHED THEN
    INSERT (code, type, name, ref_type, props, sort_order)
    VALUES ('PROVINCE', 'GROUP', 'Tỉnh thành', 'PROVINCE', '{"nameEn":"Provinces","fields":[{"name":"administrativeCode","type":"string","maxLength":5},{"name":"divisionType","type":"string","maxLength":40}]}', 2);

MERGE INTO category target
USING (SELECT 'LOCATION' AS ref_type, 'LOCATION' AS code FROM DUAL) src
ON (target.ref_type = src.ref_type AND target.code = src.code)
WHEN NOT MATCHED THEN
    INSERT (code, type, name, ref_type, props, sort_order)
    VALUES ('LOCATION', 'GROUP', 'Địa điểm', 'LOCATION', '{"nameEn":"Locations","parentRefType":"WARD","fields":[{"name":"address","type":"string","required":true,"maxLength":255},{"name":"latitude","type":"number","required":true,"min":-90,"max":90,"scale":6},{"name":"longitude","type":"number","required":true,"min":-180,"max":180,"scale":6}]}', 3);

MERGE INTO category target
USING (SELECT 'WARD' AS ref_type, 'WARD' AS code FROM DUAL) src
ON (target.ref_type = src.ref_type AND target.code = src.code)
WHEN NOT MATCHED THEN
    INSERT (code, type, name, ref_type, props, sort_order)
    VALUES ('WARD', 'GROUP', 'Xã phường', 'WARD', '{"nameEn":"Wards","parentRefType":"PROVINCE","fields":[{"name":"administrativeCode","type":"string","maxLength":5},{"name":"divisionType","type":"string","maxLength":40}]}', 4);
