package top.niunaijun.blackbox.fake.service;

import java.util.Arrays;

public class ExternalServiceBindingTest {
    public static void main(String[] args) {
        for (Number flags : new Number[]{0x80000001, 0x80000001L, 1, 1L}) {
            for (String caller : new String[]{"guest", "host", "other", null}) {
                Object[] binding = {null, null, new Object(), null, new Object(), flags, "renderer:1", caller, 10};
                Object[] expected = binding.clone();
                boolean external = flags.intValue() < 0;
                if (external && "guest".equals(caller)) expected[7] = "host";
                if (ExternalServiceBinding.prepare(binding, "guest", "host") != external
                        || !Arrays.equals(binding, expected)) throw new AssertionError(Arrays.toString(binding));
            }
        }
        if (ExternalServiceBinding.prepare(new Object[8], "guest", "host")) throw new AssertionError();
        System.out.println("ExternalServiceBindingTest passed");
    }
}
