package top.niunaijun.blackbox.storage;

import java.util.LinkedHashMap;
import java.util.Map;

/** Immutable once published. Pure string conversion: never re-enter File or Os. */
public final class VirtualPaths {
    private final Map<String, String> forward = new LinkedHashMap<>();
    private final Map<String, String> reverse = new LinkedHashMap<>();
    private final Map<String, String> aliases = new LinkedHashMap<>();
    private final java.util.Set<String> scopes = new java.util.HashSet<>();
    public final String external, data, device, packageName;

    public static String externalRoot(int androidUser) {
        return "/storage/emulated/" + androidUser;
    }

    public enum Mode {
        OFF, ALL, WEB_DIR, FD_FILES, LIBC_FILES, NATIVE_FILES, FILES, INFO, CONTEXT, CACHE, WEB_CANONICAL, CANONICAL;

        public static Mode parse(String value) {
            for (Mode mode : values()) if (mode.name().equals(value)) return mode;
            return OFF;
        }
    }
    public final Mode mode;
    public boolean wrapsFiles() {
        return mode == Mode.NATIVE_FILES || mode == Mode.FD_FILES;
    }

    public String filesRoot(String path) {
        if (path == null) return null;
        for (String root : new String[]{data + "/files", device + "/files",
                external + "/Android/data/" + packageName + "/files"}) {
            if (under(path, root)) return root;
        }
        return null;
    }

    public String descriptorPath(String input, int fd) {
        if (mode != Mode.FD_FILES || fd < 0) return input;
        String path = logical(input);
        String root = filesRoot(path);
        return root == null ? input : "/proc/self/fd/" + fd + path.substring(root.length());
    }

    public String nativeFiles(String input) {
        if (mode != Mode.NATIVE_FILES || input == null) return input;
        String path = logical(input);
        return filesRoot(path) == null ? input : backing(path);
    }

    // ContextImpl.getDir builds app_<name> without calling canonicalize().
    // Only the current process suffix and the unsuffixed WebView name qualify.
    public String applicationDir(String input, String name, String suffix) {
        if (mode != Mode.WEB_DIR || !("webview".equals(name) || (suffix != null
                && suffix.indexOf('/') < 0 && ("webview_" + suffix).equals(name)))) return input;
        String child = "/app_" + name;
        if (!(data + child).equals(input) && !(device + child).equals(input)) return input;
        return backing(input);
    }


    public VirtualPaths(int androidUser, String pkg, String disk, String ce, String de, String libs) {
        this(androidUser, pkg, disk, ce, de, libs, false);
    }

    public VirtualPaths(int androidUser, String pkg, String disk, String ce, String de, String libs, boolean nativePrivatePaths) {
        this(androidUser, pkg, disk, ce, de, libs, nativePrivatePaths ? Mode.ALL : Mode.OFF);
    }

    public VirtualPaths(int androidUser, String pkg, String disk, String ce, String de, String libs, Mode mode) {
        this.mode = mode;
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
        for (String alias : new String[]{"/sdcard", "/mnt/sdcard", "/storage/self/primary",
                "/storage/emulated/legacy", "/data/media/" + androidUser,
                "/mnt/user/" + androidUser + "/primary",
                "/mnt/user/" + androidUser + "/emulated/" + androidUser,
                "/mnt/pass_through/" + androidUser + "/emulated/" + androidUser,
                "/mnt/runtime/default/emulated/" + androidUser,
                "/mnt/runtime/read/emulated/" + androidUser,
                "/mnt/runtime/write/emulated/" + androidUser,
                "/mnt/runtime/full/emulated/" + androidUser}) {
            aliases.put(alias, external);
            forward.put(alias, disk);
        }
        register(disk, external, "/storage/emulated/");
        register(ce, data, "/data/user/");
        if (de != null) register(de, device, "/data/user_de/");
    }

    private void register(String root, String visible, String marker) {
        reverse.put(root, visible);
        // Only reserve actual BlackBox storage layouts, never arbitrary parent directories.
        int offset = root.lastIndexOf(marker);
        if (offset > 0) scopes.add(root.substring(0, offset + marker.length() - 1));
        for (String prefix : new String[]{"/data/user/0/", "/data/data/"}) {
            if (!root.startsWith(prefix)) continue;
            String other = prefix.equals("/data/data/") ? "/data/user/0/" : "/data/data/";
            String alternate = other + root.substring(prefix.length());
            reverse.put(alternate, visible);
            if (offset > 0) scopes.add(alternate.substring(0, offset + other.length() - prefix.length() + marker.length() - 1));
        }
    }

    public void addRules(Map<String, String> rules) { rules.putAll(forward); }

    private static boolean under(String path, String root) {
        int n = root.length();
        return path.startsWith(root) && (path.length() == n || path.charAt(n) == '/');
    }

    private String primary(String path) {
        for (Map.Entry<String, String> alias : aliases.entrySet()) {
            if (under(path, alias.getKey()))
                return alias.getValue() + path.substring(alias.getKey().length());
        }
        return path;
    }

    private String normalize(String path) {
        if (path.contains("//") || path.contains("/./") || path.endsWith("/.")
                || path.contains("/../") || path.endsWith("/..")) {
            StringBuilder clean = new StringBuilder();
            for (String part : path.split("/")) {
                if (part.isEmpty() || part.equals(".")) continue;
                if (part.equals("..")) {
                    String parent = primary(clean.toString());
                    if (forward.containsKey(parent) || reverse.containsKey(parent))
                        throw new SecurityException("Cannot leave virtual root");
                    int slash = clean.lastIndexOf("/");
                    if (slash >= 0) clean.setLength(slash);
                } else clean.append('/').append(part);
            }
            path = clean.length() == 0 ? "/" : clean.toString();
        }
        return primary(path);
    }

    private String convert(String input, boolean visible) {
        if (input == null || !input.startsWith("/")) return input;
        String path = normalize(input);
        // Recognize the backing tree before matching its enclosing shared storage.
        for (Map.Entry<String, String> e : reverse.entrySet()) {
            if (!under(path, e.getKey())) continue;
            String suffix = path.substring(e.getKey().length());
            return (visible ? e.getValue() : forward.get(e.getValue())) + suffix;
        }
        for (String scope : scopes) {
            if (under(path, scope) && !path.equals(scope))
                throw new SecurityException("Outside current virtual storage");
        }
        for (Map.Entry<String, String> e : forward.entrySet()) {
            if (under(path, e.getKey()))
                return visible ? path : e.getValue() + path.substring(e.getKey().length());
        }
        return input;
    }

    // Keep logical() strict for internal policy checks, even in compatibility mode.
    public String present(String input) {
        return present(input, Mode.CANONICAL);
    }

    public String present(String input, Mode channel) {
        String visible = logical(input);
        if (visible == null || mode == Mode.OFF) return visible;
        String root = under(visible, data) ? data : under(visible, device) ? device : null;
        if (root == null) return visible;
        if (mode == Mode.ALL || mode == channel) return backing(visible);
        if (channel == Mode.CANONICAL && mode == Mode.WEB_CANONICAL) {
            String web = root + "/app_webview";
            if (under(visible, web) || visible.startsWith(web + "_")) return backing(visible);
        }
        return visible;
    }

    public String logical(String path) { return convert(path, true); }

    public String backing(String path) {
        if (path == null) return null;
        if (path.indexOf('\0') >= 0) throw new IllegalArgumentException("NUL in filesystem path");
        String target = convert(path, false);
        // POSIX requires a directory for trailing slash and terminal dot.
        // Do not normalize file/. into a successful open of a regular file.
        if (!path.equals(target) && (path.endsWith("/") || path.endsWith("/."))
                && !target.endsWith("/")) return target + "/";
        return target;
    }
}
