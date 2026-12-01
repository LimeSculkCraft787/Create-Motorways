package com.sculkcrafterthefirst.motorways;

import java.util.ArrayList;
import java.util.List;

public enum AreaType {
    STOP_LINE("stop_line"),
    CROSSWALK("crosswalk");

    public final String id;

    AreaType(String id) {
        this.id = id;
    }

    // Seitliche Streifen innerhalb von l0..l1: Haltelinie = durchgehend, Zebrastreifen = Balken mit Lücken
    public List<double[]> latIntervals(double l0, double l1) {
        List<double[]> list = new ArrayList<>();
        if (this == STOP_LINE) {
            list.add(new double[] { l0, l1 });
            return list;
        }
        double bar = Config.ZEBRA_BAR.get();
        double gap = Config.ZEBRA_GAP.get();
        for (double a = l0; a < l1 - 1e-6; a += bar + gap) {
            list.add(new double[] { a, Math.min(a + bar, l1) });
        }
        return list;
    }

    public static AreaType byId(String id) {
        for (AreaType t : values()) {
            if (t.id.equals(id)) {
                return t;
            }
        }
        return null;
    }
}
