package top.niunaijun.blackbox.core;

public class BallPositionTest {
    public static void main(String[] args) {
        BallPosition a = new BallPosition(), b = new BallPosition();
        assert a.encode() == 16201;
        for (int value=0; value<40004; value++) {
            a.read(value);
            b.read(a.encode());
            assert b.encode()==value;
            int inward = b.right ? -28 : 28;
            assert b.wake(inward,0,28)==b.hidden;
            assert !b.wake(-inward,0,28);
            assert !b.wake(0,0,28);
            assert !b.wake(inward,32,28);
            assert !b.wake(inward/2,0,28);
        }
        b.read(-1);
        assert b.encode()==40003;
        System.out.println("Ball position round-trip and inward-only wake checks passed");
    }
}
