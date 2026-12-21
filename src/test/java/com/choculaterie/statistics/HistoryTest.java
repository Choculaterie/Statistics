package com.choculaterie.statistics;

import com.google.gson.Gson;

public class HistoryTest {
    @org.junit.Test
    public void separateLocationsAndPersistSessions() {
        History h = new History();
        var a = h.join("one", "Home", true, 10);
        a.play(5000, "overworld", "survival");
        a.play(2000, "the_end", "creative");
        h.join("two", "Home", false, 20).play(600, "overworld", "survival");
        h.join("one", "Renamed", true, 30).play(1000, "overworld", "survival");
        a.stats.put("minecraft.custom:minecraft.jump", new History.Counter(3, "3"));
        Gson json = new Gson();
        History restored = json.fromJson(json.toJson(h), History.class);
        assert restored.device.equals(h.device);
        assert restored.places.size() == 2;
        var p = restored.places.get("one");
        assert p.first == 10 && p.last == 30 && p.sessions == 2;
        assert p.longest == 7000 && p.time == 8000 && p.current == 1000;
        assert p.name.equals("Renamed") && p.solo;
        assert p.dimensions.get("overworld") == 6000 && p.modes.get("creative") == 2000;
        assert p.days.values().stream().mapToLong(Long::longValue).sum() == 8000;
        assert p.stats.equals(a.stats);
        assert restored.places.get("two").time == 600;
    }

    @org.junit.Test
    public void combineWithoutReuploadingOrAddingLifetimeCounters() {
        History local = new History();
        History remote = new History();
        local.join("folder", "Home", true, 1);
        remote.join("folder", "Home", true, 2);
        var a = local.join("server", "Shared", false, 10);
        var b = remote.join("server", "Shared", false, 20);
        a.play(500, "overworld", "survival");
        b.play(600, "overworld", "creative");
        a.stats.put("jump", new History.Counter(5, "5"));
        b.stats.put("jump", new History.Counter(8, "8"));
        var combined = local.combined(java.util.List.of(remote, local, remote));
        var sum = combined.get("server");
        assert combined.size() == 2;
        assert combined.get("folder").sessions == 2;
        assert sum.time == 1100 && sum.sessions == 2 && sum.longest == 600;
        assert sum.stats.get("jump").raw() == 8;
        assert sum.dimensions.get("overworld") == 1100;
        assert a.time == 500 && b.time == 600 && local.places.size() == 2;
        assert local.combined(java.util.List.of(remote)).get("server").time == 1100;
    }

    @org.junit.Test
    public void groupVanillaColumnsByRegistryName() {
        var counters = new java.util.HashMap<String, History.Counter>();
        int n = 0;
        for (String column : Breakdown.ITEMS) {
            counters.put("minecraft." + column + ":minecraft.dirt", new History.Counter(++n, "" + n));
        }
        counters.put("minecraft.killed:minecraft.sheep", new History.Counter(3, "3"));
        counters.put("minecraft.killed_by:minecraft.zombie", new History.Counter(2, "2"));
        counters.put("minecraft.custom:minecraft.jump", new History.Counter(10, "10"));
        var items = Breakdown.group(counters, Breakdown.ITEMS);
        var mobs = Breakdown.group(counters, Breakdown.MOBS);
        org.junit.Assert.assertEquals(1, items.size());
        org.junit.Assert.assertArrayEquals(new int[]{1,2,3,4,5,6}, items.get("minecraft.dirt"));
        org.junit.Assert.assertEquals(2, mobs.size());
        org.junit.Assert.assertArrayEquals(new int[]{3,0}, mobs.get("minecraft.sheep"));
        org.junit.Assert.assertArrayEquals(new int[]{0,2}, mobs.get("minecraft.zombie"));
    }

    @org.junit.Test
    public void absorbedProfilesAreCountedOnce() {
        History kept = new History();
        History old = new History();
        kept.join("world", "Home", true, 10).play(1000, "overworld", "survival");
        old.join("world", "Home", true, 5).play(400, "overworld", "survival");
        old.join("server", "Shared", false, 6).play(300, "overworld", "survival");
        History uploadedBeforeMigration = new Gson().fromJson(new Gson().toJson(old), History.class);
        kept.absorb(old);
        org.junit.Assert.assertEquals(java.util.List.of(old.device), kept.retired);
        org.junit.Assert.assertEquals(1400, kept.places.get("world").time);
        org.junit.Assert.assertEquals(2, kept.places.get("world").sessions);
        var combined = kept.combined(java.util.List.of(uploadedBeforeMigration));
        org.junit.Assert.assertEquals(1400, combined.get("world").time);
        org.junit.Assert.assertEquals(300, combined.get("server").time);
        History other = new History();
        var seen = other.combined(java.util.List.of(kept, uploadedBeforeMigration));
        org.junit.Assert.assertEquals(1400, seen.get("world").time);
    }

    @org.junit.Test
    public void oldHistoryWithoutRetiredFieldStillLoads() {
        History h = new Gson().fromJson("{\"device\":\"a\",\"places\":{}}", History.class);
        h.combined(java.util.List.of());
    }

    @org.junit.Test
    public void soloIdsSeparateSameFolderWithDifferentSeeds() {
        assert !Statistics.soloId("New World", 1).equals(Statistics.soloId("New World", 2));
        assert Statistics.soloId("New World", 1).equals(Statistics.soloId("New World", 1));
    }
}
