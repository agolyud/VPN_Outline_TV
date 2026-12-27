// Copyright 2014 The Go Authors. All rights reserved.
// Use of this source code is governed by a BSD-style
// license that can be found in the LICENSE file.
//
// Modified to support process-aware native library loading:
// - process :xray    → loads libxraybridge.so
// - process :outline → loads libgojni.so (tun2socks / Outline SDK)
// - main process   → loads libbox.so    (sing-box / libbox)
package go;

import android.content.Context;
import java.lang.ref.PhantomReference;
import java.lang.ref.ReferenceQueue;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.logging.Logger;

public class Seq {
    private static final Logger log;

    // NULL_REFNUM is the refnum for the null pointer: Go uses 41.
    private static final int NULL_REFNUM = 41;

    public static final Ref nullRef;
    private static final GoRefQueue goRefQueue;
    static final RefTracker tracker;

    // ---------------------------------------------------------------
    // We read /proc/self/cmdline which contains the process name
    // separated by NUL bytes. This avoids needing a Context reference.
    // ---------------------------------------------------------------
    private static String getProcessName() {
        try {
            java.io.FileInputStream fis = new java.io.FileInputStream("/proc/self/cmdline");
            byte[] buf = new byte[256];
            int len = fis.read(buf);
            fis.close();
            // cmdline fields are NUL-delimited; first field is the process name
            for (int i = 0; i < len; i++) {
                if (buf[i] == 0) { len = i; break; }
            }
            return new String(buf, 0, len, "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    static {
        log = Logger.getLogger("GoSeq");
        nullRef = new Ref(NULL_REFNUM, null);
        goRefQueue = new GoRefQueue();
        tracker = new RefTracker();

        String processName = getProcessName();
        String library;
        if (processName.endsWith(":xray")) {
            library = "xraybridge";
        } else if (processName.endsWith(":outline")) {
            library = "gojni";
        } else {
            library = "box";
        }
        System.loadLibrary(library);
        init();
        Universe.touch();
    }

    /** Called by the Android framework when a Context is available. */
    public static void setContext(Context context) {
        if (context == null) {
            return;
        }
        setContext(context.getApplicationContext());
    }

    /** Native Go runtime post-init hook. Called after loadLibrary in both processes. */
    private static native void init();

    /** Touch this class to trigger static initialization. */
    public static void touch() {
        // Intentionally empty: just triggers the static block above.
    }

    private Seq() {}

    // ---------------------------------------------------------------
    // Native methods — resolved at runtime from whichever lib is loaded
    // in the current process.
    // ---------------------------------------------------------------
    static native void setContext(Object context);

    public static native void incGoRef(int refnum, GoObject obj);

    public static native void destroyRef(int refnum);

    // ---------------------------------------------------------------
    // Java-side reference tracking
    // ---------------------------------------------------------------

    public static void incRefnum(int refnum) {
        tracker.incRefnum(refnum);
    }

    public static int incRef(Object obj) {
        // Go proxy objects already have a Go-side refnum; return it via incRefnum().
        // Plain Java objects get a new Java-side refnum from the tracker.
        if (obj instanceof Proxy) {
            return ((Proxy) obj).incRefnum();
        }
        return tracker.inc(obj);
    }

    public static int incGoObjectRef(GoObject obj) {
        return obj.incRefnum();
    }

    public static void trackGoRef(int refnum, GoObject obj) {
        // Go object refnums are negative; positive refnums belong to Java objects.
        // ifle 0 in the original bytecode: if refnum <= 0 → track (Go object); > 0 → error.
        if (refnum > 0) {
            throw new RuntimeException("trackGoRef called with Java refnum " + refnum);
        }
        goRefQueue.track(refnum, obj);
    }

    public static Ref getRef(int refnum) {
        return tracker.get(refnum);
    }

    static void decRef(int refnum) {
        tracker.dec(refnum);
    }

    /** Synthetic accessor used by inner classes. */
    static Logger access$000() {
        return log;
    }

    // ---------------------------------------------------------------
    // Interfaces
    // ---------------------------------------------------------------

    public interface GoObject {
        int incRefnum();
    }

    public interface Proxy extends GoObject {
    }

    // ---------------------------------------------------------------
    // Reference classes
    // ---------------------------------------------------------------

    public static final class Ref {
        public final int refnum;
        private int refcnt;
        public final Object obj;

        Ref(int refnum, Object obj) {
            this.refnum = refnum;
            this.obj = obj;
        }

        void inc() {
            refcnt++;
        }

        // Synthetic accessors for RefTracker inner-class access
        static int access$110(Ref r) {
            return r.refcnt--;
        }

        static int access$100(Ref r) {
            return r.refcnt;
        }
    }

    static final class GoRef extends PhantomReference<GoObject> {
        final int refnum;

        GoRef(int refnum, GoObject obj, GoRefQueue queue) {
            super(obj, queue);
            this.refnum = refnum;
        }
    }

    static class GoRefQueue extends ReferenceQueue<GoObject> {
        private final Collection<GoRef> refs;

        GoRefQueue() {
            refs = Collections.synchronizedCollection(new HashSet<GoRef>());
            // Background daemon thread that processes collected Go references
            // and notifies the Go runtime to release them.
            Thread t = new Thread(new Runnable() {
                @Override
                public void run() {
                    while (true) {
                        try {
                            GoRef ref = (GoRef) GoRefQueue.this.remove();
                            refs.remove(ref);
                            Seq.destroyRef(ref.refnum);
                        } catch (InterruptedException e) {
                            // continue
                        }
                    }
                }
            });
            t.setName("GoRefQueue");
            t.setDaemon(true);
            t.start();
        }

        void track(int refnum, GoObject obj) {
            refs.add(new GoRef(refnum, obj, this));
        }

        static Collection access$200(GoRefQueue q) {
            return q.refs;
        }
    }

    static final class RefMap {
        private int next;
        private int live;
        private int[] keys;
        private Ref[] objs;

        RefMap() {
            keys = new int[4];
            objs = new Ref[4];
        }

        Ref get(int key) {
            if (key == 0) return null;
            int start = (key & (keys.length - 1));
            for (int i = start; i < start + keys.length; i++) {
                int idx = i & (keys.length - 1);
                if (keys[idx] == key) return objs[idx];
            }
            return null;
        }

        void remove(int key) {
            int start = (key & (keys.length - 1));
            for (int i = start; i < start + keys.length; i++) {
                int idx = i & (keys.length - 1);
                if (keys[idx] == key) {
                    keys[idx] = 0;
                    objs[idx] = null;
                    live--;
                    return;
                }
            }
        }

        void put(int key, Ref ref) {
            if (live >= keys.length / 2) {
                grow();
            }
            int start = (key & (keys.length - 1));
            for (int i = start; i < start + keys.length; i++) {
                int idx = i & (keys.length - 1);
                if (keys[idx] == 0) {
                    keys[idx] = key;
                    objs[idx] = ref;
                    live++;
                    return;
                }
            }
            throw new RuntimeException("RefMap: no empty slot (size=" + keys.length + ")");
        }

        private void grow() {
            int newSize = keys.length * 2;
            int[] newKeys = new int[newSize];
            Ref[] newObjs = new Ref[newSize];
            for (int i = 0; i < keys.length; i++) {
                int k = keys[i];
                if (k == 0) continue;
                int start = (k & (newKeys.length - 1));
                for (int j = start; j < start + newKeys.length; j++) {
                    int idx = j & (newKeys.length - 1);
                    if (newKeys[idx] == 0) {
                        newKeys[idx] = k;
                        newObjs[idx] = objs[i];
                        break;
                    }
                }
            }
            keys = newKeys;
            objs = newObjs;
        }

        @SuppressWarnings("unused")
        private static int roundPow2(int n) {
            n -= 1;
            n |= n >> 1;
            n |= n >> 2;
            n |= n >> 4;
            n |= n >> 8;
            n |= n >> 16;
            return n + 1;
        }
    }

    static final class RefTracker {
        // Java object refnums start at REF_OFFSET (one past NULL_REFNUM).
        private static final int REF_OFFSET = NULL_REFNUM + 1;
        private int next = REF_OFFSET;
        private final RefMap javaObjs = new RefMap();
        private final IdentityHashMap<Object, Integer> javaRefs = new IdentityHashMap<>();

        synchronized int inc(Object o) {
            Integer refnum = javaRefs.get(o);
            if (refnum == null) {
                refnum = next++;
                javaObjs.put(refnum, new Ref(refnum, o));
                javaRefs.put(o, refnum);
            } else {
                javaObjs.get(refnum).inc();
            }
            return refnum;
        }

        synchronized void incRefnum(int refnum) {
            Ref ref = javaObjs.get(refnum);
            if (ref != null) ref.inc();
        }

        synchronized void dec(int refnum) {
            Ref ref = javaObjs.get(refnum);
            if (ref == null) return;
            if (Ref.access$110(ref) == 0) {
                javaObjs.remove(refnum);
                javaRefs.remove(ref.obj);
            }
        }

        synchronized Ref get(int refnum) {
            return javaObjs.get(refnum);
        }
    }
}
