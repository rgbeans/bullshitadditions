package com.rgbeans.bullshit.bullshitadditions;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.persistence.PersistentDataType;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A navigable written book containing the bundled 2026–2027 Canadian Sunday Missal. */
public final class SundayMissal {
    public static final NamespacedKey KEY = new NamespacedKey("bullshitadditions", "sunday_missal_2026_2027");
    private static final int PAGE_CHAR_LIMIT = 240;
    private static final Pattern CONTENTS_ENTRY = Pattern.compile(
            "(?m)^\\s*(\\d{1,2} [A-Z][a-z]{2})\\s+(.+?)\\s+\\d+\\s*$");

    private SundayMissal() {}

    public static ItemStack create() {
        ItemStack book = new ItemStack(Material.WRITTEN_BOOK);
        BookMeta meta = (BookMeta) book.getItemMeta();
        meta.title(Component.text("2026–2027 Sunday Missal", NamedTextColor.GOLD));
        meta.author(Component.text("Bullshit Additions"));
        meta.setGeneration(BookMeta.Generation.ORIGINAL);
        meta.getPersistentDataContainer().set(KEY, PersistentDataType.BOOLEAN, true);

        List<String> sourcePages = loadPdfPages();
        List<TocEntry> tocEntries = extractContents(sourcePages);
        List<List<String>> sourcePageChunks = new ArrayList<>(sourcePages.size());
        for (String sourcePage : sourcePages) sourcePageChunks.add(splitText(cleanPage(sourcePage), PAGE_CHAR_LIMIT));
        int contentsPageCount = (tocEntries.size() + 3) / 4;
        List<Integer> sourcePageStarts = new ArrayList<>(sourcePages.size());
        int nextBookPage = 2 + contentsPageCount; // Cover occupies page 1; contents begin on page 2.
        for (List<String> chunks : sourcePageChunks) {
            sourcePageStarts.add(nextBookPage);
            nextBookPage += chunks.size();
        }

        List<Component> bookPages = new ArrayList<>();
        bookPages.add(Component.text("2026–2027 SUNDAY MISSAL\n\nCANADIAN LECTIONARY\nYEAR B\n\nContents\n\nClick a date to jump to that section.\n",
                NamedTextColor.DARK_RED));
        bookPages.addAll(makeContentsPages(tocEntries, sourcePageStarts));
        for (List<String> chunks : sourcePageChunks)
            for (String chunk : chunks) bookPages.add(Component.text(chunk, NamedTextColor.BLACK));
        meta.pages(bookPages);
        book.setItemMeta(meta);
        return book;
    }

    public static boolean isMissal(ItemStack item) {
        return item != null && item.getType() == Material.WRITTEN_BOOK && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(KEY, PersistentDataType.BOOLEAN);
    }

    private record TocEntry(String date, String title, int sourcePage) {}

    private static List<String> loadPdfPages() {
        try (var input = SundayMissal.class.getResourceAsStream("/sunday-missal-2026-2027.txt")) {
            if (input == null) throw new IllegalStateException("Bundled missal text is missing");
            return List.of(new String(input.readAllBytes(), StandardCharsets.UTF_8).split("\\f", -1));
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Could not read bundled missal text", e);
        }
    }

    private static String cleanPage(String text) {
        return text.replaceAll("(?m)^\\s*\\d+\\s*$", "")
                .replaceAll("(?m)^[A-Z ]{5,}$", "")
                .replace('\u00ad', '-')
                .replaceAll("(?m)[ \\t]+$", "")
                .replaceAll("\\n{3,}", "\\n\\n")
                .trim();
    }

    private static List<TocEntry> extractContents(List<String> pages) {
        List<TocEntry> entries = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int pageIndex = 0; pageIndex < Math.min(7, pages.size()); pageIndex++) {
            Matcher matcher = CONTENTS_ENTRY.matcher(pages.get(pageIndex));
            while (matcher.find()) {
                String title = matcher.group(2).replaceAll("\\s+", " ").replaceAll("\\s*\\.+\\s*", " ").trim();
                String key = matcher.group(1) + " " + title;
                if (seen.add(key)) entries.add(new TocEntry(matcher.group(1), title,
                        findBodyPage(pages, title, pageIndex)));
            }
        }
        return entries;
    }

    private static int findBodyPage(List<String> pages, String title, int fallback) {
        String target = normalize(title);
        for (int i = 6; i < pages.size(); i++) {
            if (normalize(pages.get(i)).contains(target)) return i;
        }
        return fallback;
    }

    private static String normalize(String value) {
        return value.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
    }

    private static String formatContents(List<TocEntry> entries) {
        StringBuilder result = new StringBuilder();
        for (TocEntry entry : entries) result.append(entry.date).append("  ").append(entry.title).append('\n');
        return result.toString();
    }

    private static List<String> splitText(String text, int limit) {
        List<String> chunks = new ArrayList<>();
        String remaining = text;
        while (!remaining.isEmpty()) {
            if (remaining.length() <= limit) {
                chunks.add(remaining);
                break;
            }
            int split = Math.max(remaining.lastIndexOf(' ', limit), remaining.lastIndexOf('\n', limit));
            if (split < limit / 2) split = limit;
            chunks.add(remaining.substring(0, split).stripTrailing());
            remaining = remaining.substring(split).stripLeading();
        }
        return chunks;
    }

    private static List<Component> makeContentsPages(List<TocEntry> entries, List<Integer> sourcePageStarts) {
        List<Component> result = new ArrayList<>();
        Component page = Component.text("SUNDAY MISSAL · CONTENTS\n\n", NamedTextColor.DARK_RED);
        int lines = 0;
        for (TocEntry entry : entries) {
            if (lines == 4) {
                result.add(page);
                page = Component.text("CONTENTS (CONTINUED)\n\n", NamedTextColor.DARK_RED);
                lines = 0;
            }
            int targetPage = sourcePageStarts.get(entry.sourcePage);
            String label = entry.date + " · " + entry.title;
            if (label.length() > 48) label = label.substring(0, 47) + "…";
            page = page.append(Component.text(label + "\n", NamedTextColor.BLUE)
                    .clickEvent(ClickEvent.changePage(targetPage)));
            lines++;
        }
        result.add(page);
        return result;
    }
}
