package com.choculaterie.statistics;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

public class DashboardGameTest implements FabricClientGameTest {
    private static Object field(Object o, String name) {
        try {
            var f = Dashboard.class.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(o);
        } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
    }

    @Override public void runTest(ClientGameTestContext ctx) {
      try (var world = ctx.worldBuilder().create()) {
        ctx.waitFor(mc -> Statistics.active != null);
        ctx.runOnClient(mc -> {
            var p = Statistics.active;
            String[][] items = {{"dirt", "1"}, {"tall_grass", "4"}, {"short_grass", "2"}, {"wheat_seeds", "0"}};
            for (String[] it : items) {
                int n = Integer.parseInt(it[1]);
                if (n > 0) p.stats.put("minecraft.mined:minecraft." + it[0], new History.Counter(n, "" + n));
                p.stats.put("minecraft.picked_up:minecraft." + it[0], new History.Counter(1, "1"));
            }
            Statistics.revision++;
        });
        ctx.setScreen(() -> new Dashboard(null));
        ctx.waitTicks(5);
        ctx.clickScreenButton("Items");
        ctx.waitTicks(5);
        double scale = ctx.computeOnClient(mc -> mc.getWindow().getGuiScale());
        int[] header = ctx.computeOnClient(mc -> {
            var d = (Dashboard) mc.gui.screen();
            int left = (int) field(d, "left");
            for (int y = 70; y < 110; y++) for (int x = left; x < d.width; x++)
                if (VanillaRows.headerAt(left, left + (int) field(d, "span"), 80, x, y) == 0) return new int[]{x + 4, y + 4};
            throw new AssertionError("header not found");
        });
        ctx.runOnClient(mc -> mc.gui.screen().setFocused((net.minecraft.client.gui.components.EditBox) field(mc.gui.screen(), "search")));
        ctx.waitTicks(3);
        System.out.println("GAMETEST searchFocused=" + ctx.computeOnClient(mc -> ((net.minecraft.client.gui.components.EditBox) field(mc.gui.screen(), "search")).isFocused()));
        ctx.getInput().setCursorPos(header[0] * scale, header[1] * scale);
        ctx.getInput().pressMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
        ctx.waitTicks(3);
        ctx.takeScreenshot("after-sort-click");
        String result = ctx.computeOnClient(mc -> {
            var d = (Dashboard) mc.gui.screen();
            return "sortColumn=" + field(d, "sortColumn") + " descending=" + field(d, "descending");
        });
        System.out.println("GAMETEST " + result);
        boolean focusedAfter = ctx.computeOnClient(mc -> ((net.minecraft.client.gui.components.EditBox) field(mc.gui.screen(), "search")).isFocused());
        boolean hasDone = ctx.computeOnClient(mc -> mc.gui.screen().children().stream().anyMatch(w ->
            w instanceof net.minecraft.client.gui.components.AbstractWidget b && b.getMessage().getString().equals("Done")));
        ctx.setScreen(() -> null);
        if (!result.startsWith("sortColumn=0")) throw new AssertionError("Header click did not sort: " + result);
        if (focusedAfter) throw new AssertionError("Search kept focus after clicking elsewhere");
        if (hasDone) throw new AssertionError("Done button is still there");
      }
    }
}
