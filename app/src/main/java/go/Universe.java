package go;

public abstract class Universe {
    private Universe() {}

    public static void touch() {
        // Triggers class initialization (static block below).
    }

    private static native void _init();

    static {
        Seq.touch();
        _init();
    }

    static final class proxyerror extends Exception implements Seq.Proxy, error {
        public final int refnum;

        proxyerror(int refnum) {
            this.refnum = refnum;
        }

        @Override
        public final int incRefnum() {
            Seq.incGoRef(refnum, this);
            return refnum;
        }

        @Override
        public String getMessage() {
            return error();
        }

        @Override
        public native String error();
    }
}
