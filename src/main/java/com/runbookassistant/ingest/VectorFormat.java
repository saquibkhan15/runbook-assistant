package com.runbookassistant.ingest;

/** Formats a float vector as a pgvector literal, e.g. [0.1,0.2,0.3]. */
public final class VectorFormat {
    private VectorFormat() {}

    public static String toLiteral(float[] v) {
        StringBuilder sb = new StringBuilder(v.length * 10).append('[');
        for (int i = 0; i < v.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(v[i]);
        }
        return sb.append(']').toString();
    }
}
