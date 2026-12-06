package vn.vietroute.common.initializer;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import vn.vietroute.common.constant.ApplicationConstants.Regex;

/** Một danh mục SQL hiện hành theo vendor/khối; history khóa nội dung bằng checksum byte gốc. */
public final class MigrationCatalog {

    private static final String ROOT = "/db/migration/";

    private static final String DEFAULT_VENDOR = "postgresql";

    private static final Map<String, Map<String, String>> VENDORS = loadAll();

    private MigrationCatalog() {}

    /** Database mới chạy baseline hiện hành theo manifest phụ thuộc; số bước bắt đầu 001 riêng từng cụm. */
    public static List<String> versions() {
        return versions(DEFAULT_VENDOR);
    }

    public static List<String> versions(String vendor) {
        return List.copyOf(resourcesFor(vendor).keySet());
    }

    /** Đường dẫn để người phát triển đối chiếu đúng nhóm; không nhận đường dẫn SQL tùy ý từ môi trường/HTTP. */
    public static String resource(String version) {
        return resource(DEFAULT_VENDOR, version);
    }

    public static String resource(String vendor, String version) {
        String path = resourcesFor(vendor).get(version);
        if (path == null) throw new IllegalArgumentException("Unknown migration " + version);
        return ROOT + path;
    }

    /** Byte trả về được dùng trực tiếp tính checksum; không normalize newline/encoding hoặc sửa migration cũ. */
    public static byte[] read(String version) {
        return read(DEFAULT_VENDOR, version);
    }

    public static byte[] read(String vendor, String version) {
        try (InputStream input = MigrationCatalog.class.getResourceAsStream(resource(vendor, version))) {
            if (input == null) throw new IllegalStateException("Missing migration " + version);
            return input.readAllBytes();
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot read migration " + version, exception);
        }
    }

    private static Map<String, String> resourcesFor(String vendor) {
        Map<String, String> resources = VENDORS.get(vendor);
        if (resources == null) throw new IllegalArgumentException("Unsupported migration vendor " + vendor);
        return resources;
    }

    private static Map<String, Map<String, String>> loadAll() {
        Map<String, Map<String, String>> byVendor = new LinkedHashMap<>();
        byVendor.put("postgresql", load("postgresql"));
        byVendor.put("oracle", load("oracle"));
        return Collections.unmodifiableMap(byVendor);
    }

    /** Fail closed nếu manifest thiếu/trùng/sai thứ tự hoặc trỏ ngoài vendor/nhóm đã duyệt. */
    private static Map<String, String> load(String vendor) {
        String manifest = ROOT + vendor + "/migrations.list";
        Pattern resourcePattern = Pattern.compile(Regex.MIGRATION_RESOURCE);
        Map<String, Integer> next = new LinkedHashMap<>();
        LinkedHashMap<String, String> resources = new LinkedHashMap<>();
        try (InputStream input = MigrationCatalog.class.getResourceAsStream(manifest)) {
            if (input == null) throw new IllegalStateException("Missing migration manifest for " + vendor);
            for (String line : new String(input.readAllBytes(), StandardCharsets.UTF_8).lines().toList()) {
                String path = line.strip();
                if (path.isEmpty() || path.startsWith("#")) continue;
                if (!path.startsWith(vendor + "/")) {
                    throw new IllegalStateException("Invalid migration vendor path " + path);
                }
                Matcher match = resourcePattern.matcher(path);
                if (!match.matches()) throw new IllegalStateException("Invalid migration resource " + path);
                String group = match.group(1);
                String version = group + "/" + match.group(2);
                if (version.length() > 40 || Integer.parseInt(match.group(3)) != next.getOrDefault(group, 1)) {
                    throw new IllegalStateException("Invalid migration order " + version);
                }
                next.put(group, Integer.parseInt(match.group(3)) + 1);
                if (resources.putIfAbsent(version, path) != null) {
                    throw new IllegalStateException("Duplicate migration " + version);
                }
                try (InputStream script = MigrationCatalog.class.getResourceAsStream(ROOT + path)) {
                    if (script == null) throw new IllegalStateException("Missing migration " + version);
                }
            }
            if (resources.isEmpty()) throw new IllegalStateException("Empty migration manifest for " + vendor);
            return Collections.unmodifiableMap(resources);
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot read migration manifest for " + vendor, exception);
        }
    }
}
