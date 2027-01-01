package com.ultramega.playershells;

record HuntTide(long total, long delivered) {
    private static final int UNITS = 24;
    private static final int NODE = 50 * UNITS;
    private static final int ROUND = 3 * NODE;

    static int gain(int interval, int count) {
        return interval * UNITS / count;
    }

    int charge() {
        return (int) (total % ROUND);
    }

    HuntTide add(int units) {
        return new HuntTide(total + units, delivered);
    }

    int crossed(HuntTide after) {
        return total / NODE == after.total / NODE ? 0 : charge() / NODE + 1;
    }

    long nextGate(boolean finalOnly) {
        final long next = finalOnly ? (delivered / 3 + 1) * 3 : delivered + 1;
        return next <= total / NODE ? next : 0;
    }
}
