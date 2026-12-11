package main.java;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

import htsjdk.samtools.SAMRecord;

/**
 * The reads of one reference that wait for their duplicate decision.
 *
 * Reads come out in the order of {@link SAMRecordPositionAndQualityComparator}: by alignment
 * start, best quality first. They are also indexed by alignment start and by alignment end:
 * every duplicate rule asks for an equal start or an equal end, so the candidates of a read are
 * found without scanning the whole buffer, which holds thousands of reads in deep regions such
 * as chrM (issue #9).
 */
public final class ReadBuffer {

    /** A buffered read and what has been decided about it. */
    public static final class Entry {
        public final int start;
        public final int end;
        public final SAMRecord record;
        /** Its duplicate group has been resolved: it is removed, unless it is the read written. */
        boolean discarded;
        /** The read written for its duplicate group. */
        boolean written;
        // positions in the index lists, so that removal takes constant time
        private int startSlot;
        private int endSlot;

        private Entry(SAMRecord record) {
            this.record = record;
            this.start = record.getAlignmentStart();
            this.end = record.getAlignmentEnd();
        }
    }

    private static final Comparator<Entry> ORDER =
        Comparator.comparing((Entry e) -> e.record, new SAMRecordPositionAndQualityComparator());

    private final PriorityQueue<Entry> queue = new PriorityQueue<>(1000, ORDER);
    private final Map<Integer, ArrayList<Entry>> byStart = new HashMap<>();
    private final Map<Integer, ArrayList<Entry>> byEnd = new HashMap<>();

    public void add(SAMRecord record) {
        Entry e = new Entry(record);
        queue.add(e);
        e.startSlot = insert(byStart, e.start, e);
        e.endSlot = insert(byEnd, e.end, e);
    }

    /** The first read: lowest alignment start, then best quality. */
    public Entry peek() {
        return queue.peek();
    }

    public Entry poll() {
        Entry e = queue.poll();
        if (e != null) {
            remove(byStart, e.start, e.startSlot, true);
            remove(byEnd, e.end, e.endSlot, false);
        }
        return e;
    }

    public int size() {
        return queue.size();
    }

    public boolean isEmpty() {
        return queue.isEmpty();
    }

    /** The buffered reads with this alignment start, in no particular order. Read-only. */
    public List<Entry> withStart(int start) {
        List<Entry> list = byStart.get(start);
        return list == null ? Collections.emptyList() : Collections.unmodifiableList(list);
    }

    /** The buffered reads with this alignment end, in no particular order. Read-only. */
    public List<Entry> withEnd(int end) {
        List<Entry> list = byEnd.get(end);
        return list == null ? Collections.emptyList() : Collections.unmodifiableList(list);
    }

    private static int insert(Map<Integer, ArrayList<Entry>> index, int key, Entry e) {
        ArrayList<Entry> list = index.computeIfAbsent(key, k -> new ArrayList<>(2));
        list.add(e);
        return list.size() - 1;
    }

    /** Removes e by moving the last entry of its list into its slot. */
    private static void remove(Map<Integer, ArrayList<Entry>> index, int key, int slot, boolean startIndex) {
        ArrayList<Entry> list = index.get(key);
        Entry last = list.remove(list.size() - 1);
        if (slot < list.size()) {
            list.set(slot, last);
            if (startIndex) { last.startSlot = slot; } else { last.endSlot = slot; }
        }
        if (list.isEmpty()) {
            index.remove(key);
        }
    }
}
