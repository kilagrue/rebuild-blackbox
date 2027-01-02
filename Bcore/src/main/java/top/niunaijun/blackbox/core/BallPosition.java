package top.niunaijun.blackbox.core;

final class BallPosition {
    boolean right = true, hidden;
    float fraction = .62f;

    int encode() {
        return Math.round(Math.min(1f, Math.max(0f, fraction)) * 10000)
                + (right ? 10001 : 0) + (hidden ? 20002 : 0);
    }

    void read(int value) {
        if (value < 0 || value >= 40004) return;
        fraction = (value % 10001) / 10000f;
        right = (value / 10001 & 1) != 0;
        hidden = value >= 20002;
    }

    boolean wake(float dx, float dy, float threshold) {
        float inward = right ? -dx : dx;
        return hidden && inward >= threshold && inward > Math.abs(dy) * 1.5f;
    }
}
