package com.choculaterie.statistics;

import java.util.*;

final class Breakdown {
    static final List<String> ITEMS = List.of("mined", "broken", "crafted", "used", "picked_up", "dropped");
    static final List<String> MOBS = List.of("killed", "killed_by");

    static Map<String, int[]> group(Map<String, History.Counter> stats, List<String> columns) {
        Map<String, int[]> grouped = new TreeMap<>();
        stats.forEach((key, value) -> {
            int split = key.indexOf(':');
            if (split < 0 || split == key.length() - 1) return;
            int column = columns.indexOf(key.substring(0, split).replace("minecraft.", ""));
            if (column < 0 || value.raw() == 0) return;
            grouped.computeIfAbsent(key.substring(split + 1), id -> new int[columns.size()])[column] = value.raw();
        });
        return grouped;
    }
}
