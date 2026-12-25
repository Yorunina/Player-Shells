package com.ultramega.playershells.events;

final class BasinLight {
    private BasinLight() {}

    static float ease(float t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    static float height(float tick, float charge) {
        return .119f + .017f * (float) Math.sin(tick * Math.PI / 40) + .128f * charge;
    }

    static float charge(float age) {
        return ease(age / 10);
    }

    static float radius(float age) {
        return .351f - .266f * ease((age - 18) / 6);
    }

    static float flight(float age) {
        return ease(age / 14);
    }
}
