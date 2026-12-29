package io.github.luze0y.fucsuperx; // Origin Lite modified this FucSuperX file on 2026-12-23. GPL-3.0. See THIRD_PARTY_NOTICES.md.

final class SbGlyph {
    static float number(String value, float fallback, float min, float max) {
        if (value == null) return fallback;
        try {
            float parsed = Float.parseFloat(value.trim());
            return !Float.isFinite(parsed) ? fallback : Math.max(min, Math.min(max, parsed));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
