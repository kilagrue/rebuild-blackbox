package top.niunaijun.blackbox.fake.service;

final class ExternalServiceBinding {
    // IActivityManager: ... connection, flags, instanceName, callingPackage, userId.
    static boolean prepare(Object[] args, String guest, String host) {
        if (args == null || args.length != 9 || !(args[5] instanceof Number)
                || (((Number) args[5]).longValue() & 0x80000000L) == 0
                || !(args[8] instanceof Integer)) return false;
        // BIND_EXTERNAL_SERVICE is checked against the Binder caller's real UID.
        if (guest != null && guest.equals(args[7])) args[7] = host;
        return true;
    }
}
