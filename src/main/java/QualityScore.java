package main.java;

import htsjdk.samtools.SAMRecord;

/** Sum of ASCII-encoded base qualities (Phred+33), computed once per record and cached. */
public final class QualityScore {
    private static final Object KEY = new Object();
    private QualityScore() {}
    public static int of(SAMRecord r) {
        Object cached = r.getTransientAttribute(KEY);
        if (cached != null) { return (Integer) cached; }
        byte[] q = r.getBaseQualities();
        int s;
        if (q.length == 0) {
            s = '*';  // htsjdk renders missing qualities as "*"
        } else {
            s = 33 * q.length;
            for (byte b : q) { s += b; }
        }
        r.setTransientAttribute(KEY, s);
        return s;
    }
}
