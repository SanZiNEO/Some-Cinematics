package com.immersivecinematics.some_cinematics.client;

import com.immersivecinematics.some_cinematics.SomeCinematics;
import com.immersivecinematics.some_cinematics.generation.Take;
import com.immersivecinematics.some_cinematics.history.TakeStore;
import com.immersivecinematics.some_cinematics.history.TakeStore.Entry;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;

final class HistoryScreen extends FrostedScreen {
    enum Action { REPLAY, RETAKE, VARIANT }
    private interface Operation { Component run() throws IOException; }
    private static final int CURRENT = 0, ALL = 1, FAVORITES = 2, WORLD = 3, DETAIL_HEIGHT = 68;
    private record Item(boolean header, List<Entry> group, Entry entry) { }
    private record Placed(Item item, int left, int top, int width) { }
    private record Category(int scope, String world) { }
    private final TakeStore store;
    private final Executor storage;
    private final CaptureSettings settings;
    private final BiConsumer<Take, Action> select;
    private final Runnable openCapture, openSettings;
    private final String currentWorld;
    private final Map<String, Boolean> collapsed = new LinkedHashMap<>();
    private List<Entry> records = List.of();
    private List<Entry> filtered = List.of();
    private List<Category> categories = List.of();
    private List<Item> items = List.of();
    private List<Placed> placed = List.of();
    private String query = "", selectedWorld;
    private int scope, page, pageCount = 1, sideScroll, searchCursor;
    private boolean loading, loaded, searchFocus;
    private Component status = Component.empty();
    private Entry expanded;
    private EditBox searchBox;

    HistoryScreen(TakeStore store, Executor storage, CaptureSettings settings, BiConsumer<Take, Action> select,
                  Runnable openCapture, Runnable openSettings, String currentWorld) {
        super(Component.translatable("some_cinematics.history.title"));
        this.store = store;
        this.storage = storage;
        this.settings = settings;
        this.select = select;
        this.openCapture = openCapture;
        this.openSettings = openSettings;
        this.currentWorld = currentWorld;
        this.scope = currentWorld == null || currentWorld.isBlank() ? ALL : CURRENT;
    }

    private static Component text(String key, Object... values) {
        return Component.translatable("some_cinematics.history." + key, values);
    }

    private void perform(Operation operation) {
        if (loading) return;
        loading = true;
        status = text("loading");
        storage.execute(() -> {
            try {
                Component result = operation.run();
                List<Entry> entries = store.list();
                minecraft.execute(() -> {
                    Entry keep = expanded;
                    records = entries;
                    expanded = keep == null ? null : entries.stream().filter(entry -> same(entry, keep)).findFirst().orElse(null);
                    loading = false;
                    status = result;
                    if (minecraft.screen == this) rebuildWidgets();
                });
            } catch (Exception problem) {
                SomeCinematics.LOGGER.warn("History operation failed", problem);
                minecraft.execute(() -> {
                    loading = false;
                    status = text("error");
                    if (minecraft.screen == this) rebuildWidgets();
                });
            }
        });
    }

    @Override
    protected void init() {
        if (!loaded) {
            loaded = true;
            perform(Component::empty);
        }
        refresh();
        layout();
        toolbar();
        if (!compact()) sidebar();
        rows();
        details();
        footer();
    }

    private boolean compact() { return width < 480; }
    private int margin() { return Math.max(10, (width - 660) / 2); }
    private int footerY() { return height - 24; }
    private int pagerY() { return footerY() - 22; }
    private int sidebarWidth() { return Math.min(118, Math.max(92, width / 4)); }
    private int listX() { return compact() ? margin() : margin() + sidebarWidth() + 6; }
    private int listWidth() { return width - listX() - margin(); }
    private int listY() { return 48; }
    private int listBottom() { return (expanded == null ? pagerY() : pagerY() - DETAIL_HEIGHT) - 4; }
    private int rowActionsWidth() { return rowButtonWidth() * 3 + 8; }
    private int rowButtonWidth() { return compact() ? 38 : 48; }

    private void toolbar() {
        action(width - margin() - 141, 3, 83, 18, text("capture"), Style.MAIN, () -> false, openCapture);
        button(width - margin() - 56, 3, 56, 18, text("settings"), openSettings);
        int top = 24, searchX = listX(), searchWidth = listWidth();
        if (compact()) {
            int filter = Math.min(96, width / 3);
            button(margin(), top, filter, 18, Component.literal(categoryLabel(selectedCategory())), this::cycleCategory);
            searchX = margin() + filter + 6;
            searchWidth = width - searchX - margin();
        }
        searchBox = new EditBox(font, searchX, top, Math.max(20, searchWidth), 18, text("search"));
        searchBox.setMaxLength(60);
        searchBox.setHint(text("search"));
        searchBox.setBordered(false);
        searchBox.setValue(query);
        searchBox.setResponder(this::searchChanged);
        if (searchFocus) {
            setFocused(searchBox);
            searchBox.setCursorPosition(searchCursor);
        }
        addRenderableWidget(searchBox);
    }

    private void sidebar() {
        int capacity = Math.max(1, (pagerY() - 30) / 20);
        sideScroll = Math.max(0, Math.min(sideScroll, Math.max(0, categories.size() - capacity)));
        for (int index = sideScroll; index < Math.min(categories.size(), sideScroll + capacity); index++) {
            Category category = categories.get(index);
            button(margin() + 4, 26 + (index - sideScroll) * 20, sidebarWidth() - 8, 18,
                    Component.literal(categoryLabel(category)), () -> selectCategory(category));
        }
    }

    private void rows() {
        for (Placed row : placed) {
            Item item = row.item();
            if (item.header()) {
                String session = item.group().get(0).session();
                boolean folded = collapsed.getOrDefault(session, false);
                button(row.left() + 2, row.top() + 1, 14, 16, Component.literal(folded ? "▸" : "▾"),
                        () -> toggleGroup(session));
                continue;
            }
            Entry entry = item.entry();
            int size = rowButtonWidth(), left = row.left() + row.width() - 8 - size * 3, top = row.top() + 11;
            action(left, top, size, 18, text("replay_short"), Style.TEXT, () -> false, () -> choose(entry, Action.REPLAY))
                    .setTooltip(Tooltip.create(text("replay")));
            button(left + size + 2, top, size, 18, text(entry.favorite() ? "unfavorite" : "favorite"), () -> favorite(entry));
            button(left + (size + 2) * 2, top, size, 18, text("more"), () -> toggleDetails(entry));
        }
    }

    private void details() {
        if (expanded == null) return;
        int top = pagerY() - DETAIL_HEIGHT, columns = 4;
        int size = (listWidth() - (columns - 1) * 2) / columns;
        List<Component> labels = List.of(text("retake"), text("variant"), text("copy"), text("lock"),
                text("export_short"), text("delete"), text("session_short"),
                text("close_details"));
        List<Runnable> actions = List.of(
                () -> choose(expanded, Action.RETAKE), () -> choose(expanded, Action.VARIANT),
                () -> copySeed(expanded), () -> lockSeed(expanded), () -> confirmExport(expanded, false),
                () -> confirmDelete(expanded), () -> confirmExport(expanded, true), () -> toggleDetails(expanded));
        for (int index = 0; index < labels.size(); index++) {
            action(listX() + (index % columns) * (size + 2), top + 28 + (index / columns) * 20, size, 18,
                    labels.get(index), index == 5 ? Style.DELETE : Style.TEXT, () -> false, actions.get(index));
        }
    }

    private void footer() {
        button(margin(), footerY(), 58, Component.translatable("gui.done"), () -> minecraft.setScreen(null));
        button(width - margin() - 98, footerY(), 44, text("prev"), () -> turnPage(-1));
        button(width - margin() - 48, footerY(), 44, text("next"), () -> turnPage(1));
    }

    private void refresh() {
        filtered = records.stream().filter(this::matches)
                .sorted(Comparator.comparingLong(Entry::created).reversed()).toList();
        if (expanded != null && filtered.stream().noneMatch(entry -> same(entry, expanded))) expanded = null;
        Map<String, String> worlds = new LinkedHashMap<>();
        for (Entry entry : records) worlds.putIfAbsent(entry.take().request().world(), HistoryRow.world(entry));
        List<Category> result = new ArrayList<>(List.of(new Category(CURRENT, null), new Category(ALL, null),
                new Category(FAVORITES, null)));
        for (String world : worlds.keySet()) result.add(new Category(WORLD, world));
        categories = result;
        if (scope == WORLD && !worlds.containsKey(selectedWorld)) {
            scope = ALL;
            selectedWorld = null;
        }
    }

    private boolean inScope(Entry entry, int categoryScope, String world) {
        return switch (categoryScope) {
            case CURRENT -> currentWorld != null && currentWorld.equals(entry.take().request().world());
            case FAVORITES -> entry.favorite();
            case WORLD -> entry.take().request().world().equals(world);
            default -> true;
        };
    }

    private boolean matches(Entry entry) {
        if (!inScope(entry, scope, selectedWorld)) return false;
        if (query.isEmpty() || HistoryRow.seed(entry).contains(query)) return true;
        String term = query.toLowerCase(Locale.ROOT);
        return HistoryRow.world(entry).toLowerCase(Locale.ROOT).contains(term)
                || HistoryRow.title(entry).toLowerCase(Locale.ROOT).contains(term)
                || entry.take().shots().stream().anyMatch(shot -> shot.caption() != null && shot.caption().toLowerCase(Locale.ROOT).contains(term));
    }

    private Category selectedCategory() {
        for (Category category : categories) {
            if (category.scope() == scope && (scope != WORLD || category.world().equals(selectedWorld))) return category;
        }
        return categories.isEmpty() ? new Category(ALL, null) : categories.get(1);
    }

    private long count(Category category) {
        return records.stream().filter(entry -> inScope(entry, category.scope(), category.world())).count();
    }

    private String categoryLabel(Category category) {
        if (category == null) return "";
        String name = switch (category.scope()) {
            case CURRENT -> text("current_world").getString();
            case ALL -> text("all").getString();
            case FAVORITES -> text("favorites").getString();
            default -> worldLabel(category.world());
        };
        boolean selected = category.scope() == scope && (scope != WORLD || category.world().equals(selectedWorld));
        int available = compact() ? Math.min(96, width / 3) : sidebarWidth();
        return HistoryRow.clip(font, (selected ? "› " : "") + name + " (" + count(category) + ")", available - 12);
    }

    private String worldLabel(String world) {
        for (Entry entry : records) if (entry.take().request().world().equals(world)) return HistoryRow.world(entry);
        return HistoryRow.shortWorld(world);
    }

    private List<Item> buildItems() {
        Map<String, List<Entry>> groups = new LinkedHashMap<>();
        for (Entry entry : filtered) groups.computeIfAbsent(entry.session(), key -> new ArrayList<>()).add(entry);
        List<Item> result = new ArrayList<>();
        for (List<Entry> group : groups.values()) {
            if (group.size() < 2) {
                result.add(new Item(false, null, group.get(0)));
                continue;
            }
            result.add(new Item(true, group, null));
            if (!collapsed.getOrDefault(group.get(0).session(), false)) {
                for (Entry entry : group) result.add(new Item(false, null, entry));
            }
        }
        return result;
    }

    private void layout() {
        items = buildItems();
        int perPage = Math.max(1, (listBottom() - listY()) / HistoryRow.HEIGHT);
        if (expanded != null) {
            for (int index = 0; index < items.size(); index++) {
                if (same(expanded, items.get(index).entry())) {
                    page = index / perPage;
                    break;
                }
            }
        }
        pageCount = Math.max(1, (items.size() + perPage - 1) / perPage);
        page = Math.min(page, pageCount - 1);
        int end = Math.min(items.size(), (page + 1) * perPage), top = listY();
        List<Placed> rows = new ArrayList<>();
        for (int index = page * perPage; index < end; index++) {
            Item item = items.get(index);
            rows.add(new Placed(item, listX(), top, listWidth()));
            top += item.header() ? HistoryRow.HEADER_HEIGHT : HistoryRow.HEIGHT;
        }
        placed = rows;
    }

    private void searchChanged(String value) {
        query = value.trim();
        page = 0;
        expanded = null;
        if (searchBox != null) {
            searchFocus = true;
            searchCursor = searchBox.getCursorPosition();
        }
        if (minecraft != null && !loading) minecraft.execute(() -> {
            if (minecraft.screen == this) rebuildWidgets();
        });
    }

    private void selectCategory(Category category) {
        scope = category.scope();
        selectedWorld = category.world();
        page = 0;
        expanded = null;
        status = Component.empty();
        rebuildWidgets();
    }

    private void cycleCategory() {
        int index = categories.indexOf(selectedCategory());
        selectCategory(categories.get(Math.floorMod(index + 1, categories.size())));
    }

    private void toggleGroup(String session) {
        boolean folded = !collapsed.getOrDefault(session, false);
        collapsed.put(session, folded);
        if (folded && expanded != null && expanded.session().equals(session)) expanded = null;
        rebuildWidgets();
    }

    private void toggleDetails(Entry entry) {
        expanded = same(entry, expanded) ? null : entry;
        rebuildWidgets();
    }

    private void turnPage(int step) {
        if (expanded != null) {
            expanded = null;
            rebuildWidgets();
            return;
        }
        if (pageCount < 2) return;
        page = Math.floorMod(page + step, pageCount);
        rebuildWidgets();
    }

    private void choose(Entry entry, Action action) {
        minecraft.setScreen(null);
        select.accept(entry.take(), action);
    }

    private void copySeed(Entry entry) {
        minecraft.keyboardHandler.setClipboard(HistoryRow.seed(entry));
        status = text("copied");
    }

    private void lockSeed(Entry entry) {
        settings.lockedSeed = entry.take().request().intent().seed();
        settings.save();
        status = text("locked");
    }

    private void favorite(Entry entry) {
        perform(() -> {
            store.put(entry.withFavorite(!entry.favorite()));
            return Component.empty();
        });
    }

    private void confirmDelete(Entry entry) {
        minecraft.setScreen(new ConfirmScreen(confirmed -> {
            minecraft.setScreen(this);
            if (confirmed) perform(() -> {
                store.delete(entry);
                return Component.empty();
            });
        }, text("delete"), text("confirm")));
    }

    private void confirmExport(Entry entry, boolean whole) {
        minecraft.setScreen(new ConfirmScreen(confirmed -> {
            minecraft.setScreen(this);
            if (confirmed) perform(() -> {
                store.export(entry, whole);
                return text("saved");
            });
        }, text(whole ? "session" : "export"), text("privacy")));
    }

    private static boolean same(Entry first, Entry second) {
        return first != null && second != null && first.session().equals(second.session())
                && first.take().request().segment() == second.take().request().segment();
    }

    private void button(int left, int top, int size, Component label, Runnable action) {
        button(left, top, size, 18, label, action);
    }

    private void button(int left, int top, int size, int height, Component label, Runnable action) {
        action(left, top, size, height, label, Style.TEXT, () -> false, action);
    }

    private String currentSave() {
        for (Entry entry : records) {
            if (currentWorld != null && currentWorld.equals(entry.take().request().world())) return HistoryRow.world(entry);
        }
        return currentWorld == null ? text("unknown").getString() : HistoryRow.shortWorld(currentWorld);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        boolean handled = super.mouseClicked(mouseX, mouseY, button);
        if (searchBox != null) {
            searchFocus = searchBox.isFocused();
            if (searchFocus) searchCursor = searchBox.getCursorPosition();
        }
        if (handled || button != 0) return handled;
        for (Placed row : placed) {
            int height = row.item().header() ? HistoryRow.HEADER_HEIGHT : HistoryRow.HEIGHT;
            if (mouseX < row.left() || mouseX >= row.left() + row.width() || mouseY < row.top() || mouseY >= row.top() + height) continue;
            if (row.item().header()) toggleGroup(row.item().group().get(0).session());
            else toggleDetails(row.item().entry());
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (super.mouseScrolled(mouseX, mouseY, delta)) return true;
        if (!compact() && mouseX >= margin() && mouseX <= margin() + sidebarWidth()
                && mouseY >= 22 && mouseY <= pagerY()) {
            int capacity = Math.max(1, (pagerY() - 30) / 20);
            sideScroll = Math.max(0, Math.min(sideScroll + (delta < 0 ? 1 : -1),
                    Math.max(0, categories.size() - capacity)));
            rebuildWidgets();
            return true;
        }
        if (mouseX >= listX() && mouseX < listX() + listWidth() && mouseY >= listY() && mouseY <= listBottom()) {
            turnPage(delta < 0 ? 1 : -1);
            return true;
        }
        return false;
    }

    @Override public void onClose() {
        if (expanded != null) toggleDetails(expanded);
        else minecraft.setScreen(null);
    }

    @Override public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!searchBox.isFocused() && (SomeCinematicsClient.SETTINGS.matches(keyCode, scanCode)
                || SomeCinematicsClient.LIBRARY.matches(keyCode, scanCode))) {
            minecraft.setScreen(null);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        backdrop(graphics, partialTick);
        graphics.fill(margin() - 6, 2, width - margin() + 6, height - 2, GLASS);
        graphics.fill(searchBox.getX(), 41, searchBox.getX() + searchBox.getWidth(), 42, searchBox.isFocused() ? WARM : LINE);
        String heading = text("title").getString() + "  ·  "
                + Component.translatable("some_cinematics.history.current_save", currentSave()).getString();
        graphics.drawString(font, HistoryRow.clip(font, heading, width - margin() * 2 - 150), margin() + 4, 9, INK, false);
        if (!compact()) {
            graphics.fill(listX() - 4, 22, listX() - 3, pagerY(), LINE);
        }
        if (placed.isEmpty()) {
            String empty = scope == CURRENT && query.isEmpty() ? "first" : "empty";
            graphics.drawCenteredString(font, HistoryRow.clip(font, text(loading ? "loading" : empty).getString(),
                            listWidth() - 12),
                    listX() + listWidth() / 2, (listY() + listBottom()) / 2, 0x8899A6);
        }
        int textWidth = listWidth() - rowActionsWidth() - 10;
        for (Placed row : placed) {
            if (row.item().header()) HistoryRow.renderHeader(font, graphics, row.item().group(), row.left(), row.top(), row.width());
            else HistoryRow.render(font, graphics, row.item().entry(), row.left(), row.top(), row.width(), textWidth,
                    same(row.item().entry(), expanded));
        }
        if (expanded != null) {
            int drawerY = pagerY() - DETAIL_HEIGHT;
            graphics.fill(listX(), drawerY, listX() + listWidth(), pagerY(), 0x60101418);
            graphics.drawString(font, HistoryRow.clip(font, HistoryRow.details(expanded), listWidth() - 10),
                    listX() + 5, drawerY + 3, HistoryRow.MUTED);
            graphics.drawString(font, HistoryRow.clip(font, HistoryRow.location(expanded), listWidth() - 10),
                    listX() + 5, drawerY + 15, WARM, false);
        }
        if (!status.getString().isEmpty()) {
            graphics.drawCenteredString(font, HistoryRow.clip(font, status.getString(), width - 16),
                    width / 2, pagerY() + 4, WARM);
        }
        graphics.drawCenteredString(font, text("page", page + 1, pageCount), width / 2, footerY() + 6, HistoryRow.MUTED);
        super.render(graphics, mouseX, mouseY, partialTick);
    }
}
