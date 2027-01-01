package top.niunaijun.blackbox.storage;

import java.util.LinkedHashMap;
import java.util.Map;

/** Immutable once published. Pure string conversion: never re-enter File or Os. */
public final class VirtualPaths {
    private final Map<String, String> forward = new LinkedHashMap<>();
    private final Map<String, String> reverse = new LinkedHashMap<>();
    public final String external, data, device, packageName;

    public static String externalRoot(int androidUser) {
        return "/storage/emulated/" + androidUser;
    }

    public VirtualPaths(int androidUser, String pkg, String disk, String ce, String de, String libs) {
        packageName = pkg;
        external = externalRoot(androidUser);
        data = "/data/user/" + androidUser + "/" + pkg;
        device = "/data/user_de/" + androidUser + "/" + pkg;
        String legacy = "/data/data/" + pkg;
        // Specific directories win over their ancestors.
        if (libs != null && !libs.isEmpty()) {
            forward.put(data + "/lib", libs);
            forward.put(legacy + "/lib", libs);
        }
        forward.put(data, ce);
        forward.put(legacy, ce);
        if (de != null) forward.put(device, de);
        forward.put(external, disk);
        for (String alias : new String[]{"/sdcard", "/mnt/sdcard", "/storage/self/primary", "/storage/emulated/legacy"})
            forward.put(alias, disk);
        reverse.put(disk, external);
        reverse.put(ce, data);
        if (de != null) reverse.put(de, device);
        // Android canonicalizes /data/user/0 to /data/data on some releases.
        for (Map.Entry<String, String> entry : new LinkedHashMap<>(reverse).entrySet()) {
            String path = entry.getKey();
            if (path.startsWith("/data/user/0/"))
                reverse.put("/data/data/" + path.substring("/data/user/0/".length()), entry.getValue());
        }
    }

    public void addRules(Map<String, String> rules) { rules.putAll(forward); }

    private static boolean under(String path, String root) {
        int n = root.length();
        return path.startsWith(root) && (path.length() == n || path.charAt(n) == '/');
    }

    public String logical(String path) {
        if (path == null) return null;
        for (Map.Entry<String, String> e : reverse.entrySet()) {
            if (under(path, e.getKey())) return e.getValue() + path.substring(e.getKey().length());
        }
        return path;
    }

    public String backing(String path) {
        if (path == null) return null;
        for (String root : reverse.keySet()) if (under(path, root)) return path;
        for (Map.Entry<String, String> e : forward.entrySet()) {
            if (!under(path, e.getKey())) continue;
            String suffix = path.substring(e.getKey().length());
            if (suffix.contains("/../") || suffix.endsWith("/..") || suffix.contains("/./")
                    || suffix.endsWith("/.") || suffix.contains("//")) {
                StringBuilder clean = new StringBuilder();
                for (String piece : suffix.split("/")) {
                    if (piece.isEmpty() || piece.equals(".")) continue;
                    if (piece.equals("..")) {
                        int slash = clean.lastIndexOf("/");
                        if (slash < 0) throw new SecurityException("Cannot leave virtual root");
                        clean.setLength(slash);
                    } else clean.append('/').append(piece);
                }
                return backing(e.getKey() + clean);
            }
            return e.getValue() + suffix;
        }
        return path;
    }
}
