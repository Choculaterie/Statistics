package com.choculaterie.statistics;

import java.util.*;

final class History {
    String device = UUID.randomUUID().toString();
    Map<String, Place> places = new LinkedHashMap<>();
    List<String> retired = new ArrayList<>();

    record Counter(int raw, String formatted) {}

    static final String PLAY_TIME = "minecraft.custom:minecraft.play_time";

    static final class Place {
        String name;
        String icon;
        boolean solo;
        long first, last, sessions, time, longest, current;
        Map<String, Long> days = new TreeMap<>();
        Map<String, Long> dimensions = new TreeMap<>();
        Map<String, Long> modes = new TreeMap<>();
        Map<String, Counter> stats = new TreeMap<>();
        Map<String, Long> counts = new TreeMap<>();
        Map<String, Long> highs = new TreeMap<>();
        Map<String, Long> lows = new TreeMap<>();
        Set<String> met = new TreeSet<>();
        long life;
        long statsTime = -1;
        transient boolean aggregate;
        transient long tracked;

        long trackedTime() {
            return aggregate ? tracked : time;
        }

        long playTime() {
            Counter vanilla = stats.get(PLAY_TIME);
            return !aggregate && vanilla != null && vanilla.raw() > 0 ? vanilla.raw() * 50L + sinceStats() : time;
        }

        long sinceStats() {
            return statsTime < 0 ? 0 : Math.max(0, time - statsTime);
        }

        private void add(Place p) {
            if (sessions == 0 || p.first < first) first = p.first;
            if (p.last >= last) {
                last = p.last;
                name = p.name;
                solo = p.solo;
                current = p.current;
                if (p.icon != null) icon = p.icon;
                life = p.life;
                stats.putAll(p.stats);
            } else {
                if (icon == null) icon = p.icon;
                p.stats.forEach(stats::putIfAbsent);
            }
            sessions += p.sessions;
            time += p.time;
            longest = Math.max(longest, p.longest);
            p.days.forEach((k,v) -> days.merge(k, v, Long::sum));
            p.modes.forEach((k,v) -> modes.merge(k, v, Long::sum));
            p.dimensions.forEach((k,v) -> dimensions.merge(k, v, Long::sum));
            if (p.counts != null) p.counts.forEach((k,v) -> counts.merge(k, v, Long::sum));
            if (p.highs != null) p.highs.forEach((k,v) -> highs.merge(k, v, Math::max));
            if (p.lows != null) p.lows.forEach((k,v) -> lows.merge(k, v, Math::min));
            if (p.met != null) met.addAll(p.met);
        }

        void play(long elapsed, String dimension, String mode) {
            String day = java.time.Instant.ofEpochMilli(last).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString();
            days.merge(day, elapsed, Long::sum);
            current += elapsed;
            longest = Math.max(current, longest);
            time += elapsed;
            dimensions.merge(dimension, elapsed, Long::sum);
            modes.merge(mode, elapsed, Long::sum);
        }
    }

    static Place merge(Place a, Place b) {
        Place sum = new Place();
        sum.add(a);
        sum.add(b);
        Place latest = b.last >= a.last ? b : a;
        sum.statsTime = latest.statsTime < 0 ? -1 : sum.time - latest.sinceStats();
        return sum;
    }

    void absorb(History other) {
        other.places.forEach((id, p) -> places.merge(id, p, History::merge));
        if (!other.device.equals(device) && !retired.contains(other.device)) retired.add(other.device);
        if (other.retired != null) other.retired.forEach(id -> {
            if (!id.equals(device) && !retired.contains(id)) retired.add(id);
        });
    }

    Map<String, Place> combined(Collection<History> others) {
        Map<String, Place> result = new LinkedHashMap<>(places);
        Set<String> skip = new HashSet<>();
        skip.add(device);
        if (retired != null) skip.addAll(retired);
        for (History remote : others) if (remote.retired != null) skip.addAll(remote.retired);
        Set<String> included = new HashSet<>();
        for (History remote : others) {
            if (skip.contains(remote.device) || !included.add(remote.device)) continue;
            remote.places.forEach((id, p) -> result.merge(id, p, History::merge));
        }
        return result;
    }

    Place join(String id, String name, boolean solo, long now) {
        Place p = places.computeIfAbsent(id, ignored -> new Place());
        if (p.sessions++ == 0) p.first = now;
        p.name = name;
        p.last = now;
        p.current = 0;
        p.solo = solo;
        return p;
    }
}
