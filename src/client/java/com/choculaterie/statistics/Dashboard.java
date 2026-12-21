package com.choculaterie.statistics;

import com.choculaterie.vanilib.gui.theme.UIDraw;
import com.choculaterie.vanilib.gui.theme.UIIcon;
import com.choculaterie.vanilib.gui.theme.UITheme;
import com.choculaterie.vanilib.gui.widget.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.stats.Stats;
import net.minecraft.world.item.ItemStack;
import com.choculaterie.vanilib.gui.theme.ButtonStyle;
import java.util.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import static com.choculaterie.statistics.Statistics.*;

public final class Dashboard extends Screen {
    private static final String[] TABS = {"Activity", "General", "Items", "Mobs", "All"};
    private final Screen parent;
    private int sortColumn = -1;
    private boolean descending = true;
    private CustomTextField manual;
    private CustomButton applyKey, copyUrl;
    private Map<String, History.Place> locations = history.places;
    private History.Place place = active;
    private int seenRevision = -1;
    private long refreshed;

    private void refreshLocations() {
        locations = Account.locations();
        String current = active == null ? null : history.places.entrySet().stream()
            .filter(e -> e.getValue() == active).map(Map.Entry::getKey).findFirst().orElse(null);
        place = current != null ? locations.get(current) : locations.isEmpty() ? null : total(locations.values());
        if (place == null) tab = 0;
        seenRevision = revision;
        refreshed = System.currentTimeMillis();
    }

    private static Map<String, net.minecraft.stats.Stat<?>> customStats;

    private static History.Place total(Collection<History.Place> places) {
        if (customStats == null) {
            customStats = new HashMap<>();
            Stats.CUSTOM.forEach(stat -> customStats.put(stat.getName(), stat));
        }
        History.Place all = new History.Place();
        all.name = "All Worlds";
        all.first = Long.MAX_VALUE;
        History.Place latest = null;
        for (History.Place p : places) {
            all.time += p.time;
            all.sessions += p.sessions;
            all.first = Math.min(all.first, p.first);
            all.longest = Math.max(all.longest, p.longest);
            if (latest == null || p.last > latest.last) latest = p;
            p.days.forEach((k, v) -> all.days.merge(k, v, Long::sum));
            p.dimensions.forEach((k, v) -> all.dimensions.merge(k, v, Long::sum));
            p.modes.forEach((k, v) -> all.modes.merge(k, v, Long::sum));
            p.stats.forEach((k, v) -> all.stats.merge(k, v, (a, b) -> {
                int raw = a.raw() + b.raw();
                var stat = customStats.get(k);
                return new History.Counter(raw, stat != null ? stat.format(raw) : Integer.toString(raw));
            }));
        }
        if (latest != null) {
            all.last = latest.last;
            all.current = latest.current;
        }
        return all;
    }

    @Override public void tick() {
        super.tick();
        if (seenRevision != revision || System.currentTimeMillis() - refreshed > 1000) {
            boolean had = place != null;
            refreshLocations();
            if (!settings && had != (place != null)) rebuildWidgets();
        }
    }
    private static final int LIST_Y = 80;
    private int listY, rowHeight;
    private static final int SCROLLBAR_WIDTH = UITheme.Dimensions.SCROLLBAR_WIDTH;
    private int tab, offset, left, span, listHeight;
    private ScrollBar scrollBar;

    private int listRight() {
        return left + span - (scrollBar.isVisible() ? SCROLLBAR_WIDTH + 2 : 0);
    }
    private boolean settings, byValue;
    private List<Row> cached;
    private int version;
    private String filter;
    private CustomTextField search;
    private CustomButton login, sync;
    private record Row(String label, String value, long amount, ItemStack stack, int[] counts) {
        Row(String label, String value, long amount) { this(label, value, amount, null, null); }
    }


    public Dashboard(Screen parent) {
        super(Component.literal("Statistics"));
        this.parent = parent;
        request(net.minecraft.client.Minecraft.getInstance());
    }

    private CustomButton button(int x, int y, int w, String name, Runnable click) {
        return addRenderableWidget(new CustomButton(x, y, w, UITheme.Dimensions.BUTTON_HEIGHT, Component.literal(name), b -> click.run()));
    }

    @Override protected void init() {
        refreshLocations();
        cached = null;
        span = Math.min(width - 16, 400);
        left = (width - span) / 2;
        listY = tab == 0 ? 59 : tab == 2 ? LIST_Y + 22 : LIST_Y;
        rowHeight = tab == 2 ? 22 : tab == 3 ? 37 : 18;
        int available = Math.max(1, height - listY - 8);
        listHeight = available < rowHeight ? available : available - available % rowHeight;
        scrollBar = new ScrollBar(left + span - SCROLLBAR_WIDTH, listY, listHeight);
        int btnSize = UITheme.Dimensions.BUTTON_HEIGHT, margin = UITheme.Dimensions.PADDING_SMALL + 1;
        button(margin, margin, btnSize, "", this::onClose).setIcon(UIIcon.ARROW_LEFT);
        if (settings) {
            int mid = width / 2, y = height / 2;
            login = button(mid - 80, y, 160, loginLabel(), this::linkOrUnlink);
            sync = button(mid - 80, y + 26, 160, "Sync Now", Statistics::save).setIcon(UIIcon.REFRESH);
            copyUrl = button(mid - 80, y + 25, 160, "Copy URL", () -> {
                if (Account.authUrl != null) {
                    minecraft.keyboardHandler.setClipboard(Account.authUrl);
                    copyUrl.showSuccess("Copied");
                }
            }).setIcon(UIIcon.CLIPBOARD);
            int fieldWidth = Math.min(300, width - 20);
            manual = addRenderableWidget(new CustomTextField(minecraft, mid - fieldWidth / 2, y + 65,
                fieldWidth - 68, btnSize, Component.empty()));
            manual.setPlaceholder(Component.literal("Paste statistics key here..."));
            manual.setMaxLength(128);
            manual.setOnEnterPressed(this::applyManualKey);
            applyKey = button(mid + fieldWidth / 2 - 64, y + 65, 64, "Apply", this::applyManualKey)
                .setIcon(UIIcon.CHECK).setStyle(ButtonStyle.PRIMARY);
            updateSettings();
            return;
        }
        button(width - margin - btnSize, margin, btnSize, "", () -> {
            settings = true;
            rebuildWidgets();
        }).setIcon(UIIcon.SLIDERS);
        if (place == null) return;
        int gap = UITheme.Dimensions.BUTTON_GAP;
        for (int i = 0; i < TABS.length; i++) {
            int index = i;
            int start = i * (span + gap) / TABS.length;
            int end = (i + 1) * (span + gap) / TABS.length - gap;
            button(left + start, 32, end - start, TABS[i], () -> {
                tab = index;
                byValue = false;
                offset = 0;
                rebuildWidgets();
            }).active = tab != i;
        }
        if (tab == 0) return;
        search = addRenderableWidget(new CustomTextField(minecraft, left, 56, tab == 2 ? span : span - 90,
            btnSize, Component.literal("Search")));
        search.setPlaceholder(Component.literal("Search Statistics"));
        search.setIcon(UIIcon.SEARCH);
        search.setOnChanged(() -> offset = 0);
        if (tab != 2) button(left + span - 86, 56, 86, byValue ? "Highest First" : "A to Z", () -> {
            String query = search.getValue();
            byValue = !byValue;
            offset = 0;
            rebuildWidgets();
            search.setValue(query);
        });
    }

    private ConfirmPopup confirmPopup;

    private void linkOrUnlink() {
        if (!Account.linked()) {
            Account.toggle();
            return;
        }
        confirmPopup = new ConfirmPopup(this, "Unlink Choculaterie Account?",
            "Your statistics stay saved. Link again any time.",
            () -> {
                confirmPopup = null;
                Account.toggle();
            }, () -> confirmPopup = null, "Unlink").setConfirmStyle(ButtonStyle.DANGER);
    }

    private void applyManualKey() {
        String key = manual.getValue();
        manual.setValue("");
        Account.applyManualKey(key);
    }

    private void updateSettings() {
        login.setMessage(Component.literal(loginLabel()));
        login.setIcon(Account.linking ? UIIcon.CLOSE : Account.linked() ? UIIcon.LOGOUT : UIIcon.LINK);
        sync.visible = Account.linked();
        sync.active = !Account.uploading;
        copyUrl.visible = Account.authUrl != null && !Account.linked();
        manual.visible = applyKey.visible = !Account.linked();
        applyKey.active = !Account.validating;
        if (Account.linked() && !manual.getValue().isEmpty()) manual.setValue("");
    }

    private String loginLabel() {
        return Account.linking ? "Cancel" : Account.linked() ? "Unlink Account" : "Link Account";
    }

    private static String duration(long millis) {
        long s = millis / 1000;
        if (s < 60) return s + "s";
        if (s < 3600) return "%dm %02ds".formatted(s / 60, s % 60);
        return "%dh %02dm %02ds".formatted(s / 3600, s / 60 % 60, s % 60);
    }

    private static String date(long millis) {
        return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
    }

    private static String pretty(String name) {
        String text = name.replace("minecraft.", "").replace('_', ' ');
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private void activity(List<Row> rows) {
        rows.add(new Row("Play Time", duration(place.time), place.time));
        rows.add(new Row("Sessions", "" + place.sessions, place.sessions));
        rows.add(new Row(active != null ? "Current Session" : "Last Session", duration(place.current), place.current));
        rows.add(new Row("Longest Session", duration(place.longest), place.longest));
        long avg = place.time / Math.max(1, place.sessions);
        rows.add(new Row("Average Session", duration(avg), avg));
        rows.add(new Row("First Played", date(place.first), place.first));
        rows.add(new Row("Last Played", date(place.last), place.last));
        rows.add(new Row("Days Played", "" + place.days.size(), place.days.size()));
        place.dimensions.forEach((k,v) -> rows.add(new Row(pretty(k), duration(v), v)));
        place.modes.forEach((k,v) -> rows.add(new Row(pretty(k), duration(v), v)));
        new TreeMap<>(place.days).descendingMap().forEach((k,v) -> rows.add(new Row(k, duration(v), v)));
    }

    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubled) {
        if (confirmPopup != null) return confirmPopup.mouseClicked(event.x(), event.y(), event.button());
        if (getFocused() instanceof CustomTextField field && !field.isMouseOver(event.x(), event.y())) setFocused(null);
        if (!settings && event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT && tab == 2) {
            int selected = VanillaRows.headerAt(left, listRight(), LIST_Y, event.x(), event.y());
            if (selected >= 0) {
                if (sortColumn == selected && !descending) sortColumn = -1;
                else {
                    descending = sortColumn != selected || !descending;
                    sortColumn = selected;
                }
                offset = 0;
                cached = null;
                UIDraw.playClick();
                return true;
            }
        }
        return super.mouseClicked(event, doubled);
    }

    private void counters(List<Row> rows) {
        if (tab == 2 || tab == 3) {
            Breakdown.group(place.stats, tab == 2 ? Breakdown.ITEMS : Breakdown.MOBS).forEach((id, values) -> {
                ItemStack stack = tab == 2 ? VanillaRows.stack(id) : ItemStack.EMPTY;
                String label = tab == 3 ? Component.translatableWithFallback("entity." + id, pretty(id)).getString()
                    : stack.isEmpty() ? pretty(id) : stack.getHoverName().getString();
                rows.add(new Row(label, "", Arrays.stream(values).asLongStream().sum(), stack, values));
            });
            rows.sort(Comparator.comparing(Row::label, String.CASE_INSENSITIVE_ORDER));
            if (tab == 2 && sortColumn >= 0) {
                Comparator<Row> sort = Comparator.comparingInt(row -> row.counts[sortColumn]);
                rows.sort(descending ? sort.reversed() : sort);
            }
            return;
        }
        var stats = new TreeMap<>(place.stats);
        if (tab == 1 || tab == 4)
            Stats.CUSTOM.forEach(stat -> stats.putIfAbsent(stat.getName(), new History.Counter(0, stat.format(0))));
        stats.forEach((key, counter) -> {
            String[] parts = key.split(":", 2);
            String kind = parts[0].replace("minecraft.", "");
            int group = switch (kind) {
                case "custom" -> 1;
                case "killed", "killed_by" -> 3;
                default -> 2;
            };
            if (tab != group && tab != 4) return;
            String name = parts.length == 2 ? parts[1] : key;
            String prefix = group == 3 ? "entity." : kind.equals("mined") ? "block." : "item.";
            String fallback = Component.translatableWithFallback("block." + name, pretty(name)).getString();
            String label = group == 1 ? Component.translatableWithFallback("stat." + name, pretty(name)).getString()
                : pretty(kind) + " • " + Component.translatableWithFallback(prefix + name, fallback).getString();
            rows.add(new Row(label, counter.formatted(), counter.raw()));
        });
        rows.sort(Comparator.comparing(Row::label, String.CASE_INSENSITIVE_ORDER));
    }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (settings || !scrollBar.isVisible() || x < left || x >= left + span ||
            y < listY || y >= listY + listHeight) return super.mouseScrolled(x, y, dx, dy);
        offset = Math.max(0, offset - (int)Math.round(dy * rowHeight * 3));
        return true;
    }

    @Override public void onClose() {
        if (confirmPopup != null) { confirmPopup = null; return; }
        if (settings) { settings = false; rebuildWidgets(); }
        else minecraft.gui.setScreen(parent);
    }

    private void drawSettings(GuiGraphicsExtractor g) {
        center(g, "Settings", 12, UITheme.Colors.TEXT_HIGHLIGHT);
        int top = height / 2 - 66;
        g.fill(width / 2 - 85, top + 11, width / 2 + 85, top + 12, UITheme.Colors.ACCENT_DARK);
        center(g, "Choculaterie Account", top, UITheme.Colors.ACCENT);
        if (Account.linking) {
            center(g, "Approve the request in your browser.", top + 20, UITheme.Colors.TEXT_PRIMARY);
        } else if (Account.linked()) {
            center(g, "Your statistics sync automatically.", top + 20, UITheme.Colors.TEXT_PRIMARY);
        } else {
            center(g, "Link your account to view your statistics", top + 17, UITheme.Colors.TEXT_PRIMARY);
            center(g, "on your profile and other devices.", top + 29, UITheme.Colors.TEXT_PRIMARY);
        }
        center(g, Account.status, top + 48, Account.linking ? UITheme.Palette.GOLD : UITheme.Colors.TEXT_SUBTITLE);
        if (!Account.linked()) center(g, "Or paste your statistics key manually", height / 2 + 51, UITheme.Colors.TEXT_SUBTITLE);
        if (!warning.isEmpty()) center(g, warning, height - 12, UITheme.Colors.ERROR_TEXT);
    }

    private void center(GuiGraphicsExtractor g, String text, int y, int color) {
        UIDraw.text(g, text, (width - font.width(text)) / 2, y, color);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g, int x, int y, float delta) {
        if (settings) updateSettings();
        if (confirmPopup != null) {
            super.extractRenderState(g, -1, -1, delta);
            drawSettings(g);
            g.nextStratum();
            confirmPopup.extractRenderState(g, x, y, delta);
            return;
        }
        super.extractRenderState(g, x, y, delta);
        if (settings) {
            drawSettings(g);
            return;
        }
        center(g, font.plainSubstrByWidth(place == null ? "Statistics" : place.name, width - 70), 12, UITheme.Colors.TEXT_HIGHLIGHT);
        if (place == null) {
            center(g, "No statistics yet", height / 2, UITheme.Colors.TEXT_SUBTITLE);
            return;
        }
        String query = tab == 0 ? "" : search.getValue().toLowerCase(Locale.ROOT);
        if (tab == 0 || cached == null || version != revision || !query.equals(filter)) {
            cached = new ArrayList<>();
            if (tab == 0) activity(cached); else counters(cached);
            cached.removeIf(r -> !r.label.toLowerCase(Locale.ROOT).contains(query));
            if (byValue) cached.sort(Comparator.comparingLong(Row::amount).reversed());
            version = revision;
            filter = query;
        }
        List<Row> rows = cached;
        int contentHeight = rows.size() * rowHeight;
        int max = Math.max(0, contentHeight - listHeight);
        offset = Math.min(Math.round((float) offset / rowHeight) * rowHeight, max);
        scrollBar.setScrollData(contentHeight, listHeight);
        if (scrollBar.isVisible()) {
            if (!scrollBar.isDragging()) scrollBar.setScrollPercentage((double) offset / max);
            if (scrollBar.updateAndRender(g, x, y, delta, minecraft.getWindow().handle()))
                offset = (int) Math.round(scrollBar.getScrollPercentage() * max / rowHeight) * rowHeight;
        }
        int edge = listRight();
        if (tab == 2) VanillaRows.headers(g, left, edge, LIST_Y, x, y, sortColumn, descending);
        if (rows.isEmpty()) center(g, "No statistics found", listY + 10, UITheme.Colors.TEXT_SUBTITLE);
        g.enableScissor(left, listY, edge, listY + listHeight);
        for (int i = offset / rowHeight; i < rows.size(); i++) {
            int top = listY + i * rowHeight - offset;
            if (top >= listY + listHeight) break;
            Row row = rows.get(i);
            int color = i % 2 == 0 ? 0xffffffff : 0xffb8b8b8;
            if (tab == 2) {
                VanillaRows.item(g, font, left, edge, top, x, y >= listY && y < listY + listHeight ? y : -1, row.label, row.stack, row.counts, color);
            } else if (tab == 3) {
                VanillaRows.mob(g, font, left, edge, top, row.label, row.counts);
            } else {
                int right = edge - 5 - font.width(row.value);
                UIDraw.text(g, font.plainSubstrByWidth(row.label, right - left - 10), left + 5, top + 4, color);
                UIDraw.text(g, row.value, right, top + 4, color);
            }
        }
        g.disableScissor();
    }
}
