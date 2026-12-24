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

    int next() {
        return delivered < total / NODE ? (int) (delivered % 3) + 1 : 0;
    }

    HuntTide issued() {
        return new HuntTide(total, delivered + 1);
    }
}
