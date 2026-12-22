package com.choculaterie.statistics;

import com.choculaterie.vanilib.gui.theme.UIDraw;
import com.choculaterie.vanilib.gui.theme.UIIcon;
import com.choculaterie.vanilib.gui.theme.UITheme;
import com.choculaterie.vanilib.gui.widget.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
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
        all.aggregate = true;
        all.first = Long.MAX_VALUE;
        History.Place latest = null;
        for (History.Place p : places) {
            all.time += p.playTime();
            all.tracked += p.time;
            all.sessions += p.sessions;
            if (p.first > 0) all.first = Math.min(all.first, p.first);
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
        if (all.first == Long.MAX_VALUE) all.first = 0;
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
    private static final int HEADER = 33;
    private static final int LIST_Y = 86;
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


    private boolean settingsOnly;

    static Dashboard settings(Screen parent) {
        Dashboard dashboard = new Dashboard(parent);
        dashboard.settings = dashboard.settingsOnly = true;
        Account.refreshProfile();
        return dashboard;
    }

    public Dashboard(Screen parent) {
        super(Component.literal("Statistics"));
        this.parent = parent;
        request(net.minecraft.client.Minecraft.getInstance());
        LocalWorlds.refresh();
    }

    private CustomButton button(int x, int y, int w, String name, Runnable click) {
        return addRenderableWidget(new CustomButton(x, y, w, UITheme.Dimensions.BUTTON_HEIGHT, Component.literal(name), b -> click.run()));
    }

    @Override protected void init() {
        refreshLocations();
        cached = null;
        span = Math.min(width - 16, 400);
        left = (width - span) / 2;
        listY = tab == 0 ? 65 : tab == 2 ? LIST_Y + 22 : LIST_Y;
        rowHeight = tab == 2 ? 22 : tab == 3 ? 37 : 18;
        int available = Math.max(1, height - listY - 8);
        listHeight = available < rowHeight ? available : available - available % rowHeight;
        scrollBar = new ScrollBar(left + span - SCROLLBAR_WIDTH, listY, listHeight);
        int btnSize = UITheme.Dimensions.BUTTON_HEIGHT, margin = UITheme.Dimensions.PADDING_SMALL + 1;
        button(margin, margin, btnSize, "", this::onClose).setIcon(UIIcon.ARROW_LEFT);
        if (settings) {
            initSettings(btnSize, margin);
            updateSettings();
            return;
        }
        button(width - margin - btnSize, margin, btnSize, "", () -> {
            Account.refreshProfile();
            settings = true;
            rebuildWidgets();
        }).setIcon(UIIcon.SLIDERS);
        if (place == null) return;
        int gap = UITheme.Dimensions.BUTTON_GAP;
        for (int i = 0; i < TABS.length; i++) {
            int index = i;
            int start = i * (span + gap) / TABS.length;
            int end = (i + 1) * (span + gap) / TABS.length - gap;
            button(left + start, HEADER + 5, end - start, TABS[i], () -> {
                tab = index;
                byValue = false;
                offset = 0;
                rebuildWidgets();
            }).active = tab != i;
        }
        if (tab == 0) return;
        search = addRenderableWidget(new CustomTextField(minecraft, left, 62, tab == 2 ? span : span - 90,
            btnSize, Component.literal("Search")));
        search.setPlaceholder(Component.literal("Search Statistics"));
        search.setIcon(UIIcon.SEARCH);
        search.setOnChanged(() -> offset = 0);
        if (tab != 2) button(left + span - 86, 62, 86, byValue ? "Highest First" : "A to Z", () -> {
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

    private static final int LINE_H = 10;
    private static final String INTRO = "Link this client to your Choculaterie account to sync your statistics.";
    private static final String[] STEPS = {
        "1. A browser window will open. Sign in and click Approve.",
        "2. Once approved, your statistics sync automatically." };
    private static final String HINT_URL = "Browser didn't open? Copy the URL and paste it manually.";
    private static final String HINT_KEY = "Or paste your statistics key manually if the mod didn't receive it.";
    private static final String NOTE = "Your statistics sync automatically.";
    private static final int AVATAR_GAP = 6;
    private int contentW = 320, accountRowY, linkRowY, stepsY, hintY;
    private int preferencesRowY, prefButtonsY, noteY, prefCols = 2, avatarSize, avatarSpace;
    private boolean shownLinked;
    private CustomButton indicatorBtn, backgroundBtn;
    private final LoadingSpinner avatarSpinner = new LoadingSpinner(0, 0);

    private void initSettings(int rowH, int margin) {
        int cx = width / 2, btnW = 120, gap = UITheme.Dimensions.BUTTON_GAP;
        contentW = Math.max(120, Math.min(320, width - UITheme.Dimensions.PADDING * 4));
        int top = margin + rowH + UITheme.Dimensions.PADDING;
        shownLinked = Account.linked();
        int prefW = Math.max(Math.max(font.width("Sync message Off"), font.width("Background Transparent")),
            font.width("Sync Now")) + 16;
        if (shownLinked) {
            prefCols = prefW * 2 + gap <= width - UITheme.Dimensions.PADDING * 2 ? 2 : 1;
            int prefRowCount = (3 + prefCols - 1) / prefCols;
            int prefRows = rowH * prefRowCount + gap * (prefRowCount - 1);
            int fixedH = 52 + rowH + 22 + prefRows + 14 + lineCount(NOTE) * LINE_H;
            int avail = height - top - UITheme.Dimensions.PADDING;
            avatarSize = 0;
            for (int size : new int[] { 64, 48, 32 }) {
                if (fixedH + size + AVATAR_GAP + 12 <= avail) {
                    avatarSize = size;
                    break;
                }
            }
            avatarSpace = avatarSize > 0 ? avatarSize + AVATAR_GAP : 0;
            int sectionGap = Math.max(12, Math.min(36, avail - fixedH - avatarSpace));
            int prefTitle = 52 + avatarSpace + rowH + sectionGap;
            int note = prefTitle + 22 + prefRows + 14;
            int contentH = note + lineCount(NOTE) * LINE_H;
            accountRowY = Math.max(top, (height - contentH) / 2);
            linkRowY = accountRowY + 52 + avatarSpace;
            preferencesRowY = accountRowY + prefTitle;
            prefButtonsY = preferencesRowY + 22;
            noteY = accountRowY + note;
        } else {
            int link = 22 + lineCount(INTRO) * LINE_H + 20;
            int steps = link + rowH + 16;
            int stepsH = 0;
            for (String step : STEPS) stepsH += lineCount(step) * LINE_H + 4;
            int hints = link + 56;
            int hintsH = (lineCount(HINT_URL) + lineCount(HINT_KEY)) * LINE_H + 4;
            int contentH = Math.max(steps + stepsH, hints + hintsH);
            accountRowY = Math.max(top, (height - contentH) / 2);
            linkRowY = accountRowY + link;
            stepsY = accountRowY + steps;
            hintY = accountRowY + hints;
        }
        login = button(cx - btnW / 2, linkRowY, btnW, loginLabel(), this::linkOrUnlink);
        login.setStyle(shownLinked ? ButtonStyle.DANGER : ButtonStyle.PRIMARY).setIcon(shownLinked ? UIIcon.LOGOUT : UIIcon.GLOBE);
        sync = indicatorBtn = backgroundBtn = null;
        if (shownLinked) {
            indicatorBtn = button(prefX(cx, prefW, gap, 0), prefY(rowH, gap, 0), prefW, indicatorLabel(), () -> {
                Prefs.syncMessage = !Prefs.syncMessage;
                Prefs.save();
                indicatorBtn.setMessage(Component.literal(indicatorLabel()));
            });
            backgroundBtn = button(prefX(cx, prefW, gap, 1), prefY(rowH, gap, 1), prefW, backgroundLabel(), () -> {
                Prefs.solidBackground = !Prefs.solidBackground;
                Prefs.save();
                backgroundBtn.setMessage(Component.literal(backgroundLabel()));
            });
            sync = button(prefX(cx, prefW, gap, 2), prefY(rowH, gap, 2), prefW, "Sync Now", Statistics::save).setIcon(UIIcon.REFRESH);
        }
        copyUrl = button(cx - btnW / 2, linkRowY, btnW, "Copy URL", () -> {
            if (Account.authUrl != null) {
                minecraft.keyboardHandler.setClipboard(Account.authUrl);
                copyUrl.showSuccess("Copied");
            }
        }).setIcon(UIIcon.CLIPBOARD);
        int applyW = 58;
        int fieldW = Math.max(80, Math.min(240, width - UITheme.Dimensions.PADDING * 4 - applyW - gap));
        int fieldX = cx - (fieldW + applyW + gap) / 2;
        manual = addRenderableWidget(new CustomTextField(minecraft, fieldX, linkRowY + 28, fieldW, rowH, Component.empty()));
        manual.setPlaceholder(Component.literal("Paste statistics key here..."));
        manual.setMaxLength(128);
        manual.setOnEnterPressed(this::applyManualKey);
        applyKey = button(fieldX + fieldW + gap, linkRowY + 28, applyW, "Apply", this::applyManualKey)
            .setIcon(UIIcon.CHECK).setStyle(ButtonStyle.PRIMARY);
    }

    private int prefX(int cx, int prefW, int gap, int slot) {
        boolean aloneOnRow = prefCols == 2 && slot == 2;
        if (prefCols == 1 || aloneOnRow) return cx - prefW / 2;
        return slot % 2 == 0 ? cx - prefW - gap / 2 : cx + gap - gap / 2;
    }

    private int prefY(int rowH, int gap, int slot) {
        return prefButtonsY + (slot / prefCols) * (rowH + gap);
    }

    private static String indicatorLabel() {
        return Prefs.syncMessage ? "Sync message On" : "Sync message Off";
    }

    private static String backgroundLabel() {
        return Prefs.solidBackground ? "Background Solid" : "Background Transparent";
    }

    private int avatarX() {
        return width / 2 - avatarSize / 2;
    }

    private int avatarY() {
        return accountRowY + 18;
    }

    private boolean isOverAvatar(double x, double y) {
        if (!settings || !shownLinked || avatarSize == 0 || confirmPopup != null || Account.username.isBlank()) return false;
        return x >= avatarX() && x < avatarX() + avatarSize && y >= avatarY() && y < avatarY() + avatarSize;
    }

    private void drawAvatar(GuiGraphicsExtractor g, String who, int mouseX, int mouseY) {
        int x = avatarX(), y = avatarY();
        int pixelSize = (int) Math.round(avatarSize * minecraft.getWindow().getGuiScale());
        net.minecraft.resources.Identifier picture = com.choculaterie.vanilib.util.ProfilePictures.get(Account.pictureUrl, pixelSize);
        if (picture != null) {
            g.blit(picture, x, y, x + avatarSize, y + avatarSize, 0.0f, 1.0f, 0.0f, 1.0f);
        } else if (!Account.profileKnown || com.choculaterie.vanilib.util.ProfilePictures.isLoading(Account.pictureUrl)) {
            g.fill(x, y, x + avatarSize, y + avatarSize, UITheme.Colors.SURFACE);
            avatarSpinner.setPosition(x + avatarSize / 2 - avatarSpinner.getWidth() / 2, y + avatarSize / 2 - avatarSpinner.getHeight() / 2);
            avatarSpinner.extractRenderState(g);
        } else {
            g.fill(x, y, x + avatarSize, y + avatarSize, UITheme.Colors.SURFACE);
            String initial = who.isBlank() ? "?" : who.substring(0, 1).toUpperCase(Locale.ROOT);
            UIDraw.centeredText(g, Component.literal(initial), x + avatarSize / 2, y + avatarSize / 2 - 4, UITheme.Colors.TEXT_MUTED);
        }
        UIDraw.outline(g, x - 1, y - 1, x + avatarSize + 1, y + avatarSize + 1, UITheme.Colors.OUTLINE);
        if (isOverAvatar(mouseX, mouseY)) {
            g.fill(x, y, x + avatarSize, y + avatarSize, 0x88000000);
            UIIcon.PENCIL.drawCentered(g, x + avatarSize / 2, y + avatarSize / 2, UITheme.Colors.TEXT_HIGHLIGHT);
        }
    }

    private void openProfilePicturePage() {
        try {
            String url = "https://choculaterie.com/users/"
                + java.net.URLEncoder.encode(Account.username, java.nio.charset.StandardCharsets.UTF_8).replace("+", "%20")
                + "?section=avatar";
            com.mojang.blaze3d.Blaze3D.openUri(new java.net.URI(url));
        } catch (Exception ignored) {
        }
    }

    private List<net.minecraft.util.FormattedCharSequence> wrap(String text) {
        return font.split(Component.literal(text), contentW);
    }

    private int lineCount(String text) {
        return Math.max(1, wrap(text).size());
    }

    private int wrappedText(GuiGraphicsExtractor g, String text, int y, int color) {
        List<net.minecraft.util.FormattedCharSequence> lines = wrap(text);
        for (net.minecraft.util.FormattedCharSequence line : lines) {
            UIDraw.text(g, line, width / 2 - font.width(line) / 2, y, color);
            y += LINE_H;
        }
        return lines.size() * LINE_H;
    }

    private void updateSettings() {
        if (shownLinked != Account.linked()) {
            rebuildWidgets();
            return;
        }
        boolean waiting = Account.linking && !Account.linked();
        login.setVisible(!waiting);
        if (sync != null) sync.active = !Account.uploading;
        copyUrl.setVisible(waiting && Account.authUrl != null);
        applyKey.setVisible(waiting);
        manual.setVisible(waiting);
        applyKey.active = !Account.validating;
        if (!waiting && !manual.getValue().isEmpty()) manual.setValue("");
    }

    private String loginLabel() {
        return Account.linked() ? "Unlink Account" : "Link Account";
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
        Map<String, Long> counts = place.counts, highs = place.highs;
        long played = place.playTime();
        rows.add(new Row("Play Time", duration(played), played));
        long tracked = place.trackedTime();
        long untracked = played - tracked;
        if (untracked >= 60_000) rows.add(new Row("Before Tracking", duration(untracked), untracked));
        long afk = counts.getOrDefault("afk", 0L);
        if (afk > 0) {
            long activeTime = Math.max(0, played - afk);
            rows.add(new Row("Active Time", duration(activeTime), activeTime));
            rows.add(new Row("AFK Time", duration(afk), afk));
        }
        if (place.sessions > 0) {
            rows.add(new Row("Sessions", "" + place.sessions, place.sessions));
            rows.add(new Row("Longest Session", duration(place.longest), place.longest));
            rows.add(new Row(active != null ? "Current Session" : "Last Session", duration(place.current), place.current));
            long avg = tracked / Math.max(1, place.sessions);
            rows.add(new Row("Average Session", duration(avg), avg));
        }
        long life = Math.max(highs.getOrDefault("longest_life", 0L), place.life);
        if (life > 0) rows.add(new Row("Longest Life", duration(life), life));
        if (place.first > 0) rows.add(new Row(untracked >= 60_000 ? "Tracked Since" : "First Played", date(place.first), place.first));
        if (place.last > 0) rows.add(new Row("Last Played", date(place.last), place.last));
        if (!place.days.isEmpty()) rows.add(new Row("Days Played", "" + place.days.size(), place.days.size()));
        place.dimensions.forEach((k,v) -> rows.add(new Row(pretty(k), duration(v), v)));
        place.modes.forEach((k,v) -> rows.add(new Row(pretty(k), duration(v), v)));

        counts.forEach((k, v) -> {
            if (k.startsWith("distance."))
                rows.add(new Row("Distance • " + pretty(k.substring("distance.".length())), number(v / 100) + " blocks", v));
        });
        high(rows, "farthest", "Farthest From 0 0", " blocks");
        if (highs.containsKey("y_max")) rows.add(new Row("Highest Y", "" + highs.get("y_max"), highs.get("y_max")));
        if (place.lows.containsKey("y_min")) rows.add(new Row("Lowest Y", "" + place.lows.get("y_min"), place.lows.get("y_min")));
        count(rows, "dimension_changes", "Dimension Changes");
        high(rows, "elytra_distance", "Longest Elytra Flight", " blocks");
        long speed = highs.getOrDefault("elytra_speed", 0L);
        if (speed > 0) rows.add(new Row("Fastest Elytra Speed", String.format(Locale.ROOT, "%.1f blocks/s", speed / 10.0), speed));

        high(rows, "total_placed", "Blocks Placed", "");
        high(rows, "total_mined", "Blocks Mined", "");
        high(rows, "total_crafted", "Items Crafted", "");
        high(rows, "advancements", "Advancements", "");
        high(rows, "xp_level", "Highest XP Level", "");

        counts.forEach((k, v) -> {
            if (k.startsWith("deaths.")) {
                String cause = k.substring("deaths.".length()).replaceFirst("^(attack|fell)\\.", "");
                rows.add(new Row("Deaths • " + pretty(cause.replace('.', ' ')), number(v), v));
            }
        });

        count(rows, "chat", "Chat Messages");
        count(rows, "private_messages", "Private Messages");
        count(rows, "commands", "Commands");
        if (!place.met.isEmpty()) rows.add(new Row("Players Met", number(place.met.size()), place.met.size()));
        count(rows, "signs", "Signs Edited");
        count(rows, "books", "Books Written");
        count(rows, "screenshots", "Screenshots");
        count(rows, "clicks.left", "Left Clicks");
        count(rows, "clicks.right", "Right Clicks");
    }

    private static String number(long value) {
        return String.format(Locale.ROOT, "%,d", value);
    }

    private void count(List<Row> rows, String key, String label) {
        long v = place.counts.getOrDefault(key, 0L);
        if (v > 0) rows.add(new Row(label, number(v), v));
    }

    private void high(List<Row> rows, String key, String label, String unit) {
        long v = place.highs.getOrDefault(key, 0L);
        if (v > 0) rows.add(new Row(label, number(v) + unit, v));
    }

    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubled) {
        if (confirmPopup != null) return confirmPopup.mouseClicked(event.x(), event.y(), event.button());
        if (getFocused() instanceof CustomTextField field && !field.isMouseOver(event.x(), event.y())) setFocused(null);
        if (event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT && isOverAvatar(event.x(), event.y())) {
            UIDraw.playClick();
            openProfilePicturePage();
            return true;
        }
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
        if (settings) {
            if (Account.linking && !Account.linked()) Account.toggle();
            if (settingsOnly) {
                minecraft.gui.setScreen(parent);
                return;
            }
            settings = false;
            rebuildWidgets();
        }
        else minecraft.gui.setScreen(parent);
    }

    private void drawSettings(GuiGraphicsExtractor g) {
        center(g, "Settings", 12, UITheme.Colors.TEXT_HIGHLIGHT);
        int cx = width / 2, half = Math.min(150, contentW / 2);
        boolean waiting = Account.linking && !Account.linked();
        if (Account.linked()) {
            center(g, "Account", accountRowY, UITheme.Colors.ACCENT);
            UIDraw.hDivider(g, cx - half, cx + half, accountRowY + 10, UITheme.Colors.DIVIDER_LIGHT);
            String who = Account.username.isBlank() ? "Linked" : Account.username;
            if (avatarSize > 0) drawAvatar(g, who, g.mouseX(), g.mouseY());
            center(g, who, accountRowY + 22 + avatarSpace, UITheme.Colors.SUCCESS_TEXT);
            center(g, Account.status, accountRowY + 36 + avatarSpace, UITheme.Colors.TEXT_MUTED);
            center(g, "Preferences", preferencesRowY, UITheme.Colors.ACCENT);
            UIDraw.hDivider(g, cx - half, cx + half, preferencesRowY + 10, UITheme.Colors.DIVIDER_LIGHT);
            wrappedText(g, NOTE, noteY, UITheme.Colors.TEXT_MUTED);
        } else if (waiting) {
            boolean problem = Account.status.startsWith("Invalid") || Account.status.startsWith("Could not");
            wrappedText(g, Account.status, linkRowY - 18, problem ? UITheme.Colors.ERROR_TEXT : UITheme.Colors.SUCCESS_TEXT);
            if (Account.authUrl != null) {
                int y = hintY + wrappedText(g, HINT_URL, hintY, UITheme.Colors.TEXT_MUTED) + 4;
                wrappedText(g, HINT_KEY, y, UITheme.Colors.TEXT_MUTED);
            }
        } else {
            center(g, "Getting started", accountRowY, UITheme.Colors.ACCENT);
            UIDraw.hDivider(g, cx - half, cx + half, accountRowY + 10, UITheme.Colors.DIVIDER_LIGHT);
            wrappedText(g, INTRO, accountRowY + 22, UITheme.Colors.TEXT_PRIMARY);
            int stepY = stepsY;
            for (String step : STEPS) stepY += wrappedText(g, step, stepY, UITheme.Colors.TEXT_PRIMARY) + 4;
            if (!Account.status.equals("Not linked")) wrappedText(g, Account.status, stepY + 6, UITheme.Colors.ERROR_TEXT);
        }
        if (!warning.isEmpty()) center(g, warning, height - 12, UITheme.Colors.ERROR_TEXT);
    }

    @Override public void extractBackground(GuiGraphicsExtractor g) {
        if (Prefs.solidBackground) {
            g.fill(0, 0, width, height, UITheme.Colors.BACKGROUND);
            return;
        }
        super.extractBackground(g);
        if (minecraft.level == null) return;
        int top = HEADER;
        g.blit(GuiPipeline.TEXTURED, Screen.INWORLD_MENU_LIST_BACKGROUND, 0, top, 0.0F, 0.0F, width, height - top, 32, 32);
        Screen.extractListSeparators(g, 0, top, height, width, 2, true);
    }

    private void center(GuiGraphicsExtractor g, String text, int y, int color) {
        UIDraw.text(g, text, (width - font.width(text)) / 2, y, color);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        int x = g.mouseX();
        int y = g.mouseY();
        float delta = g.partialTicks();
        if (settings) updateSettings();
        if (confirmPopup != null) {
            g.extractWithoutMouse(() -> super.extractRenderState(g));
            drawSettings(g);
            g.nextStratum();
            confirmPopup.extractRenderState(g);
            return;
        }
        super.extractRenderState(g);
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
